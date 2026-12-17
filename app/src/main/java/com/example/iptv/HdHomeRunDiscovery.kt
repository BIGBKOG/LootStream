package com.example.iptv

import android.content.Context
import android.net.wifi.WifiManager
import com.example.data.model.DiscoveredTunerDevice
import com.example.data.model.IptvChannel
import com.example.data.model.IptvSourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32

/**
 * Real local-network discovery and lineup client for SiliconDust HDHomeRun and compatible
 * HTTP network TV tuners (using official HDHomeRun UDP port 65001 broadcast + SSDP/UPnP).
 */
object HdHomeRunDiscovery {

    private const val HDHR_DISCOVER_UDP_PORT = 65001
    private const val HDHR_TYPE_DISCOVER_REQ = 0x0002
    private const val HDHR_TYPE_DISCOVER_RPY = 0x0003
    private const val HDHR_TAG_DEVICE_TYPE = 0x01
    private const val HDHR_TAG_DEVICE_ID = 0x02
    private const val HDHR_TAG_BASE_URL = 0x2A
    private const val HDHR_DEVICE_TYPE_TUNER = 0x00000001
    private const val HDHR_DEVICE_ID_WILDCARD = 0xFFFFFFFF.toInt()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2_500, TimeUnit.MILLISECONDS)
            .readTimeout(5_000, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * Automatically finds HDHomeRun and compatible network tuners on the local network using:
     * 1. SiliconDust HDHomeRun native UDP port 65001 discovery protocol
     * 2. SSDP / UPnP M-SEARCH multicast discovery (239.255.255.250:1900)
     * 3. Verification via HTTP /discover.json
     */
    suspend fun discoverTuners(
        context: Context,
        timeoutMs: Long = 2_800L
    ): List<DiscoveredTunerDevice> = withContext(Dispatchers.IO) {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("lootstream_hdhr_discovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        try {
            val candidateUrls = linkedSetOf<Pair<String, String>>() // Pair(baseUrl, method)

            coroutineScope {
                val udpJob = async(Dispatchers.IO) { discoverViaHdHomeRunUdp(timeoutMs) }
                val ssdpJob = async(Dispatchers.IO) { discoverViaSsdp(timeoutMs) }
                val mdnsHostJob = async(Dispatchers.IO) { probeCommonHostnames() }

                udpJob.await().forEach { candidateUrls.add(it to "HDHomeRun UDP") }
                ssdpJob.await().forEach { url ->
                    if (candidateUrls.none { it.first.equals(url, ignoreCase = true) }) {
                        candidateUrls.add(url to "SSDP / UPnP")
                    }
                }
                mdnsHostJob.await().forEach { url ->
                    if (candidateUrls.none { it.first.equals(url, ignoreCase = true) }) {
                        candidateUrls.add(url to "Local Hostname")
                    }
                }
            }

            // Probe every candidate /discover.json concurrently to build verified device metadata
            coroutineScope {
                candidateUrls.map { (url, method) ->
                    async(Dispatchers.IO) {
                        probeHdHomeRunHost(url, discoveryMethod = method)
                    }
                }.awaitAll()
            }.filterNotNull()
                .distinctBy { it.deviceId.ifBlank { it.baseUrl } }
                .sortedBy { it.friendlyName }
        } finally {
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }
    }

    /**
     * Probes a specific IP address, hostname, or URL (e.g. "192.168.1.50" or "http://hdhomerun.local")
     * for an HDHomeRun-compatible /discover.json endpoint.
     */
    suspend fun probeHdHomeRunHost(
        rawHostOrUrl: String,
        discoveryMethod: String = "Direct IP"
    ): DiscoveredTunerDevice? = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(rawHostOrUrl) ?: return@withContext null
        val discoverUrl = "$baseUrl/discover.json"
        val req = Request.Builder().url(discoverUrl).get().build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string()?.trim().orEmpty()
                if (!body.startsWith("{")) return@use null
                val json = JSONObject(body)
                val deviceId = json.optString("DeviceID", "").trim()
                val friendlyName = json.optString("FriendlyName", "HDHomeRun Tuner").trim()
                val modelNumber = json.optString("ModelNumber", "HDHR").trim()
                val firmware = json.optString("FirmwareVersion", "").trim()
                val reportedBase = json.optString("BaseURL", baseUrl).trim().trimEnd('/')
                val lineupUrl = json.optString("LineupURL", "$reportedBase/lineup.json").trim()
                val tunerCount = json.optInt("TunerCount", 2).coerceAtLeast(1)
                val deviceAuth = json.optString("DeviceAuth", "").trim()

                if (deviceId.isBlank() && !json.has("LineupURL") && !json.has("ModelNumber")) {
                    return@use null
                }

                val ip = runCatching {
                    java.net.URI(reportedBase).host.orEmpty()
                }.getOrDefault("")

                DiscoveredTunerDevice(
                    deviceId = deviceId.ifBlank { ip.ifBlank { reportedBase } },
                    friendlyName = friendlyName.ifBlank { "HDHomeRun ($modelNumber)" },
                    modelNumber = modelNumber.ifBlank { "Network Tuner" },
                    firmwareVersion = firmware,
                    baseUrl = reportedBase.ifBlank { baseUrl },
                    lineupUrl = lineupUrl.ifBlank { "$baseUrl/lineup.json" },
                    tunerCount = tunerCount,
                    deviceAuth = deviceAuth,
                    ipAddress = ip,
                    discoveryMethod = discoveryMethod
                )
            }
        }.getOrNull()
    }

    /**
     * Fetches the live channel lineup from a discovered HDHomeRun device (/lineup.json or /lineup.xml).
     */
    suspend fun fetchDeviceLineup(
        device: DiscoveredTunerDevice,
        sourceId: String
    ): Result<List<IptvChannel>> = withContext(Dispatchers.IO) {
        val lineupUrl = device.lineupUrl.ifBlank { "${device.baseUrl.trimEnd('/')}/lineup.json" }
        runCatching {
            val req = Request.Builder().url(lineupUrl).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Tuner returned HTTP ${resp.code} for lineup")
                }
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.startsWith("[")) {
                    parseLineupJson(body, sourceId, device.friendlyName)
                } else if (body.startsWith("<")) {
                    IptvPlaylistParser.parseXml(body, sourceId, IptvSourceType.HDHOMERUN).channels
                } else {
                    emptyList()
                }
            }
        }
    }

    private fun parseLineupJson(
        rawJson: String,
        sourceId: String,
        tunerGroupName: String
    ): List<IptvChannel> {
        val arr = JSONArray(rawJson)
        val channels = mutableListOf<IptvChannel>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val drm = obj.optInt("DRM", 0) == 1
            if (drm) continue // Skip copy-protected DRM channels that cannot be streamed over standard HTTP
            val guideNum = obj.optString("GuideNumber", "").trim()
            val guideName = obj.optString("GuideName", "").trim()
            val url = obj.optString("URL", "").trim()
            if (url.isBlank()) continue
            val isHd = obj.optInt("HD", 0) == 1
            val isFav = obj.optInt("Favorite", 0) == 1
            val resolvedName = guideName.ifBlank { "Channel $guideNum" }
            channels.add(
                IptvChannel(
                    id = stableHdhrChannelId(sourceId, guideNum, url),
                    sourceId = sourceId,
                    channelNumber = guideNum,
                    name = resolvedName,
                    streamUrl = url,
                    logoUrl = "",
                    groupTitle = tunerGroupName.ifBlank { "HDHomeRun" },
                    tvgId = guideNum.ifBlank { resolvedName },
                    tvgName = resolvedName,
                    isHd = isHd,
                    isFavorite = isFav,
                    sourceType = IptvSourceType.HDHOMERUN,
                    sortOrder = i
                )
            )
        }
        return channels
    }

    private fun discoverViaHdHomeRunUdp(timeoutMs: Long): List<String> {
        val foundBaseUrls = linkedSetOf<String>()
        val requestPacketBytes = buildHdHomeRunDiscoverPacket()
        val broadcastTargets = collectBroadcastAddresses()

        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 450

                for (target in broadcastTargets) {
                    runCatching {
                        val packet = DatagramPacket(
                            requestPacketBytes,
                            requestPacketBytes.size,
                            target,
                            HDHR_DISCOVER_UDP_PORT
                        )
                        socket.send(packet)
                    }
                }

                val deadline = System.currentTimeMillis() + timeoutMs
                val recvBuf = ByteArray(2048)
                while (System.currentTimeMillis() < deadline) {
                    val recv = DatagramPacket(recvBuf, recvBuf.size)
                    try {
                        socket.receive(recv)
                        val senderIp = recv.address?.hostAddress.orEmpty()
                        val parsedBaseUrl = parseHdHomeRunReplyBaseUrl(recv.data, recv.length)
                        val url = parsedBaseUrl?.takeIf { it.isNotBlank() }
                            ?: if (senderIp.isNotBlank()) "http://$senderIp" else ""
                        if (url.isNotBlank()) {
                            foundBaseUrls.add(url.trimEnd('/'))
                        }
                    } catch (_: SocketTimeoutException) {
                        // Continue waiting until deadline
                    }
                }
            }
        }
        return foundBaseUrls.toList()
    }

    /**
     * Constructs a standards-compliant SiliconDust HDHomeRun UDP discovery packet:
     * [2B type=0x0002][2B payload_len][TLV tags...][4B IEEE CRC32 little-endian]
     */
    internal fun buildHdHomeRunDiscoverPacket(): ByteArray {
        val payload = ByteArrayOutputStream()
        // Tag 0x01: Device Type = Tuner (0x00000001)
        payload.write(HDHR_TAG_DEVICE_TYPE)
        payload.write(4)
        payload.write((HDHR_DEVICE_TYPE_TUNER ushr 24) and 0xFF)
        payload.write((HDHR_DEVICE_TYPE_TUNER ushr 16) and 0xFF)
        payload.write((HDHR_DEVICE_TYPE_TUNER ushr 8) and 0xFF)
        payload.write(HDHR_DEVICE_TYPE_TUNER and 0xFF)

        // Tag 0x02: Device ID = Wildcard (0xFFFFFFFF)
        payload.write(HDHR_TAG_DEVICE_ID)
        payload.write(4)
        payload.write((HDHR_DEVICE_ID_WILDCARD ushr 24) and 0xFF)
        payload.write((HDHR_DEVICE_ID_WILDCARD ushr 16) and 0xFF)
        payload.write((HDHR_DEVICE_ID_WILDCARD ushr 8) and 0xFF)
        payload.write(HDHR_DEVICE_ID_WILDCARD and 0xFF)

        val payloadBytes = payload.toByteArray()
        val frame = ByteArrayOutputStream()
        // Packet type (big-endian)
        frame.write((HDHR_TYPE_DISCOVER_REQ ushr 8) and 0xFF)
        frame.write(HDHR_TYPE_DISCOVER_REQ and 0xFF)
        // Payload length (big-endian)
        frame.write((payloadBytes.size ushr 8) and 0xFF)
        frame.write(payloadBytes.size and 0xFF)
        frame.write(payloadBytes)

        val frameWithoutCrc = frame.toByteArray()
        val crc = CRC32().apply { update(frameWithoutCrc) }.value
        // HDHomeRun appends CRC32 in little-endian byte order
        frame.write((crc and 0xFFL).toInt())
        frame.write(((crc ushr 8) and 0xFFL).toInt())
        frame.write(((crc ushr 16) and 0xFFL).toInt())
        frame.write(((crc ushr 24) and 0xFFL).toInt())
        return frame.toByteArray()
    }

    private fun parseHdHomeRunReplyBaseUrl(data: ByteArray, length: Int): String? {
        if (length < 8) return null
        val type = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        if (type != HDHR_TYPE_DISCOVER_RPY) return null
        val payloadLen = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
        val payloadEnd = (4 + payloadLen).coerceAtMost(length - 4)
        var pos = 4
        while (pos + 2 <= payloadEnd) {
            val tag = data[pos].toInt() and 0xFF
            pos++
            var len = data[pos].toInt() and 0xFF
            pos++
            if ((len and 0x80) != 0 && pos < payloadEnd) {
                len = (len and 0x7F) or ((data[pos].toInt() and 0xFF) shl 7)
                pos++
            }
            if (pos + len > payloadEnd) break
            if (tag == HDHR_TAG_BASE_URL && len > 0) {
                return String(data, pos, len, Charsets.UTF_8).trim().trimEnd('\u0000')
            }
            pos += len
        }
        return null
    }

    private fun discoverViaSsdp(timeoutMs: Long): List<String> {
        val found = linkedSetOf<String>()
        val mSearch = (
            "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: 239.255.255.250:1900\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 2\r\n" +
                "ST: urn:schemas-upnp-org:device:MediaServer:1\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)

        runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = 400
                val group = InetAddress.getByName("239.255.255.250")
                socket.send(DatagramPacket(mSearch, mSearch.size, group, 1900))

                val deadline = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < deadline) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(pkt)
                        val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                        val looksLikeTuner = text.contains("HDHomeRun", ignoreCase = true) ||
                            text.contains("Silicondust", ignoreCase = true) ||
                            text.contains("tuner", ignoreCase = true) ||
                            text.contains("satip", ignoreCase = true)
                        if (looksLikeTuner) {
                            val ip = pkt.address?.hostAddress.orEmpty()
                            if (ip.isNotBlank()) found.add("http://$ip")
                        }
                    } catch (_: SocketTimeoutException) {
                        // continue until deadline
                    }
                }
            }
        }
        return found.toList()
    }

    private fun probeCommonHostnames(): List<String> {
        val candidates = listOf("hdhomerun.local")
        val resolved = mutableListOf<String>()
        for (host in candidates) {
            runCatching {
                val addr = InetSocketAddress(host, 80)
                if (!addr.isUnresolved) {
                    val ip = addr.address?.hostAddress.orEmpty()
                    if (ip.isNotBlank()) resolved.add("http://$ip")
                }
            }
        }
        return resolved
    }

    private fun collectBroadcastAddresses(): List<InetAddress> {
        val targets = linkedSetOf<InetAddress>()
        runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                for (ifAddr in nif.interfaceAddresses) {
                    val bcast = ifAddr.broadcast
                    if (bcast is Inet4Address) {
                        targets.add(bcast)
                    }
                }
            }
        }
        return targets.toList()
    }

    private fun normalizeBaseUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return runCatching {
            val uri = java.net.URI(withScheme)
            if (uri.host.isNullOrBlank()) null else withScheme
        }.getOrNull()
    }

    private fun stableHdhrChannelId(sourceId: String, guideNum: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("hdhr|$sourceId|$guideNum|$url".toByteArray(Charsets.UTF_8))
        return "hdhr_" + digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
