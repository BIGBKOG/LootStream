package com.example.data.remote

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.example.data.model.ContentRatingLimit
import com.example.data.model.HostProfile
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.WatchSession
import com.example.data.model.WatchStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class HostPairResult(
    val serverId: String,
    val serverName: String,
    val serverVersion: String,
    val hostPlatform: String,
    val accessToken: String
)

data class DiscoveredHost(
    val serverId: String,
    val serverName: String,
    val hostPlatform: String,
    val port: Int,
    val urls: List<String>,
    val requiresPin: Boolean,
    val quickCodeActive: Boolean
) {
    val primaryUrl: String get() = urls.firstOrNull().orEmpty()
}

data class GameAutoSavePayload(
    val stateBase64: String,
    val sramBase64: String,
    val updatedAt: Long = 0L
)

data class QuickPairPayload(
    val url: String,
    val code: String,
    val name: String = ""
)

data class HostSubtitleResult(
    val subtitleUrl: String,
    val source: String = "",
    val message: String = "",
    val content: String = ""
)

data class HostProfilesSyncPayload(
    val serverId: String,
    val serverName: String,
    val profiles: List<HostProfile>,
    val activeProfileId: String,
    val profileSetupCompleted: Boolean
)

data class HostLibrarySyncResult(
    val items: List<MediaItem>,
    val profilesPayload: HostProfilesSyncPayload?,
    val watchEvents: List<WatchSession> = emptyList()
)

class HostOfflineException(
    message: String = "Host computer is offline",
    cause: Throwable? = null
) : IOException(message, cause)

fun Throwable.isOfflineHostError(): Boolean {
    var cursor: Throwable? = this
    var depth = 0
    while (cursor != null && depth < 8) {
        if (cursor is HostOfflineException ||
            cursor is ConnectException ||
            cursor is SocketTimeoutException ||
            cursor is UnknownHostException ||
            cursor is NoRouteToHostException ||
            cursor is PortUnreachableException ||
            cursor is EOFException
        ) {
            return true
        }
        val msg = cursor.message.orEmpty().lowercase()
        if ("failed to connect" in msg ||
            "connection refused" in msg ||
            "connect timed out" in msg ||
            "timed out" in msg ||
            "network is unreachable" in msg ||
            "host is unreachable" in msg ||
            "econnrefused" in msg ||
            "econnreset" in msg ||
            "enetunreach" in msg ||
            "ehostunreach" in msg ||
            "broken pipe" in msg ||
            "host computer is offline" in msg
        ) {
            return true
        }
        cursor = cursor.cause
        depth++
    }
    return false
}

object LootStreamHostClient {

    private fun mapHostError(err: Throwable): Throwable {
        return when {
            err is HostOfflineException -> err
            err.isOfflineHostError() -> HostOfflineException("Host computer is offline", err)
            else -> err
        }
    }

    const val DISCOVERY_PORT = 8766
    const val DEFAULT_HTTP_PORT = 8765
    private const val DISCOVERY_MULTICAST_GROUP = "239.255.87.66"
    private const val DISCOVERY_PROBE = "LOOTSTREAM_DISCOVER_V1"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    fun normalizeServerUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        require(trimmed.isNotEmpty()) { "Host address cannot be empty" }
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    fun parsePairQrPayload(rawText: String): QuickPairPayload? {
        val text = rawText.trim()
        if (text.isEmpty()) return null

        if (text.startsWith("lootstream://", ignoreCase = true)) {
            return runCatching {
                val uri = URI(text)
                val query = uri.rawQuery.orEmpty()
                val params = HashMap<String, String>()
                if (query.isNotEmpty()) {
                    for (pair in query.split('&')) {
                        val eq = pair.indexOf('=')
                        if (eq > 0) {
                            val k = URLDecoder.decode(pair.substring(0, eq), "UTF-8")
                            val v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                            params[k] = v
                        }
                    }
                }
                val rawUrl = params["url"].orEmpty().trim()
                if (rawUrl.isBlank()) return@runCatching null
                val cleanCode = params["code"].orEmpty().filter { it.isDigit() }.take(6)
                val name = params["name"].orEmpty().trim()
                QuickPairPayload(
                    url = normalizeServerUrl(rawUrl),
                    code = cleanCode,
                    name = name
                )
            }.getOrNull()
        }

        if (text.startsWith("{") && text.endsWith("}")) {
            return runCatching {
                val obj = JSONObject(text)
                val rawUrl = obj.optString("url").trim()
                if (rawUrl.isBlank()) return@runCatching null
                val cleanCode = obj.optString("code", obj.optString("quickCode", ""))
                    .filter { it.isDigit() }
                    .take(6)
                QuickPairPayload(
                    url = normalizeServerUrl(rawUrl),
                    code = cleanCode,
                    name = obj.optString("name", obj.optString("serverName", "")).trim()
                )
            }.getOrNull()
        }

        if (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)) {
            return runCatching {
                QuickPairPayload(
                    url = normalizeServerUrl(text),
                    code = "",
                    name = ""
                )
            }.getOrNull()
        }

        return null
    }

    suspend fun discoverLanHosts(context: Context): List<DiscoveredHost> = withContext(Dispatchers.IO) {
        val localIps = getLocalIpv4Addresses()
        val found = linkedMapOf<String, DiscoveredHost>()

        // 1. Fast UDP broadcast/multicast discovery on port 8766
        runCatching {
            val targets = linkedSetOf<InetAddress>()
            targets.add(InetAddress.getByName("255.255.255.255"))
            targets.add(InetAddress.getByName(DISCOVERY_MULTICAST_GROUP))
            targets.add(InetAddress.getByName("10.0.2.2"))
            for (iface in NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()) {
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) {
                    val bcast = ia.broadcast
                    if (bcast is Inet4Address) {
                        targets.add(bcast)
                    }
                }
            }

            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 300
                val probeBytes = DISCOVERY_PROBE.toByteArray(Charsets.UTF_8)

                repeat(2) {
                    for (addr in targets) {
                        runCatching {
                            socket.send(DatagramPacket(probeBytes, probeBytes.size, addr, DISCOVERY_PORT))
                        }
                    }
                    Thread.sleep(60)
                }

                val buf = ByteArray(4096)
                val deadline = System.currentTimeMillis() + 950L
                while (System.currentTimeMillis() < deadline) {
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                        val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        if (!msg.startsWith("{")) continue
                        val json = JSONObject(msg)
                        if (json.optString("service") != "lootstream-host") continue

                        val senderIp = packet.address?.hostAddress
                        val port = json.optInt("port", DEFAULT_HTTP_PORT)
                        val rawUrls = buildList {
                            val arr = json.optJSONArray("urls")
                            if (arr != null) {
                                for (i in 0 until arr.length()) {
                                    val u = arr.optString(i).trim()
                                    if (u.isNotBlank()) add(u)
                                }
                            }
                            if (!senderIp.isNullOrBlank()) {
                                val senderUrl = "http://$senderIp:$port"
                                if (!contains(senderUrl)) add(0, senderUrl)
                            }
                        }
                        val prioritizedUrls = prioritizeUrlsForLocalSubnets(rawUrls, localIps)
                        val host = DiscoveredHost(
                            serverId = json.optString("serverId").ifBlank { prioritizedUrls.firstOrNull().orEmpty() },
                            serverName = json.optString("serverName").ifBlank { "LootStream Host" },
                            hostPlatform = json.optString("hostPlatform", "PC"),
                            port = port,
                            urls = prioritizedUrls,
                            requiresPin = json.optBoolean("requiresPin", false),
                            quickCodeActive = json.optBoolean("quickCodeActive", true)
                        )
                        if (host.urls.isNotEmpty()) {
                            found[host.serverId] = host
                        }
                    } catch (_: SocketTimeoutException) {
                        // Continue until deadline expires
                    }
                }
            }
        }

        if (found.isNotEmpty()) {
            return@withContext found.values.toList()
        }

        // 2. HTTP /24 subnet probe fallback if UDP broadcast is blocked on router
        val subnetPrefixes = localIps
            .filter { isPrivateIpv4(it) }
            .map { ip -> ip.substringBeforeLast('.') }
            .distinct()
            .take(2)

        val candidateHosts = buildList {
            add("10.0.2.2")
            for (prefix in subnetPrefixes) {
                for (octet in 1..254) {
                    val candidate = "$prefix.$octet"
                    if (!localIps.contains(candidate)) add(candidate)
                }
            }
        }

        if (candidateHosts.isNotEmpty()) {
            val probeClient = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(280, TimeUnit.MILLISECONDS)
                .readTimeout(350, TimeUnit.MILLISECONDS)
                .build()
            val semaphore = Semaphore(48)
            val probed = coroutineScope {
                candidateHosts.map { ip ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            probeHostInfo(probeClient, "http://$ip:$DEFAULT_HTTP_PORT")
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            for (h in probed) {
                found[h.serverId] = h
            }
        }

        found.values.toList()
    }

    private fun probeHostInfo(client: okhttp3.OkHttpClient, baseUrl: String): DiscoveredHost? {
        return runCatching {
            val req = Request.Builder().url("$baseUrl/api/info").get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val body = res.body?.string().orEmpty()
                val json = JSONObject(body)
                val serverName = json.optString("serverName")
                val serverId = json.optString("serverId")
                if (serverName.isBlank() && serverId.isBlank()) return null
                DiscoveredHost(
                    serverId = serverId.ifBlank { "host_${baseUrl.hashCode()}" },
                    serverName = serverName.ifBlank { "LootStream Host" },
                    hostPlatform = json.optString("hostPlatform", "PC"),
                    port = json.optInt("port", DEFAULT_HTTP_PORT),
                    urls = listOf(baseUrl),
                    requiresPin = json.optBoolean("requiresPin", false),
                    quickCodeActive = true
                )
            }
        }.getOrNull()
    }

    private fun getLocalIpv4Addresses(): List<String> {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .filter { !it.isLoopbackAddress }
                .mapNotNull { it.hostAddress }
        }.getOrDefault(emptyList())
    }

    private fun isPrivateIpv4(ip: String): Boolean {
        return ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")
    }

    private fun prioritizeUrlsForLocalSubnets(urls: List<String>, localIps: List<String>): List<String> {
        val localPrefixes = localIps.mapNotNull {
            val parts = it.split('.')
            if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}." else null
        }
        return urls.sortedByDescending { u ->
            val host = u.substringAfter("://").substringBefore(':')
            val matchesLocalSubnet = localPrefixes.any { host.startsWith(it) }
            when {
                matchesLocalSubnet -> 3
                isPrivateIpv4(host) -> 2
                else -> 1
            }
        }
    }

    suspend fun pairWithAnyDiscoveredHost(
        context: Context,
        quickCode: String,
        knownHosts: List<DiscoveredHost>,
        preferredUrl: String? = null
    ): Result<Pair<String, HostPairResult>> = withContext(Dispatchers.IO) {
        val cleanCode = quickCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return@withContext Result.failure(IllegalArgumentException("Enter the 6-digit Easy Login code shown on your PC"))
        }

        if (!preferredUrl.isNullOrBlank()) {
            val res = pairWithHost(context, preferredUrl, pin = "", quickCode = cleanCode)
            if (res.isSuccess) {
                return@withContext Result.success(normalizeServerUrl(preferredUrl) to res.getOrThrow())
            }
            val msg = res.exceptionOrNull()?.message.orEmpty()
            if (msg.contains("Incorrect", ignoreCase = true)) {
                return@withContext Result.failure(res.exceptionOrNull()!!)
            }
        }

        val hosts = knownHosts.ifEmpty { discoverLanHosts(context) }
        if (hosts.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "No LootStream Host found on this Wi-Fi. Open your Linux or Windows Host on the same Wi-Fi, or scan the QR code / enter IP manually."
                )
            )
        }

        var lastAuthError: Throwable? = null
        var lastConnError: Throwable? = null

        for (host in hosts) {
            for (url in host.urls) {
                if (url == preferredUrl) continue
                val res = pairWithHost(context, url, pin = "", quickCode = cleanCode)
                if (res.isSuccess) {
                    return@withContext Result.success(normalizeServerUrl(url) to res.getOrThrow())
                }
                val err = res.exceptionOrNull()
                if (err?.message?.contains("Incorrect", ignoreCase = true) == true) {
                    lastAuthError = err
                    break
                } else if (err != null) {
                    lastConnError = err
                }
            }
        }

        Result.failure(lastAuthError ?: lastConnError ?: IllegalStateException("Could not pair using that 6-digit code"))
    }

    suspend fun pairWithHost(
        context: Context,
        rawUrl: String,
        pin: String,
        quickCode: String = ""
    ): Result<HostPairResult> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(rawUrl)
            val client = ApiClient.getNoCacheOkHttpClient(context)
            val cleanQuickCode = quickCode.filter { it.isDigit() }

            val payload = JSONObject().apply {
                if (cleanQuickCode.isNotEmpty()) {
                    put("quickCode", cleanQuickCode)
                } else {
                    put("pin", pin.trim())
                }
                put("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android" })
            }

            val pairRequest = Request.Builder()
                .url("$baseUrl/api/pair")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(pairRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val code = response.code
                    val serverErr = runCatching { JSONObject(body).optString("error") }.getOrDefault("")
                    error(
                        when {
                            serverErr.isNotBlank() -> serverErr
                            code == 401 && cleanQuickCode.isNotEmpty() -> "Incorrect 6-digit code"
                            code == 401 -> "Incorrect pairing PIN"
                            else -> "Host pairing failed (HTTP $code)"
                        }
                    )
                }
                val json = JSONObject(body)
                val serverId = json.optString("serverId").ifBlank { "host_${baseUrl.hashCode()}" }
                val serverName = json.optString("serverName").ifBlank { "LootStream PC Host" }
                val version = json.optString("version", "1.0.0")
                val platform = json.optString("hostPlatform", "Windows")
                val token = json.optString("token", "")

                HostPairResult(
                    serverId = serverId,
                    serverName = serverName,
                    serverVersion = version,
                    hostPlatform = platform,
                    accessToken = token
                )
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun probeServerStatus(
        context: Context,
        server: HostServerConfig
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(2500, TimeUnit.MILLISECONDS)
                .readTimeout(4000, TimeUnit.MILLISECONDS)
                .build()
            val builder = Request.Builder()
                .url("$baseUrl/api/info")
                .get()
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Host probe failed (HTTP ${response.code})")
                }
                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                parseProfilesPayload(root, server)
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun fetchLibraryItems(
        context: Context,
        server: HostServerConfig
    ): Result<List<MediaItem>> = fetchLibraryResult(context, server).map { it.items }

    suspend fun fetchLibraryResult(
        context: Context,
        server: HostServerConfig
    ): Result<HostLibrarySyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()

            val builder = Request.Builder()
                .url("$baseUrl/api/library")
                .get()
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }

            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Host library sync failed (HTTP ${response.code})")
                }
                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                val items = parseLibraryJson(body, server)
                val profilesPayload = if (root.has("profiles")) {
                    parseProfilesPayload(root, server)
                } else {
                    null
                }
                val watchEvents = parseWatchEventsJson(root, server)
                HostLibrarySyncResult(
                    items = items,
                    profilesPayload = profilesPayload,
                    watchEvents = watchEvents
                )
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    fun parseWatchEventsJson(root: JSONObject, server: HostServerConfig): List<WatchSession> {
        val arr = root.optJSONArray("watchEvents") ?: return emptyList()
        val results = ArrayList<WatchSession>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawId = obj.optString("id").trim().ifBlank { continue }
            val profileId = obj.optString("profileId", "main").trim().ifBlank { "main" }
            val profileName = obj.optString("profileName", "Main").trim().ifBlank { "Main" }
            val remoteItemId = obj.optString("itemId").trim()
            val title = obj.optString("title").trim().ifBlank { "Untitled" }
            val mediaType = obj.optString("mediaType", "VIDEO").trim().ifBlank { "VIDEO" }
            val watchedMs = obj.optLong("watchedMs", 0L).coerceAtLeast(0L)
            if (watchedMs <= 0L) continue
            val timestampMs = obj.optLong("timestampMs", 0L).coerceAtLeast(0L)
            val startedAtMs = obj.optLong("startedAtMs", timestampMs).coerceAtLeast(0L)
            val hourOfDay = obj.optInt("hourOfDay", 0).coerceIn(0, 23)
            val dayOfWeek = obj.optInt("dayOfWeek", 0).coerceIn(0, 6)
            val genresArr = obj.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (g in 0 until genresArr.length()) {
                        val name = genresArr.optString(g).trim()
                        if (name.isNotEmpty()) add(name)
                    }
                }
            }
            val clientEventId = obj.optString("clientEventId").trim()
            val effectiveId = if (clientEventId.startsWith("andevt_")) clientEventId else "hostevt_${server.id}_$rawId"
            results.add(
                WatchSession(
                    id = effectiveId,
                    mediaId = if (remoteItemId.isNotBlank()) "host_${server.id}_$remoteItemId" else rawId,
                    serverId = server.id,
                    profileKey = "${server.id}_$profileId",
                    profileId = profileId,
                    profileName = profileName,
                    mediaTitle = title,
                    mediaType = mediaType,
                    genres = genres,
                    watchedMs = watchedMs,
                    startedAtMs = startedAtMs,
                    recordedAtMs = timestampMs,
                    hourOfDay = hourOfDay,
                    dayOfWeek = dayOfWeek
                )
            )
        }
        return results
    }

    fun parseProfilesPayload(root: JSONObject, server: HostServerConfig): HostProfilesSyncPayload {
        val activeId = root.optString("activeProfileId", "").trim()
        val setupCompleted = root.optBoolean("profileSetupCompleted", true)
        val serverName = root.optString("serverName", server.name).ifBlank { server.name }
        val arr = root.optJSONArray("profiles") ?: JSONArray()
        val parsed = ArrayList<HostProfile>(arr.length())
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val pid = p.optString("id").trim()
            if (pid.isBlank()) continue
            val name = p.optString("name", "Profile").trim().ifBlank { "Profile" }
            val maxRating = ContentRatingLimit.fromWire(p.optString("maxRating", "NC-17"))
            val color = p.optString("avatarColorHex", "#00E5FF").ifBlank { "#00E5FF" }
            val isDefault = p.optBoolean("isDefault", pid == "main")
            parsed.add(
                HostProfile(
                    serverId = server.id,
                    id = pid,
                    name = name,
                    maxRating = maxRating,
                    avatarColorHex = color,
                    isDefault = isDefault,
                    isActiveOnHost = (activeId.isNotBlank() && pid == activeId) || (activeId.isBlank() && i == 0),
                    createdAt = p.optLong("createdAt", 0L),
                    updatedAt = p.optLong("updatedAt", 0L)
                )
            )
        }
        return HostProfilesSyncPayload(
            serverId = server.id,
            serverName = serverName,
            profiles = parsed,
            activeProfileId = activeId,
            profileSetupCompleted = setupCompleted
        )
    }

    suspend fun fetchHostProfiles(
        context: Context,
        server: HostServerConfig
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
            val builder = Request.Builder()
                .url("$baseUrl/api/profiles")
                .get()
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            client.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                    error(err.ifBlank { "Unable to fetch profiles (HTTP ${response.code})" })
                }
                parseProfilesPayload(JSONObject(raw), server)
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun createHostProfile(
        context: Context,
        server: HostServerConfig,
        name: String,
        maxRating: ContentRatingLimit,
        avatarColorHex: String = "",
        select: Boolean = true
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
            val payload = JSONObject().apply {
                put("name", name.trim())
                put("maxRating", maxRating.wireValue)
                if (avatarColorHex.isNotBlank()) put("avatarColorHex", avatarColorHex)
                put("select", select)
            }
            val builder = Request.Builder()
                .url("$baseUrl/api/profiles")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            client.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                    error(err.ifBlank { "Unable to create profile (HTTP ${response.code})" })
                }
                parseProfilesPayload(JSONObject(raw), server)
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun selectHostProfile(
        context: Context,
        server: HostServerConfig,
        profileId: String
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
            val payload = JSONObject().apply {
                put("profileId", profileId)
            }
            val builder = Request.Builder()
                .url("$baseUrl/api/profiles/select")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            client.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                    error(err.ifBlank { "Unable to switch profile (HTTP ${response.code})" })
                }
                parseProfilesPayload(JSONObject(raw), server)
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun updateHostProfile(
        context: Context,
        server: HostServerConfig,
        profileId: String,
        name: String? = null,
        maxRating: ContentRatingLimit? = null
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val encodedId = Uri.encode(profileId)
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
            val payload = JSONObject().apply {
                if (!name.isNullOrBlank()) put("name", name.trim())
                if (maxRating != null) put("maxRating", maxRating.wireValue)
            }
            val builder = Request.Builder()
                .url("$baseUrl/api/profiles/$encodedId/update")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            client.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                    error(err.ifBlank { "Unable to update profile (HTTP ${response.code})" })
                }
                parseProfilesPayload(JSONObject(raw), server)
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun deleteHostProfile(
        context: Context,
        server: HostServerConfig,
        profileId: String
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val encodedId = Uri.encode(profileId)
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
            val builder = Request.Builder()
                .url("$baseUrl/api/profiles/$encodedId/delete")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            client.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                    error(err.ifBlank { "Unable to delete profile (HTTP ${response.code})" })
                }
                parseProfilesPayload(JSONObject(raw), server)
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    fun parseLibraryJson(rawJson: String, server: HostServerConfig): List<MediaItem> {
        val baseUrl = normalizeServerUrl(server.serverUrl)
        val root = JSONObject(rawJson)
        val array = root.optJSONArray("items") ?: JSONArray()
        val now = System.currentTimeMillis()
        val results = ArrayList<MediaItem>(array.length())

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val remoteId = obj.optString("id")
            if (remoteId.isBlank()) continue

            val mediaType = runCatching {
                MediaType.valueOf(obj.optString("mediaType", "VIDEO").uppercase())
            }.getOrDefault(MediaType.VIDEO)

            val watchStatus = runCatching {
                WatchStatus.valueOf(obj.optString("watchStatus", "UNWATCHED").uppercase())
            }.getOrDefault(WatchStatus.UNWATCHED)

            val relStream = obj.optString("streamUrl").ifBlank { "/api/stream/$remoteId" }
            val fullStreamUrl = if (relStream.startsWith("http://", true) || relStream.startsWith("https://", true)) {
                relStream
            } else {
                val normalizedPath = if (relStream.startsWith("/")) relStream else "/$relStream"
                "$baseUrl$normalizedPath"
            }

            val rawPoster = obj.optString("posterUrl", "").ifBlank { obj.optString("seriesPosterUrl", "") }
            val fullPoster = when {
                rawPoster.isBlank() -> ""
                rawPoster.startsWith("http://", true) || rawPoster.startsWith("https://", true) -> rawPoster
                else -> "$baseUrl${if (rawPoster.startsWith("/")) rawPoster else "/$rawPoster"}"
            }

            val rawBackdrop = obj.optString("backdropUrl", "")
            val fullBackdrop = when {
                rawBackdrop.isBlank() -> ""
                rawBackdrop.startsWith("http://", true) || rawBackdrop.startsWith("https://", true) -> rawBackdrop
                else -> "$baseUrl${if (rawBackdrop.startsWith("/")) rawBackdrop else "/$rawBackdrop"}"
            }

            val genresArr = obj.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (g in 0 until genresArr.length()) {
                        val name = genresArr.optString(g).trim()
                        if (name.isNotEmpty()) add(name)
                    }
                }
            }

            val castArr = obj.optJSONArray("cast")
            val castList = buildList {
                if (castArr != null) {
                    for (c in 0 until castArr.length()) {
                        val actor = castArr.optString(c).trim()
                        if (actor.isNotEmpty()) add(actor)
                    }
                }
            }

            val rawMetaUpdatedAt = obj.optLong("metadataUpdatedAt", 0L).coerceAtLeast(0L)
            val isHostManualMeta = obj.optBoolean("isMetadataManual", false)
            val effectiveMetaFetchedAt = if (isHostManualMeta && rawMetaUpdatedAt == 0L) 1L else rawMetaUpdatedAt

            val posMs = obj.optLong("playbackPositionMs", 0L).coerceAtLeast(0L)
            val durMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L)
            val seasonNum = if (obj.has("seasonNumber") && !obj.isNull("seasonNumber")) obj.optInt("seasonNumber") else null
            val episodeNum = if (obj.has("episodeNumber") && !obj.isNull("episodeNumber")) obj.optInt("episodeNumber") else null

            val rawSub = obj.optString("subtitleUrl", "")
            val fullSubUrl = when {
                rawSub.isBlank() -> ""
                rawSub.startsWith("http://", true) || rawSub.startsWith("https://", true) -> rawSub
                else -> "$baseUrl${if (rawSub.startsWith("/")) rawSub else "/$rawSub"}"
            }

            results.add(
                MediaItem(
                    id = "host_${server.id}_$remoteId",
                    title = obj.optString("title").ifBlank { "Untitled Media" },
                    subtitle = obj.optString("subtitle").ifBlank { server.name },
                    overview = obj.optString("overview", ""),
                    mediaType = mediaType,
                    sourceType = MediaSourceType.PC_HOST,
                    streamUrl = fullStreamUrl,
                    posterUrl = fullPoster,
                    backdropUrl = fullBackdrop,
                    durationMs = durMs,
                    playbackPositionMs = posMs,
                    releaseYear = if (obj.has("releaseYear") && !obj.isNull("releaseYear")) obj.optInt("releaseYear") else null,
                    communityRating = if (obj.has("communityRating") && !obj.isNull("communityRating")) obj.optDouble("communityRating") else null,
                    genres = genres,
                    cast = castList,
                    director = obj.optString("director", "").trim(),
                    imdbId = obj.optString("imdbId", "").trim(),
                    contentRating = ContentRatingLimit.normalizeItemRating(obj.optString("contentRating")),
                    metadataFetchedAt = effectiveMetaFetchedAt,
                    codecBadge = obj.optString("codecBadge", "HOST"),
                    serverId = server.id,
                    remoteItemId = remoteId,
                    seriesName = obj.optString("seriesName").takeIf { it.isNotBlank() },
                    seasonNumber = seasonNum,
                    episodeNumber = episodeNum,
                    isFavorite = obj.optBoolean("isFavorite", false),
                    isWatchlist = posMs > 5_000L,
                    watchStatus = watchStatus,
                    playCount = obj.optInt("playCount", 0),
                    lastPlayedAt = obj.optLong("lastPlayedAt", 0L),
                    addedAt = obj.optLong("addedAt", now - i),
                    fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                    subtitleUrl = fullSubUrl
                )
            )
        }
        return results
    }

    suspend fun reportPlaybackProgress(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        positionMs: Long,
        durationMs: Long,
        watchStatus: WatchStatus,
        profileId: String = "",
        profileName: String = "",
        watchedDeltaMs: Long = 0L,
        hourOfDay: Int = -1,
        dayOfWeek: Int = -1,
        clientEventId: String = "",
        genres: List<String> = emptyList(),
        mediaTitle: String = "",
        mediaType: String = ""
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val payload = JSONObject().apply {
                put("positionMs", positionMs.coerceAtLeast(0L))
                put("durationMs", durationMs.coerceAtLeast(0L))
                put("watchStatus", watchStatus.name)
                if (profileId.isNotBlank()) put("profileId", profileId)
                if (profileName.isNotBlank()) put("profileName", profileName)
                if (watchedDeltaMs > 0L) put("watchedDeltaMs", watchedDeltaMs)
                if (hourOfDay in 0..23) put("hourOfDay", hourOfDay)
                if (dayOfWeek in 0..6) put("dayOfWeek", dayOfWeek)
                if (clientEventId.isNotBlank()) put("clientEventId", clientEventId)
                if (genres.isNotEmpty()) put("genres", JSONArray(genres))
                if (mediaTitle.isNotBlank()) put("title", mediaTitle)
                if (mediaType.isNotBlank()) put("mediaType", mediaType)
            }
            val builder = Request.Builder()
                .url("$baseUrl/api/items/$remoteItemId/progress")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            ApiClient.getNoCacheOkHttpClient(context).newCall(builder.build()).execute().close()
        }
    }

    suspend fun markFavorite(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        favorite: Boolean
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val payload = JSONObject().apply { put("isFavorite", favorite) }
            val builder = Request.Builder()
                .url("$baseUrl/api/items/$remoteItemId/favorite")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            ApiClient.getNoCacheOkHttpClient(context).newCall(builder.build()).execute().close()
        }
    }

    suspend fun markWatchStatus(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        watchStatus: WatchStatus
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val payload = JSONObject().apply { put("watchStatus", watchStatus.name) }
            val builder = Request.Builder()
                .url("$baseUrl/api/items/$remoteItemId/watched")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            ApiClient.getNoCacheOkHttpClient(context).newCall(builder.build()).execute().close()
        }
    }

    suspend fun fetchGameAutoSave(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String
    ): GameAutoSavePayload? = withContext(Dispatchers.IO) {
        if (remoteItemId.isBlank()) return@withContext null
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val encodedId = Uri.encode(remoteItemId)
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()
            val builder = Request.Builder()
                .url("$baseUrl/api/games/$encodedId/autosave")
                .get()
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            client.newCall(builder.build()).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val raw = res.body?.string().orEmpty()
                if (raw.isBlank()) return@use null
                val json = JSONObject(raw)
                if (!json.optBoolean("exists", false)) return@use null
                val stateB64 = json.optString("stateBase64", "").trim()
                val sramB64 = json.optString("sramBase64", "").trim()
                if (stateB64.isEmpty() && sramB64.isEmpty()) return@use null
                GameAutoSavePayload(
                    stateBase64 = stateB64,
                    sramBase64 = sramB64,
                    updatedAt = json.optLong("updatedAt", 0L)
                )
            }
        }.getOrNull()
    }

    suspend fun uploadGameAutoSave(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        title: String,
        system: String,
        coreId: String,
        stateBytes: ByteArray?,
        sramBytes: ByteArray?
    ): Boolean = withContext(Dispatchers.IO) {
        if (remoteItemId.isBlank()) return@withContext false
        val stateB64 = if (stateBytes != null && stateBytes.isNotEmpty()) {
            Base64.encodeToString(stateBytes, Base64.NO_WRAP)
        } else {
            ""
        }
        val sramB64 = if (sramBytes != null && sramBytes.isNotEmpty()) {
            Base64.encodeToString(sramBytes, Base64.NO_WRAP)
        } else {
            ""
        }
        if (stateB64.isEmpty() && sramB64.isEmpty()) return@withContext false
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val encodedId = Uri.encode(remoteItemId)
            val payload = JSONObject().apply {
                put("title", title)
                put("system", system)
                put("coreId", coreId)
                put("stateBase64", stateB64)
                put("sramBase64", sramB64)
            }
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .writeTimeout(6, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .build()
            val builder = Request.Builder()
                .url("$baseUrl/api/games/$encodedId/autosave")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            client.newCall(builder.build()).execute().use { res ->
                res.isSuccessful
            }
        }.getOrDefault(false)
    }

    private fun resolveSubtitleEndpointUrl(baseUrl: String, rawPath: String, encodedId: String): String {
        val candidate = rawPath.trim().ifBlank { "/api/items/$encodedId/subtitles" }
        return if (candidate.startsWith("http://", true) || candidate.startsWith("https://", true)) {
            candidate
        } else {
            "$baseUrl${if (candidate.startsWith("/")) candidate else "/$candidate"}"
        }
    }

    suspend fun fetchHostSubtitleText(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String
    ): String? = withContext(Dispatchers.IO) {
        if (remoteItemId.isBlank()) return@withContext null
        runCatching {
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val encodedId = Uri.encode(remoteItemId)
            val builder = Request.Builder()
                .url("$baseUrl/api/items/$encodedId/subtitles?format=vtt")
                .get()
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            ApiClient.getNoCacheOkHttpClient(context).newCall(builder.build()).execute().use { res ->
                if (!res.isSuccessful) return@use null
                res.body?.string()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    suspend fun generateHostSubtitles(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String
    ): Result<HostSubtitleResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(remoteItemId.isNotBlank()) { "Missing host item ID" }
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val encodedId = Uri.encode(remoteItemId)
            val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .build()
            val builder = Request.Builder()
                .url("$baseUrl/api/items/$encodedId/subtitles/generate")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            client.newCall(builder.build()).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val serverErr = json?.optString("error").orEmpty()
                    error(serverErr.ifBlank { "Host subtitle generation failed (HTTP ${res.code})" })
                }
                val relUrl = json?.optString("subtitleUrl").orEmpty()
                HostSubtitleResult(
                    subtitleUrl = resolveSubtitleEndpointUrl(baseUrl, relUrl, encodedId),
                    source = json?.optString("source").orEmpty(),
                    message = json?.optString("message").orEmpty(),
                    content = json?.optString("content").orEmpty()
                )
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun saveHostSubtitles(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        content: String,
        format: String = "vtt"
    ): Result<HostSubtitleResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(remoteItemId.isNotBlank()) { "Missing host item ID" }
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val encodedId = Uri.encode(remoteItemId)
            val payload = JSONObject().apply {
                put("content", content)
                put("format", format)
            }
            val builder = Request.Builder()
                .url("$baseUrl/api/items/$encodedId/subtitles/save")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            ApiClient.getNoCacheOkHttpClient(context).newCall(builder.build()).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val serverErr = json?.optString("error").orEmpty()
                    error(serverErr.ifBlank { "Unable to save subtitles on host (HTTP ${res.code})" })
                }
                val relUrl = json?.optString("subtitleUrl").orEmpty()
                HostSubtitleResult(
                    subtitleUrl = resolveSubtitleEndpointUrl(baseUrl, relUrl, encodedId),
                    source = "custom",
                    message = json?.optString("message").orEmpty(),
                    content = json?.optString("content").orEmpty()
                )
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun deleteHostSubtitles(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            require(remoteItemId.isNotBlank()) { "Missing host item ID" }
            val baseUrl = normalizeServerUrl(server.serverUrl)
            val encodedId = Uri.encode(remoteItemId)
            val builder = Request.Builder()
                .url("$baseUrl/api/items/$encodedId/subtitles/delete")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            if (server.accessToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${server.accessToken}")
            }
            ApiClient.getNoCacheOkHttpClient(context).newCall(builder.build()).execute().use { res ->
                res.isSuccessful
            }
        }.recoverCatching { throw mapHostError(it) }
    }
}
