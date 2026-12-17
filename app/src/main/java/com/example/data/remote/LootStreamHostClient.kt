package com.example.data.remote

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Base64
import com.example.data.model.ConnectionQualityTier
import com.example.data.model.ConnectionRouteType
import com.example.data.model.ContentRatingLimit
import com.example.data.model.HostConnectionHealth
import com.example.data.model.HostGpuDevice
import com.example.data.model.HostProfile
import com.example.data.model.HostServerConfig
import com.example.data.model.HostTranscodeCapabilities
import com.example.data.model.HostUsbCoaxDetectResult
import com.example.data.model.HostUsbCoaxPlaylist
import com.example.data.model.HostUsbCoaxScanResult
import com.example.data.model.HostUsbCoaxTunerDevice
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.WatchSession
import com.example.data.model.WatchStatus
import com.example.preferences.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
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
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

data class HostPairResult(
    val serverId: String,
    val serverName: String,
    val serverVersion: String,
    val hostPlatform: String,
    val accessToken: String,
    val localUrl: String = "",
    val remoteUrl: String = ""
)

data class DiscoveredHost(
    val serverId: String,
    val serverName: String,
    val hostPlatform: String,
    val port: Int,
    val urls: List<String>,
    val requiresPin: Boolean,
    val quickCodeActive: Boolean,
    val routeLabel: String = "Wi-Fi LAN",
    val tailscaleUrl: String = "",
    val viaServerName: String = "",
    val itemCount: Int = 0
) {
    val primaryUrl: String get() = urls.firstOrNull().orEmpty()
}

data class GameAutoSavePayload(
    val stateBase64: String,
    val sramBase64: String,
    val updatedAt: Long = 0L
)

data class GameSaveSlotPayload(
    val slot: Int,
    val stateBase64: String,
    val updatedAt: Long = 0L
)

data class GameSavesBundlePayload(
    val stateBase64: String = "",
    val stateUpdatedAt: Long = 0L,
    val sramBase64: String = "",
    val sramUpdatedAt: Long = 0L,
    val slots: Map<Int, GameSaveSlotPayload> = emptyMap(),
    val syncKey: String = "",
    val updatedAt: Long = 0L
)

data class QuickPairPayload(
    val url: String,
    val code: String,
    val name: String = "",
    val remoteUrl: String = ""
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
    val profileSetupCompleted: Boolean,
    val transcodeCapabilities: HostTranscodeCapabilities? = null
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
            cursor is EOFException ||
            cursor is SSLHandshakeException ||
            cursor is SSLException ||
            cursor is ProtocolException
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
            "unexpected end of stream" in msg ||
            "connection reset" in msg ||
            "software caused connection abort" in msg ||
            "ssl" in msg ||
            "handshake" in msg ||
            "host computer is offline" in msg
        ) {
            return true
        }
        cursor = cursor.cause
        depth++
    }
    return false
}

internal fun Throwable.isTransientSocketError(): Boolean {
    var cursor: Throwable? = this
    var depth = 0
    while (cursor != null && depth < 6) {
        if (cursor is EOFException || cursor is ProtocolException || cursor is SocketTimeoutException) {
            return true
        }
        val msg = cursor.message.orEmpty().lowercase()
        if ("unexpected end of stream" in msg ||
            "connection reset" in msg ||
            "broken pipe" in msg ||
            "software caused connection abort" in msg ||
            "stream was reset" in msg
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
    private const val LOCAL_CONNECT_TIMEOUT_MS = 2200L
    private const val REMOTE_CONNECT_TIMEOUT_MS = 12_000L
    private const val REMOTE_READ_TIMEOUT_MS = 30_000L
    private const val REMOTE_WRITE_TIMEOUT_MS = 25_000L
    private const val DISCOVERY_MULTICAST_GROUP = "239.255.87.66"
    private const val DISCOVERY_PROBE = "LOOTSTREAM_DISCOVER_V1"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val activeBaseUrlByServerId = ConcurrentHashMap<String, String>()

    @Volatile
    var onServerRouteHealed: ((serverId: String, newLocalUrl: String?, newRemoteUrl: String?) -> Unit)? = null

    fun clearCachedRoutes() {
        activeBaseUrlByServerId.clear()
        ApiClient.clearActiveRouteOverrides()
    }

    fun getActiveBaseUrl(server: HostServerConfig): String {
        val active = activeBaseUrlByServerId[server.id]
        if (!active.isNullOrBlank()) return active
        val primary = server.serverUrl.trim().ifBlank { server.remoteUrl.trim() }
        return runCatching { normalizeServerUrl(primary) }.getOrDefault(primary)
    }

    /**
     * Normalizes a server URL cleanly without forcing a default port (e.g. never forces :8080)
     * and preserving https:// URLs and any already-specified port.
     */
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

    /**
     * Normalizes a host address/IP/URL for direct connections.
     * - Preserves https:// URLs without forcing any port.
     * - Preserves URLs that already specify a port (e.g. :8080, :8765, etc.).
     * - Only appends defaultPortIfMissing (default 8765) for bare http:// hosts or raw IPs with no port.
     */
    fun normalizeEndpointUrl(rawUrl: String, defaultPortIfMissing: Int = DEFAULT_HTTP_PORT): String {
        val normalized = normalizeServerUrl(rawUrl)
        if (normalized.startsWith("https://", ignoreCase = true)) {
            return normalized
        }
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return normalized
        if (uri.port > 0) {
            return normalized
        }
        val authority = uri.rawAuthority.orEmpty()
        val hasExplicitColonPort = if (authority.startsWith("[")) {
            authority.substringAfter("]", "").contains(":")
        } else {
            authority.contains(":")
        }
        if (hasExplicitColonPort || defaultPortIfMissing !in 1..65535) {
            return normalized
        }
        val host = uri.host ?: return normalized
        val formattedHost = if (host.contains(":") && !host.startsWith("[")) "[$host]" else host
        val path = uri.rawPath.orEmpty().trimEnd('/')
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "http://$formattedHost:$defaultPortIfMissing$path$query"
    }

    private fun normalizeEndpointUrlOrBlank(rawUrl: String, defaultPortIfMissing: Int = DEFAULT_HTTP_PORT): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        return runCatching { normalizeEndpointUrl(trimmed, defaultPortIfMissing) }.getOrDefault("")
    }

    fun isTailscaleAddress(rawUrlOrHost: String): Boolean {
        val candidate = rawUrlOrHost.trim()
        if (candidate.isBlank()) return false
        val normalized = runCatching { normalizeServerUrl(candidate) }.getOrNull() ?: candidate
        val host = runCatching { URI(normalized).host }.getOrNull()
            ?: candidate.substringAfter("://").substringBefore('/').substringBefore(':')
        val lower = host.lowercase()
        if (lower.endsWith(".ts.net")) return true
        val parts = lower.split('.')
        if (parts.size == 4) {
            val o1 = parts[0].toIntOrNull()
            val o2 = parts[1].toIntOrNull()
            if (o1 == 100 && o2 != null && o2 in 64..127) return true
        }
        return false
    }

    fun classifyConnectionRoute(rawUrlOrHost: String): ConnectionRouteType {
        val candidate = rawUrlOrHost.trim()
        if (candidate.isBlank()) return ConnectionRouteType.UNKNOWN
        if (isTailscaleAddress(candidate)) return ConnectionRouteType.TAILSCALE
        val normalized = runCatching { normalizeServerUrl(candidate) }.getOrNull() ?: candidate
        val host = (runCatching { URI(normalized).host }.getOrNull()
            ?: candidate.substringAfter("://").substringBefore('/').substringBefore(':')).lowercase()
        if (host == "localhost" || host == "127.0.0.1" || host.endsWith(".local") || host.endsWith(".lan") || isPrivateIpv4(host)) {
            return ConnectionRouteType.LOCAL_LAN
        }
        return ConnectionRouteType.REMOTE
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
                val port = params["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: DEFAULT_HTTP_PORT
                val rawUrl = params["url"].orEmpty().ifBlank { params["localUrl"].orEmpty() }.trim()
                val rawLocalIp = params["localIp"].orEmpty().ifBlank { params["lanIp"].orEmpty() }.trim()
                val localUrl = when {
                    rawUrl.isNotBlank() -> normalizeEndpointUrlOrBlank(rawUrl, port)
                    rawLocalIp.isNotBlank() -> normalizeEndpointUrlOrBlank(rawLocalIp, port)
                    else -> ""
                }

                val rawRemoteUrl = params["remoteUrl"].orEmpty().ifBlank { params["tailscaleUrl"].orEmpty() }.trim()
                val rawRemoteIp = params["remoteIp"].orEmpty().ifBlank { params["tailscaleIp"].orEmpty() }.trim()
                val remotePort = params["remotePort"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: port
                val remoteUrl = when {
                    rawRemoteUrl.isNotBlank() -> normalizeEndpointUrlOrBlank(rawRemoteUrl, remotePort)
                    rawRemoteIp.isNotBlank() -> normalizeEndpointUrlOrBlank(rawRemoteIp, remotePort)
                    else -> ""
                }

                val primaryUrl = localUrl.ifBlank { remoteUrl }
                if (primaryUrl.isBlank()) return@runCatching null
                val cleanCode = params["code"].orEmpty().filter { it.isDigit() }.take(6)
                val name = params["name"].orEmpty().trim()
                QuickPairPayload(
                    url = primaryUrl,
                    code = cleanCode,
                    name = name,
                    remoteUrl = remoteUrl
                )
            }.getOrNull()
        }

        if (text.startsWith("{") && text.endsWith("}")) {
            return runCatching {
                val obj = JSONObject(text)
                val port = obj.optInt("port", DEFAULT_HTTP_PORT).takeIf { it in 1..65535 } ?: DEFAULT_HTTP_PORT
                val rawUrl = obj.optString("url").ifBlank { obj.optString("localUrl") }.trim()
                val rawLocalIp = obj.optString("localIp").ifBlank { obj.optString("lanIp") }.trim()
                val localUrl = when {
                    rawUrl.isNotBlank() -> normalizeEndpointUrlOrBlank(rawUrl, port)
                    rawLocalIp.isNotBlank() -> normalizeEndpointUrlOrBlank(rawLocalIp, port)
                    else -> ""
                }

                val rawRemoteUrl = obj.optString("remoteUrl").ifBlank { obj.optString("tailscaleUrl") }.trim()
                val rawRemoteIp = obj.optString("remoteIp").ifBlank { obj.optString("tailscaleIp") }.trim()
                val remotePort = obj.optInt("remotePort", port).takeIf { it in 1..65535 } ?: port
                val remoteUrl = when {
                    rawRemoteUrl.isNotBlank() -> normalizeEndpointUrlOrBlank(rawRemoteUrl, remotePort)
                    rawRemoteIp.isNotBlank() -> normalizeEndpointUrlOrBlank(rawRemoteIp, remotePort)
                    else -> ""
                }

                val primaryUrl = localUrl.ifBlank { remoteUrl }
                if (primaryUrl.isBlank()) return@runCatching null
                val cleanCode = obj.optString("code", obj.optString("quickCode", ""))
                    .filter { it.isDigit() }
                    .take(6)
                QuickPairPayload(
                    url = primaryUrl,
                    code = cleanCode,
                    name = obj.optString("name", obj.optString("serverName", "")).trim(),
                    remoteUrl = remoteUrl
                )
            }.getOrNull()
        }

        if (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)) {
            return runCatching {
                val normalized = normalizeServerUrl(text)
                QuickPairPayload(
                    url = normalized,
                    code = "",
                    name = "",
                    remoteUrl = if (isTailscaleAddress(normalized)) normalized else ""
                )
            }.getOrNull()
        }

        return null
    }

    private fun swapHttpScheme(url: String): String? {
        return when {
            url.startsWith("http://", ignoreCase = true) -> "https://" + url.substring(7)
            url.startsWith("https://", ignoreCase = true) -> "http://" + url.substring(8)
            else -> null
        }
    }

    internal fun resolveCandidateBaseUrls(context: Context, server: HostServerConfig): List<String> {
        val prefs = AppPreferences(context.applicationContext)
        val serverLocal = server.serverUrl.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { normalizeServerUrl(it) }.getOrNull()
        }
        val serverRemote = server.remoteUrl.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { normalizeServerUrl(it) }.getOrNull()
        }
        val prefLocal = prefs.localHostUrl.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { normalizeServerUrl(it) }.getOrNull()
        }
        val prefRemote = prefs.remoteTailscaleUrl.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { normalizeServerUrl(it) }.getOrNull()
        }

        val matchesSavedPrimary = prefLocal.isNullOrBlank() || prefLocal == serverLocal
        val effectiveRemote = serverRemote ?: if (matchesSavedPrimary) prefRemote else null

        ApiClient.registerHostCredentials(
            localUrl = serverLocal ?: prefLocal,
            remoteUrl = effectiveRemote,
            token = server.accessToken.ifBlank { prefs.pairingToken }
        )

        val localIps = getLocalIpv4Addresses()
        val hasPrivateLan = localIps.any { isPrivateIpv4(it) }
        val activeCached = activeBaseUrlByServerId[server.id]?.takeIf { it.isNotBlank() }

        val primaryOrder = linkedSetOf<String>()
        if (!activeCached.isNullOrBlank()) {
            // Only keep cached route first if it matches current network capability (or is LAN on Wi-Fi)
            if (!isTailscaleAddress(activeCached) || !hasPrivateLan || serverLocal.isNullOrBlank()) {
                primaryOrder.add(activeCached)
            }
        }

        if (hasPrivateLan) {
            if (!serverLocal.isNullOrBlank()) primaryOrder.add(serverLocal)
            if (!prefLocal.isNullOrBlank() && matchesSavedPrimary) primaryOrder.add(prefLocal)
            if (!effectiveRemote.isNullOrBlank()) primaryOrder.add(effectiveRemote)
        } else {
            // Away from Wi-Fi (cellular / VPN): prioritize Tailscale first before wasting timeout on LAN IP
            if (!effectiveRemote.isNullOrBlank()) primaryOrder.add(effectiveRemote)
            if (!serverLocal.isNullOrBlank()) primaryOrder.add(serverLocal)
            if (!prefLocal.isNullOrBlank() && matchesSavedPrimary) primaryOrder.add(prefLocal)
        }

        val expanded = linkedSetOf<String>()
        expanded.addAll(primaryOrder)
        for (url in primaryOrder) {
            swapHttpScheme(url)?.let { expanded.add(it) }
        }
        return expanded.toList()
    }

    private fun buildClientForAttempt(
        baseClient: OkHttpClient,
        isLocalPrimaryWithFallback: Boolean,
        customReadTimeoutMs: Long? = null,
        customWriteTimeoutMs: Long? = null
    ): OkHttpClient {
        val connectMs = if (isLocalPrimaryWithFallback) LOCAL_CONNECT_TIMEOUT_MS else REMOTE_CONNECT_TIMEOUT_MS
        val readMs = customReadTimeoutMs ?: if (isLocalPrimaryWithFallback) 8_000L else REMOTE_READ_TIMEOUT_MS
        val writeMs = customWriteTimeoutMs ?: if (isLocalPrimaryWithFallback) 10_000L else REMOTE_WRITE_TIMEOUT_MS
        return baseClient.newBuilder()
            .connectTimeout(connectMs, TimeUnit.MILLISECONDS)
            .readTimeout(readMs, TimeUnit.MILLISECONDS)
            .writeTimeout(writeMs, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private inline fun <T> executeWithFallback(
        context: Context,
        server: HostServerConfig,
        customReadTimeoutMs: Long? = null,
        customWriteTimeoutMs: Long? = null,
        block: (baseUrl: String, client: OkHttpClient) -> T
    ): T {
        val candidates = resolveCandidateBaseUrls(context, server)
        if (candidates.isEmpty()) {
            throw HostOfflineException("No host URL configured")
        }

        val prefs = AppPreferences(context.applicationContext)
        val effectiveRemote = server.remoteUrl.trim().ifBlank { prefs.remoteTailscaleUrl.trim() }
        val baseClient = ApiClient.getNoCacheOkHttpClient(context)
        var lastOfflineError: Throwable? = null

        for ((index, baseUrl) in candidates.withIndex()) {
            val hasFallback = index < candidates.lastIndex
            val isLocalCandidate = hasFallback && !isTailscaleAddress(baseUrl)
            val client = buildClientForAttempt(
                baseClient = baseClient,
                isLocalPrimaryWithFallback = isLocalCandidate || hasFallback,
                customReadTimeoutMs = if (isLocalCandidate) {
                    customReadTimeoutMs?.coerceAtMost(14_000L)
                } else {
                    customReadTimeoutMs
                },
                customWriteTimeoutMs = if (isLocalCandidate) {
                    customWriteTimeoutMs?.coerceAtMost(14_000L)
                } else {
                    customWriteTimeoutMs
                }
            )
            var attempt = 0
            while (attempt < 2) {
                attempt++
                try {
                    val result = block(baseUrl, client)
                    activeBaseUrlByServerId[server.id] = baseUrl
                    ApiClient.markActiveHostRoute(server.serverUrl, effectiveRemote, baseUrl)
                    return result
                } catch (err: Throwable) {
                    if (attempt == 1 && err.isTransientSocketError()) {
                        continue
                    }
                    if (err.isOfflineHostError()) {
                        lastOfflineError = err
                        break
                    }
                    throw err
                }
            }
        }

        // Self-healing fallback: if host PC changed DHCP IP on the same Wi-Fi, run fast UDP probe matching serverId
        if (server.id.isNotBlank() && getLocalIpv4Addresses().any { isPrivateIpv4(it) }) {
            val rediscovered = runCatching {
                discoverUdpHostsBlocking(context, timeoutMs = 850L)
            }.getOrDefault(emptyList())
            val matchedHost = rediscovered.firstOrNull { it.serverId == server.id }
                ?: rediscovered.firstOrNull { it.serverName.equals(server.name, ignoreCase = true) }

            if (matchedHost != null) {
                val healedCandidates = matchedHost.urls
                    .mapNotNull { runCatching { normalizeServerUrl(it) }.getOrNull() }
                    .filter { it !in candidates }
                for (healedUrl in healedCandidates) {
                    val client = buildClientForAttempt(
                        baseClient = baseClient,
                        isLocalPrimaryWithFallback = true,
                        customReadTimeoutMs = customReadTimeoutMs,
                        customWriteTimeoutMs = customWriteTimeoutMs
                    )
                    try {
                        ApiClient.registerHostCredentials(healedUrl, effectiveRemote, server.accessToken)
                        val result = block(healedUrl, client)
                        activeBaseUrlByServerId[server.id] = healedUrl
                        ApiClient.markActiveHostRoute(server.serverUrl, effectiveRemote, healedUrl)
                        onServerRouteHealed?.invoke(server.id, healedUrl, null)
                        return result
                    } catch (err: Throwable) {
                        if (err.isOfflineHostError()) {
                            lastOfflineError = err
                        } else {
                            throw err
                        }
                    }
                }
            }
        }

        throw mapHostError(lastOfflineError ?: HostOfflineException("Host computer is offline"))
    }

    private fun Request.Builder.withHostAuth(server: HostServerConfig, directProbe: Boolean = true): Request.Builder {
        if (directProbe) {
            header(ApiClient.HEADER_DIRECT_HOST_PROBE, "1")
        }
        if (server.accessToken.isNotBlank()) {
            header("Authorization", "Bearer ${server.accessToken}")
        }
        return this
    }

    private fun discoverUdpHostsBlocking(context: Context, timeoutMs: Long = 1050L): List<DiscoveredHost> {
        val localIps = getLocalIpv4Addresses()
        val found = linkedMapOf<String, DiscoveredHost>()
        var multicastLock: WifiManager.MulticastLock? = null

        try {
            runCatching {
                val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                multicastLock = wifi?.createMulticastLock("LootStreamDiscovery")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }

            val targets = linkedSetOf<InetAddress>()
            val interfaceBindAddrs = linkedSetOf<InetAddress>()
            targets.add(InetAddress.getByName("255.255.255.255"))
            targets.add(InetAddress.getByName(DISCOVERY_MULTICAST_GROUP))
            targets.add(InetAddress.getByName("10.0.2.2"))

            runCatching {
                for (iface in NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()) {
                    if (!iface.isUp || iface.isLoopback) continue
                    for (ia in iface.interfaceAddresses) {
                        val bcast = ia.broadcast
                        if (bcast is Inet4Address) {
                            targets.add(bcast)
                        }
                        val addr = ia.address
                        if (addr is Inet4Address && !addr.isLoopbackAddress && isPrivateIpv4(addr.hostAddress.orEmpty())) {
                            interfaceBindAddrs.add(addr)
                            val prefix = addr.hostAddress?.substringBeforeLast('.')
                            if (!prefix.isNullOrBlank()) {
                                runCatching { targets.add(InetAddress.getByName("$prefix.255")) }
                            }
                        }
                    }
                }
            }

            // Use one wildcard receiver socket + best-effort per-interface probe senders so multi-homed
            // phones (Cellular/VPN + Wi-Fi) reliably send UDP discovery out the Wi-Fi LAN interface.
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 280
                val probeBytes = DISCOVERY_PROBE.toByteArray(Charsets.UTF_8)

                repeat(2) {
                    for (addr in targets) {
                        runCatching {
                            socket.send(DatagramPacket(probeBytes, probeBytes.size, addr, DISCOVERY_PORT))
                        }
                    }
                    for (localBind in interfaceBindAddrs) {
                        runCatching {
                            DatagramSocket(InetSocketAddress(localBind, 0)).use { ifaceSock ->
                                ifaceSock.broadcast = true
                                for (addr in targets) {
                                    runCatching {
                                        ifaceSock.send(DatagramPacket(probeBytes, probeBytes.size, addr, DISCOVERY_PORT))
                                    }
                                }
                            }
                        }
                    }
                    if (it == 0) Thread.sleep(55)
                }

                val buf = ByteArray(4096)
                val deadline = System.currentTimeMillis() + timeoutMs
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
                        val usesHttps = json.optBoolean("https", false) || json.optBoolean("useHttps", false)
                        val scheme = if (usesHttps) "https" else "http"
                        val rawUrls = buildList {
                            if (!senderIp.isNullOrBlank()) {
                                add("$scheme://$senderIp:$port")
                            }
                            val arr = json.optJSONArray("urls")
                            if (arr != null) {
                                for (i in 0 until arr.length()) {
                                    val u = arr.optString(i).trim()
                                    if (u.isNotBlank() && !contains(u)) add(u)
                                }
                            }
                        }
                        val prioritizedUrls = prioritizeUrlsForLocalSubnets(rawUrls, localIps)
                        val tsUrl = prioritizedUrls.firstOrNull { isTailscaleAddress(it) }.orEmpty()
                        val host = DiscoveredHost(
                            serverId = json.optString("serverId").ifBlank { prioritizedUrls.firstOrNull().orEmpty() },
                            serverName = json.optString("serverName").ifBlank { "LootStream Host" },
                            hostPlatform = json.optString("hostPlatform", "PC"),
                            port = port,
                            urls = prioritizedUrls,
                            requiresPin = json.optBoolean("requiresPin", false),
                            quickCodeActive = json.optBoolean("quickCodeActive", true),
                            routeLabel = if (senderIp != null && isTailscaleAddress(senderIp)) "Tailscale" else "Wi-Fi LAN",
                            tailscaleUrl = tsUrl,
                            itemCount = json.optInt("itemCount", 0)
                        )
                        if (host.urls.isNotEmpty()) {
                            found[host.serverId] = host
                        }
                    } catch (_: SocketTimeoutException) {
                        // Continue until deadline expires
                    }
                }
            }
        } catch (_: Throwable) {
            // Fall back to HTTP probing
        } finally {
            runCatching {
                if (multicastLock?.isHeld == true) {
                    multicastLock?.release()
                }
            }
        }
        return found.values.toList()
    }

    suspend fun discoverLanHosts(context: Context): List<DiscoveredHost> = withContext(Dispatchers.IO) {
        val localIps = getLocalIpv4Addresses()
        val found = linkedMapOf<String, DiscoveredHost>()
        val prefs = AppPreferences(context.applicationContext)

        // 1. Fast UDP broadcast/multicast discovery (:8766) + probe saved URLs in parallel
        val quickSavedCandidates = buildList {
            prefs.localHostUrl.trim().takeIf { it.isNotBlank() }?.let { add(it) }
            prefs.remoteTailscaleUrl.trim().takeIf { it.isNotBlank() }?.let { add(it) }
        }.flatMap { raw ->
            val norm = normalizeEndpointUrlOrBlank(raw)
            if (norm.isBlank()) emptyList() else listOfNotNull(norm, swapHttpScheme(norm))
        }.distinct()

        val probeClient = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
            .connectTimeout(550, TimeUnit.MILLISECONDS)
            .readTimeout(680, TimeUnit.MILLISECONDS)
            .build()

        coroutineScope {
            val udpDeferred = async(Dispatchers.IO) { discoverUdpHostsBlocking(context, timeoutMs = 1050L) }
            val savedDeferred = quickSavedCandidates.map { url ->
                async(Dispatchers.IO) { probeHostInfo(probeClient, url) }
            }
            for (h in udpDeferred.await()) {
                found[h.serverId] = h
            }
            for (h in savedDeferred.awaitAll().filterNotNull()) {
                val existing = found[h.serverId]
                found[h.serverId] = if (existing != null) mergeDiscoveredHosts(existing, h) else h
            }
        }

        if (found.isNotEmpty()) {
            return@withContext found.values.toList()
        }

        // 2. HTTP + HTTPS /24 subnet probe fallback if UDP broadcast is blocked on router/firewall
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
            val semaphore = Semaphore(64)
            val probed = coroutineScope {
                candidateHosts.map { ip ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            probeHostInfo(probeClient, "http://$ip:$DEFAULT_HTTP_PORT")
                                ?: probeHostInfo(probeClient, "https://$ip:$DEFAULT_HTTP_PORT")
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

    private fun mergeDiscoveredHosts(a: DiscoveredHost, b: DiscoveredHost): DiscoveredHost {
        val mergedUrls = (a.urls + b.urls).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val tsUrl = a.tailscaleUrl.ifBlank { b.tailscaleUrl }
            .ifBlank { mergedUrls.firstOrNull { isTailscaleAddress(it) }.orEmpty() }
        val hasLan = mergedUrls.any { !isTailscaleAddress(it) }
        val hasTs = tsUrl.isNotBlank() || mergedUrls.any { isTailscaleAddress(it) }
        val route = when {
            hasLan && hasTs -> "LAN + Tailscale"
            hasTs -> "Tailscale"
            a.viaServerName.isNotBlank() -> a.routeLabel
            else -> b.routeLabel.ifBlank { a.routeLabel }
        }
        return a.copy(
            serverName = a.serverName.ifBlank { b.serverName },
            hostPlatform = a.hostPlatform.ifBlank { b.hostPlatform },
            urls = mergedUrls,
            tailscaleUrl = tsUrl,
            routeLabel = route,
            viaServerName = a.viaServerName.ifBlank { b.viaServerName },
            itemCount = maxOf(a.itemCount, b.itemCount),
            quickCodeActive = a.quickCodeActive || b.quickCodeActive
        )
    }

    suspend fun discoverPeerHostsFromConnectedServer(
        context: Context,
        server: HostServerConfig
    ): List<DiscoveredHost> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithFallback(
                context = context,
                server = server,
                customReadTimeoutMs = 4_500L
            ) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/peers/discover")
                    .withHostAuth(server)
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use emptyList()
                    val body = res.body?.string().orEmpty()
                    if (body.isBlank()) return@use emptyList()
                    val json = JSONObject(body)
                    val arr = json.optJSONArray("peers") ?: return@use emptyList()
                    val out = mutableListOf<DiscoveredHost>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val peerId = obj.optString("serverId").trim()
                        if (peerId.isBlank() || peerId == server.id) continue
                        val rawUrls = buildList {
                            val uArr = obj.optJSONArray("urls")
                            if (uArr != null) {
                                for (k in 0 until uArr.length()) {
                                    val u = normalizeEndpointUrlOrBlank(uArr.optString(k))
                                    if (u.isNotBlank() && !contains(u)) add(u)
                                }
                            }
                            val pUrl = normalizeEndpointUrlOrBlank(obj.optString("primaryUrl"))
                            if (pUrl.isNotBlank() && !contains(pUrl)) add(0, pUrl)
                            val ts = normalizeEndpointUrlOrBlank(obj.optString("tailscaleUrl"))
                            if (ts.isNotBlank() && !contains(ts)) add(ts)
                        }
                        if (rawUrls.isEmpty()) continue
                        val tsUrl = normalizeEndpointUrlOrBlank(obj.optString("tailscaleUrl"))
                            .ifBlank { rawUrls.firstOrNull { isTailscaleAddress(it) }.orEmpty() }
                        val routeType = obj.optString("routeType").trim()
                        val routeLabel = when {
                            routeType.equals("TAILSCALE", ignoreCase = true) || tsUrl.isNotBlank() -> "Tailscale • Via ${server.name}"
                            else -> "LAN • Via ${server.name}"
                        }
                        out.add(
                            DiscoveredHost(
                                serverId = peerId,
                                serverName = obj.optString("serverName").ifBlank { "LootStream Peer" },
                                hostPlatform = obj.optString("hostPlatform", "PC"),
                                port = obj.optInt("port", DEFAULT_HTTP_PORT),
                                urls = rawUrls,
                                requiresPin = obj.optBoolean("requiresPin", false),
                                quickCodeActive = obj.optBoolean("quickCodeActive", true),
                                routeLabel = routeLabel,
                                tailscaleUrl = tsUrl,
                                viaServerName = server.name,
                                itemCount = obj.optInt("itemCount", 0)
                            )
                        )
                    }
                    out
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun discoverAllHosts(
        context: Context,
        connectedServers: List<HostServerConfig>
    ): List<DiscoveredHost> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, DiscoveredHost>()
        val probeClient = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
            .connectTimeout(900, TimeUnit.MILLISECONDS)
            .readTimeout(1200, TimeUnit.MILLISECONDS)
            .build()

        val savedRemoteUrls = connectedServers
            .flatMap { listOf(it.serverUrl, it.remoteUrl) }
            .mapNotNull { raw -> normalizeEndpointUrlOrBlank(raw).takeIf { it.isNotBlank() } }
            .distinct()

        coroutineScope {
            val lanDeferred = async(Dispatchers.IO) { discoverLanHosts(context) }
            val peerQueries = connectedServers.filter { it.isActive }.map { srv ->
                async(Dispatchers.IO) { discoverPeerHostsFromConnectedServer(context, srv) }
            }
            val savedProbeQueries = savedRemoteUrls.map { url ->
                async(Dispatchers.IO) { probeHostInfo(probeClient, url) }
            }

            for (h in lanDeferred.await()) {
                found[h.serverId] = found[h.serverId]?.let { mergeDiscoveredHosts(it, h) } ?: h
            }
            for (peerList in peerQueries.awaitAll()) {
                for (h in peerList) {
                    found[h.serverId] = found[h.serverId]?.let { mergeDiscoveredHosts(it, h) } ?: h
                }
            }
            for (h in savedProbeQueries.awaitAll().filterNotNull()) {
                found[h.serverId] = found[h.serverId]?.let { mergeDiscoveredHosts(it, h) } ?: h
            }
        }
        found.values.toList()
    }

    private fun probeHostInfo(client: OkHttpClient, baseUrl: String): DiscoveredHost? {
        return runCatching {
            val req = Request.Builder()
                .url("$baseUrl/api/info")
                .header(ApiClient.HEADER_DIRECT_HOST_PROBE, "1")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val body = res.body?.string().orEmpty()
                val json = JSONObject(body)
                val serverName = json.optString("serverName")
                val serverId = json.optString("serverId")
                if (serverName.isBlank() && serverId.isBlank()) return null
                val remoteUrlsArr = json.optJSONArray("remoteUrls")
                var tsUrl = normalizeEndpointUrlOrBlank(json.optString("remoteUrl"))
                if (tsUrl.isBlank() && remoteUrlsArr != null) {
                    for (i in 0 until remoteUrlsArr.length()) {
                        val candidate = normalizeEndpointUrlOrBlank(remoteUrlsArr.optString(i))
                        if (isTailscaleAddress(candidate)) {
                            tsUrl = candidate
                            break
                        }
                    }
                }
                if (tsUrl.isBlank() && isTailscaleAddress(baseUrl)) {
                    tsUrl = baseUrl
                }
                DiscoveredHost(
                    serverId = serverId.ifBlank { "host_${baseUrl.hashCode()}" },
                    serverName = serverName.ifBlank { "LootStream Host" },
                    hostPlatform = json.optString("hostPlatform", "PC"),
                    port = json.optInt("port", DEFAULT_HTTP_PORT),
                    urls = listOfNotNull(baseUrl, tsUrl.takeIf { it.isNotBlank() && it != baseUrl }).distinct(),
                    requiresPin = json.optBoolean("requiresPin", false),
                    quickCodeActive = true,
                    routeLabel = if (isTailscaleAddress(baseUrl)) "Tailscale" else "Wi-Fi LAN",
                    tailscaleUrl = tsUrl,
                    itemCount = json.optInt("itemCount", 0)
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
        preferredUrl: String? = null,
        remoteUrl: String? = null
    ): Result<Pair<String, HostPairResult>> = withContext(Dispatchers.IO) {
        val cleanCode = quickCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return@withContext Result.failure(IllegalArgumentException("Enter the 6-digit Easy Login code shown on your PC"))
        }

        val normalizedPreferred = preferredUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { normalizeEndpointUrl(it) }
        val normalizedRemote = remoteUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { normalizeEndpointUrl(it) }

        if (!normalizedPreferred.isNullOrBlank()) {
            val timeoutMs = if (!normalizedRemote.isNullOrBlank() || knownHosts.isNotEmpty()) LOCAL_CONNECT_TIMEOUT_MS else REMOTE_CONNECT_TIMEOUT_MS
            val res = pairWithHost(context, normalizedPreferred, pin = "", quickCode = cleanCode, connectTimeoutMs = timeoutMs)
            if (res.isSuccess) {
                val result = res.getOrThrow().copy(localUrl = normalizedPreferred, remoteUrl = normalizedRemote.orEmpty())
                return@withContext Result.success(normalizedPreferred to result)
            }
            val msg = res.exceptionOrNull()?.message.orEmpty()
            if (msg.contains("Incorrect", ignoreCase = true)) {
                return@withContext Result.failure(res.exceptionOrNull()!!)
            }
        }

        // If user entered a remote Tailscale URL/IP explicitly without a local URL, try it first before slow LAN scan
        if (normalizedPreferred.isNullOrBlank() && !normalizedRemote.isNullOrBlank()) {
            val res = pairWithHost(context, normalizedRemote, pin = "", quickCode = cleanCode, connectTimeoutMs = REMOTE_CONNECT_TIMEOUT_MS)
            if (res.isSuccess) {
                val result = res.getOrThrow().copy(localUrl = normalizedPreferred.orEmpty(), remoteUrl = normalizedRemote)
                return@withContext Result.success(normalizedRemote to result)
            }
            val msg = res.exceptionOrNull()?.message.orEmpty()
            if (msg.contains("Incorrect", ignoreCase = true)) {
                return@withContext Result.failure(res.exceptionOrNull()!!)
            }
        }

        val hosts = knownHosts.ifEmpty { discoverLanHosts(context) }
        var lastAuthError: Throwable? = null
        var lastConnError: Throwable? = null

        for (host in hosts) {
            for (url in host.urls) {
                val normalizedCandidate = normalizeServerUrl(url)
                if (normalizedCandidate == normalizedPreferred) continue
                val res = pairWithHost(context, normalizedCandidate, pin = "", quickCode = cleanCode, connectTimeoutMs = LOCAL_CONNECT_TIMEOUT_MS)
                if (res.isSuccess) {
                    val result = res.getOrThrow().copy(localUrl = normalizedCandidate, remoteUrl = normalizedRemote.orEmpty())
                    return@withContext Result.success(normalizedCandidate to result)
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

        if (!normalizedRemote.isNullOrBlank() && !normalizedPreferred.isNullOrBlank() && normalizedRemote != normalizedPreferred) {
            val res = pairWithHost(context, normalizedRemote, pin = "", quickCode = cleanCode, connectTimeoutMs = REMOTE_CONNECT_TIMEOUT_MS)
            if (res.isSuccess) {
                val result = res.getOrThrow().copy(localUrl = normalizedPreferred, remoteUrl = normalizedRemote)
                return@withContext Result.success(normalizedPreferred to result)
            }
            val err = res.exceptionOrNull()
            if (err != null) lastConnError = err
        }

        if (hosts.isEmpty() && normalizedRemote.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "No LootStream Host found on this Wi-Fi. Open your Linux or Windows Host on the same Wi-Fi, or scan the QR code / enter Tailscale IP."
                )
            )
        }

        Result.failure(lastAuthError ?: lastConnError ?: IllegalStateException("Could not pair using that 6-digit code"))
    }

    suspend fun pairWithHost(
        context: Context,
        rawUrl: String,
        pin: String,
        quickCode: String = "",
        remoteFallbackUrl: String = "",
        connectTimeoutMs: Long = REMOTE_CONNECT_TIMEOUT_MS
    ): Result<HostPairResult> = withContext(Dispatchers.IO) {
        val primary = normalizeEndpointUrlOrBlank(rawUrl)
        val remote = normalizeEndpointUrlOrBlank(remoteFallbackUrl)
        val baseCandidates = buildList {
            if (primary.isNotBlank()) add(primary)
            if (remote.isNotBlank()) add(remote)
        }
        val candidates = linkedSetOf<String>().apply {
            addAll(baseCandidates)
            for (url in baseCandidates) {
                swapHttpScheme(url)?.let { add(it) }
            }
        }
        if (candidates.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Host address cannot be empty"))
        }

        val cleanQuickCode = quickCode.filter { it.isDigit() }
        var lastError: Throwable? = null
        val candidateList = candidates.toList()

        for ((idx, baseUrl) in candidateList.withIndex()) {
            val hasNext = idx < candidateList.lastIndex
            val effectiveConnectMs = if (hasNext) LOCAL_CONNECT_TIMEOUT_MS else connectTimeoutMs
            val effectiveReadMs = if (hasNext) 6_000L else REMOTE_READ_TIMEOUT_MS

            var socketAttempt = 0
            while (socketAttempt < 2) {
                socketAttempt++
                val attempt = runCatching {
                    val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                        .connectTimeout(effectiveConnectMs, TimeUnit.MILLISECONDS)
                        .readTimeout(effectiveReadMs, TimeUnit.MILLISECONDS)
                        .writeTimeout(REMOTE_WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .retryOnConnectionFailure(true)
                        .build()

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
                        .header(ApiClient.HEADER_DIRECT_HOST_PROBE, "1")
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
                        val serverReportedRemote = json.optString("tailscaleIp").ifBlank {
                            json.optString("remoteIp")
                        }.trim().let { normalizeEndpointUrlOrBlank(it) }
                        val effectiveRemote = when {
                            isTailscaleAddress(baseUrl) -> baseUrl
                            remote.isNotBlank() -> remote
                            else -> serverReportedRemote
                        }
                        val effectiveLocal = when {
                            !isTailscaleAddress(baseUrl) -> baseUrl
                            primary.isNotBlank() && !isTailscaleAddress(primary) -> primary
                            else -> ""
                        }

                        activeBaseUrlByServerId[serverId] = baseUrl
                        ApiClient.registerHostCredentials(effectiveLocal, effectiveRemote, token)
                        ApiClient.markActiveHostRoute(effectiveLocal, effectiveRemote, baseUrl)

                        HostPairResult(
                            serverId = serverId,
                            serverName = serverName,
                            serverVersion = version,
                            hostPlatform = platform,
                            accessToken = token,
                            localUrl = effectiveLocal,
                            remoteUrl = effectiveRemote
                        )
                    }
                }

                if (attempt.isSuccess) {
                    return@withContext attempt
                }

                val err = attempt.exceptionOrNull()!!
                if (socketAttempt == 1 && err.isTransientSocketError()) {
                    continue
                }
                if (err.isOfflineHostError() && hasNext) {
                    lastError = err
                    break
                }
                return@withContext Result.failure(mapHostError(err))
            }
        }

        Result.failure(mapHostError(lastError ?: HostOfflineException("Host computer is offline")))
    }

    suspend fun probeServerStatus(
        context: Context,
        server: HostServerConfig
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithFallback(context, server, customReadTimeoutMs = 10_000L) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/info")
                    .withHostAuth(server)
                    .get()
                    .build()
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Host probe failed (HTTP ${response.code})")
                    }
                    val body = response.body?.string().orEmpty()
                    val root = JSONObject(body)
                    parseProfilesPayload(root, server)
                }
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    /**
     * Measures real connection health between this client device and the host server:
     * - Resolves the active working route (Local Wi-Fi LAN vs Tailscale VPN)
     * - Measures 3 rapid RTT samples for median Ping (ms) and Jitter (ms)
     * - Optionally downloads a 256 KiB - 512 KiB RAM burst from /api/network/probe to measure real Mbps
     */
    suspend fun measureServerConnection(
        context: Context,
        server: HostServerConfig,
        includeSpeedTest: Boolean = true
    ): HostConnectionHealth = withContext(Dispatchers.IO) {
        val initialActiveUrl = getActiveBaseUrl(server)
        val result = runCatching {
            executeWithFallback(context, server, customReadTimeoutMs = 12_000L) { baseUrl, client ->
                var useProbeEndpoint = true
                val rttSamplesMs = ArrayList<Long>(3)

                for (attempt in 0 until 3) {
                    val targetPath = if (useProbeEndpoint) "/api/network/probe?bytes=0" else "/api/info"
                    val req = Request.Builder()
                        .url("$baseUrl$targetPath")
                        .withHostAuth(server)
                        .header("Cache-Control", "no-cache")
                        .get()
                        .build()
                    val t0 = System.nanoTime()
                    client.newCall(req).execute().use { resp ->
                        val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                        if (resp.code == 404 && useProbeEndpoint) {
                            useProbeEndpoint = false
                            // Retry this sample against /api/info for older hosts
                            val fbReq = Request.Builder()
                                .url("$baseUrl/api/info")
                                .withHostAuth(server)
                                .header("Cache-Control", "no-cache")
                                .get()
                                .build()
                            val fbT0 = System.nanoTime()
                            client.newCall(fbReq).execute().use { fbResp ->
                                val fbMs = ((System.nanoTime() - fbT0) / 1_000_000L).coerceAtLeast(1L)
                                if (!fbResp.isSuccessful) error("Host probe failed (HTTP ${fbResp.code})")
                                fbResp.body?.string()
                                rttSamplesMs.add(fbMs)
                            }
                        } else if (!resp.isSuccessful) {
                            error("Host probe failed (HTTP ${resp.code})")
                        } else {
                            resp.body?.string()
                            rttSamplesMs.add(elapsedMs)
                        }
                    }
                }

                val sortedRtt = rttSamplesMs.sorted()
                val medianPingMs = sortedRtt[sortedRtt.size / 2].toInt()
                val jitterMs = if (rttSamplesMs.size >= 2) {
                    var diffSum = 0L
                    for (i in 1 until rttSamplesMs.size) {
                        diffSum += kotlin.math.abs(rttSamplesMs[i] - rttSamplesMs[i - 1])
                    }
                    (diffSum / (rttSamplesMs.size - 1)).toInt()
                } else {
                    0
                }

                var measuredMbps: Double? = null
                if (includeSpeedTest && useProbeEndpoint) {
                    val burstBytes = when {
                        medianPingMs <= 60 -> 524_288
                        medianPingMs <= 160 -> 262_144
                        else -> 131_072
                    }
                    val speedReq = Request.Builder()
                        .url("$baseUrl/api/network/probe?bytes=$burstBytes")
                        .withHostAuth(server)
                        .header("Cache-Control", "no-cache")
                        .get()
                        .build()
                    val tStart = System.nanoTime()
                    client.newCall(speedReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val stream = resp.body?.byteStream()
                            if (stream != null) {
                                val buf = ByteArray(16_384)
                                var totalRead = 0L
                                while (true) {
                                    val n = stream.read(buf)
                                    if (n <= 0) break
                                    totalRead += n
                                }
                                val elapsedNs = (System.nanoTime() - tStart).coerceAtLeast(1_000_000L)
                                if (totalRead >= 16_384L) {
                                    val elapsedSec = elapsedNs / 1_000_000_000.0
                                    measuredMbps = (totalRead * 8.0) / (elapsedSec * 1_000_000.0)
                                }
                            }
                        }
                    }
                }

                val routeType = classifyConnectionRoute(baseUrl)
                val tier = HostConnectionHealth.evaluateTier(
                    pingMs = medianPingMs,
                    speedMbps = measuredMbps,
                    isOnline = true
                )
                HostConnectionHealth(
                    serverId = server.id,
                    serverName = server.name,
                    activeUrl = baseUrl,
                    routeType = routeType,
                    tier = tier,
                    pingMs = medianPingMs,
                    jitterMs = jitterMs,
                    speedMbps = measuredMbps,
                    measuredAtMs = System.currentTimeMillis(),
                    isTesting = false,
                    errorMessage = null
                )
            }
        }

        result.getOrElse { err ->
            val mapped = mapHostError(err)
            val fallbackRoute = classifyConnectionRoute(initialActiveUrl)
            HostConnectionHealth(
                serverId = server.id,
                serverName = server.name,
                activeUrl = initialActiveUrl,
                routeType = fallbackRoute,
                tier = ConnectionQualityTier.OFFLINE,
                pingMs = null,
                jitterMs = null,
                speedMbps = null,
                measuredAtMs = System.currentTimeMillis(),
                isTesting = false,
                errorMessage = mapped.message ?: "Host unreachable"
            )
        }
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
            executeWithFallback(context, server, customReadTimeoutMs = REMOTE_READ_TIMEOUT_MS) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/library")
                    .withHostAuth(server)
                    .get()
                    .build()

                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Host library sync failed (HTTP ${response.code})")
                    }
                    val body = response.body?.string().orEmpty()
                    val root = JSONObject(body)
                    val items = parseLibraryJson(body, server, resolvedBaseUrl = baseUrl)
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
            profileSetupCompleted = setupCompleted,
            transcodeCapabilities = parseTranscodeCapabilities(root, server.id)
        )
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    fun parseTranscodeCapabilities(root: JSONObject, serverId: String): HostTranscodeCapabilities? {
        val tc = root.optJSONObject("transcode")
            ?: if (root.has("ffmpegAvailable") || root.has("intelAvailable") || root.has("amdAvailable")) root else return null
        val devicesArr = tc.optJSONArray("gpuDevices")
        val devices = buildList {
            if (devicesArr != null) {
                for (i in 0 until devicesArr.length()) {
                    val d = devicesArr.optJSONObject(i) ?: continue
                    val name = d.optString("name").trim()
                    val vendor = d.optString("vendor").trim()
                    val device = d.optString("device").trim()
                    if (name.isNotEmpty() || vendor.isNotEmpty()) {
                        add(
                            HostGpuDevice(
                                vendor = vendor.ifBlank { "GPU" },
                                device = device,
                                name = name.ifBlank { "$vendor GPU" }
                            )
                        )
                    }
                }
            }
        }
        return HostTranscodeCapabilities(
            serverId = serverId,
            ffmpegAvailable = tc.optBoolean("ffmpegAvailable", false),
            intelAvailable = tc.optBoolean("intelAvailable", false),
            amdAvailable = tc.optBoolean("amdAvailable", false),
            intelEncoders = parseStringArray(tc.optJSONArray("intelEncoders")),
            amdEncoders = parseStringArray(tc.optJSONArray("amdEncoders")),
            softwareEncoders = parseStringArray(tc.optJSONArray("softwareEncoders")),
            gpuDevices = devices,
            activeBackendLabel = tc.optString("activeBackendLabel").trim(),
            preferredVendor = tc.optString("preferredVendor", "auto").trim().ifBlank { "auto" },
            preferredCodec = tc.optString("preferredCodec", "h264").trim().ifBlank { "h264" },
            defaultMaxHeight = tc.optInt("defaultMaxHeight", 1080),
            defaultBitrate = tc.optString("defaultBitrate", "8M").trim().ifBlank { "8M" },
            hwDecode = tc.optBoolean("hwDecode", true)
        )
    }

    suspend fun fetchTranscodeCapabilities(
        context: Context,
        server: HostServerConfig,
        refresh: Boolean = false
    ): Result<HostTranscodeCapabilities> = withContext(Dispatchers.IO) {
        runCatching {
            val suffix = if (refresh) "?refresh=1" else ""
            executeWithFallback(context, server, customReadTimeoutMs = 15_000L) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/transcode/capabilities$suffix")
                    .withHostAuth(server)
                    .get()
                    .build()
                client.newCall(req).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        error("Unable to read host GPU capabilities (HTTP ${response.code})")
                    }
                    parseTranscodeCapabilities(JSONObject(raw), server.id)
                        ?: error("Host did not report hardware transcoding metadata")
                }
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun fetchHostProfiles(
        context: Context,
        server: HostServerConfig
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/profiles")
                    .withHostAuth(server)
                    .get()
                    .build()
                client.newCall(req).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                        error(err.ifBlank { "Unable to fetch profiles (HTTP ${response.code})" })
                    }
                    parseProfilesPayload(JSONObject(raw), server)
                }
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
            val payload = JSONObject().apply {
                put("name", name.trim())
                put("maxRating", maxRating.wireValue)
                if (avatarColorHex.isNotBlank()) put("avatarColorHex", avatarColorHex)
                put("select", select)
            }
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/profiles")
                    .withHostAuth(server)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                        error(err.ifBlank { "Unable to create profile (HTTP ${response.code})" })
                    }
                    parseProfilesPayload(JSONObject(raw), server)
                }
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun selectHostProfile(
        context: Context,
        server: HostServerConfig,
        profileId: String
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("profileId", profileId)
            }
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/profiles/select")
                    .withHostAuth(server)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                        error(err.ifBlank { "Unable to switch profile (HTTP ${response.code})" })
                    }
                    parseProfilesPayload(JSONObject(raw), server)
                }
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
            val encodedId = Uri.encode(profileId)
            val payload = JSONObject().apply {
                if (!name.isNullOrBlank()) put("name", name.trim())
                if (maxRating != null) put("maxRating", maxRating.wireValue)
            }
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/profiles/$encodedId/update")
                    .withHostAuth(server)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                        error(err.ifBlank { "Unable to update profile (HTTP ${response.code})" })
                    }
                    parseProfilesPayload(JSONObject(raw), server)
                }
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun deleteHostProfile(
        context: Context,
        server: HostServerConfig,
        profileId: String
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedId = Uri.encode(profileId)
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/profiles/$encodedId/delete")
                    .withHostAuth(server)
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val err = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                        error(err.ifBlank { "Unable to delete profile (HTTP ${response.code})" })
                    }
                    parseProfilesPayload(JSONObject(raw), server)
                }
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    fun parseLibraryJson(
        rawJson: String,
        server: HostServerConfig,
        resolvedBaseUrl: String = normalizeServerUrl(server.serverUrl)
    ): List<MediaItem> {
        val baseUrl = normalizeServerUrl(resolvedBaseUrl)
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

            val isFedPeer = obj.optBoolean("isFederatedPeer", false)
            val originSrvId = obj.optString("originServerId").trim().ifBlank { server.id }
            val originSrvName = obj.optString("originServerName").trim().ifBlank { server.name }
            val origItemId = obj.optString("originItemId").trim().ifBlank { remoteId }

            results.add(
                MediaItem(
                    id = "host_${server.id}_$remoteId",
                    title = obj.optString("title").ifBlank { "Untitled Media" },
                    subtitle = obj.optString("subtitle").ifBlank { originSrvName },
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
                    subtitleUrl = fullSubUrl,
                    originServerId = originSrvId,
                    originServerName = originSrvName,
                    originItemId = origItemId,
                    isFederatedPeer = isFedPeer
                )
            )
        }
        return results
    }

    private fun itemApiPrefix(
        remoteItemId: String,
        originServerId: String = "",
        originItemId: String = "",
        isFederatedPeer: Boolean = false
    ): String {
        if (isFederatedPeer && originServerId.isNotBlank()) {
            val targetId = originItemId.ifBlank { remoteItemId }
            return "/api/peer/${Uri.encode(originServerId)}/items/${Uri.encode(targetId)}"
        }
        return "/api/items/${Uri.encode(remoteItemId)}"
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
        mediaType: String = "",
        originServerId: String = "",
        originItemId: String = "",
        isFederatedPeer: Boolean = false
    ) = withContext(Dispatchers.IO) {
        runCatching {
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
            val apiPrefix = itemApiPrefix(remoteItemId, originServerId, originItemId, isFederatedPeer)
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl$apiPrefix/progress")
                    .withHostAuth(server)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().close()
            }
        }
    }

    suspend fun markFavorite(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        favorite: Boolean,
        originServerId: String = "",
        originItemId: String = "",
        isFederatedPeer: Boolean = false
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply { put("isFavorite", favorite) }
            val apiPrefix = itemApiPrefix(remoteItemId, originServerId, originItemId, isFederatedPeer)
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl$apiPrefix/favorite")
                    .withHostAuth(server)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().close()
            }
        }
    }

    suspend fun markWatchStatus(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        watchStatus: WatchStatus,
        originServerId: String = "",
        originItemId: String = "",
        isFederatedPeer: Boolean = false
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply { put("watchStatus", watchStatus.name) }
            val apiPrefix = itemApiPrefix(remoteItemId, originServerId, originItemId, isFederatedPeer)
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl$apiPrefix/watched")
                    .withHostAuth(server)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().close()
            }
        }
    }

    suspend fun fetchGameAutoSave(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        syncKey: String = ""
    ): GameAutoSavePayload? = withContext(Dispatchers.IO) {
        val bundle = fetchGameSavesBundle(context, server, remoteItemId, syncKey) ?: return@withContext null
        if (bundle.stateBase64.isEmpty() && bundle.sramBase64.isEmpty()) return@withContext null
        GameAutoSavePayload(
            stateBase64 = bundle.stateBase64,
            sramBase64 = bundle.sramBase64,
            updatedAt = maxOf(bundle.stateUpdatedAt, bundle.sramUpdatedAt, bundle.updatedAt)
        )
    }

    suspend fun fetchGameSavesBundle(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        syncKey: String = ""
    ): GameSavesBundlePayload? = withContext(Dispatchers.IO) {
        val lookupId = remoteItemId.ifBlank { syncKey }.trim()
        if (lookupId.isBlank()) return@withContext null
        runCatching {
            val encodedId = Uri.encode(lookupId)
            val syncQuery = if (syncKey.isNotBlank()) "?syncKey=${Uri.encode(syncKey)}" else ""
            executeWithFallback(context, server, customReadTimeoutMs = 15_000L) { baseUrl, client ->
                val savesReq = Request.Builder()
                    .url("$baseUrl/api/games/$encodedId/saves$syncQuery")
                    .withHostAuth(server)
                    .get()
                    .build()
                var fallbackToLegacy = false
                val primaryResult: GameSavesBundlePayload? = client.newCall(savesReq).execute().use { res ->
                    if (res.isSuccessful) {
                        val raw = res.body?.string().orEmpty()
                        if (raw.isNotBlank()) {
                            val json = JSONObject(raw)
                            if (json.optBoolean("exists", false)) {
                                val topUpdatedAt = json.optLong("updatedAt", 0L)
                                val stateB64 = json.optString("stateBase64", "").trim()
                                val stateUpdatedAt = json.optLong("stateUpdatedAt", if (stateB64.isNotEmpty()) topUpdatedAt else 0L)
                                val sramB64 = json.optString("sramBase64", "").trim()
                                val sramUpdatedAt = json.optLong("sramUpdatedAt", if (sramB64.isNotEmpty()) topUpdatedAt else 0L)
                                val slotsJson = json.optJSONObject("slots")
                                val parsedSlots = mutableMapOf<Int, GameSaveSlotPayload>()
                                if (slotsJson != null) {
                                    for (slot in 0..3) {
                                        val slotObj = slotsJson.optJSONObject(slot.toString()) ?: continue
                                        val sb64 = slotObj.optString("stateBase64", "").trim()
                                        if (sb64.isNotEmpty()) {
                                            parsedSlots[slot] = GameSaveSlotPayload(
                                                slot = slot,
                                                stateBase64 = sb64,
                                                updatedAt = slotObj.optLong("updatedAt", topUpdatedAt)
                                            )
                                        }
                                    }
                                }
                                if (stateB64.isNotEmpty() || sramB64.isNotEmpty() || parsedSlots.isNotEmpty()) {
                                    return@use GameSavesBundlePayload(
                                        stateBase64 = stateB64,
                                        stateUpdatedAt = stateUpdatedAt,
                                        sramBase64 = sramB64,
                                        sramUpdatedAt = sramUpdatedAt,
                                        slots = parsedSlots,
                                        syncKey = json.optString("syncKey", syncKey),
                                        updatedAt = topUpdatedAt
                                    )
                                }
                            }
                        }
                        null
                    } else {
                        if (res.code == 404) fallbackToLegacy = true
                        null
                    }
                }

                if (!fallbackToLegacy) {
                    primaryResult
                } else {
                    // Fallback for older host builds exposing only /autosave
                    val req = Request.Builder()
                        .url("$baseUrl/api/games/$encodedId/autosave$syncQuery")
                        .withHostAuth(server)
                        .get()
                        .build()
                    client.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@use null
                        val raw = res.body?.string().orEmpty()
                        if (raw.isBlank()) return@use null
                        val json = JSONObject(raw)
                        if (!json.optBoolean("exists", false)) return@use null
                        val stateB64 = json.optString("stateBase64", "").trim()
                        val sramB64 = json.optString("sramBase64", "").trim()
                        if (stateB64.isEmpty() && sramB64.isEmpty()) return@use null
                        val updatedAt = json.optLong("updatedAt", 0L)
                        GameSavesBundlePayload(
                            stateBase64 = stateB64,
                            stateUpdatedAt = if (stateB64.isNotEmpty()) updatedAt else 0L,
                            sramBase64 = sramB64,
                            sramUpdatedAt = if (sramB64.isNotEmpty()) updatedAt else 0L,
                            syncKey = json.optString("syncKey", syncKey),
                            updatedAt = updatedAt
                        )
                    }
                }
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
        sramBytes: ByteArray?,
        syncKey: String = "",
        updatedAt: Long = System.currentTimeMillis()
    ): Boolean = uploadGameSavesBundle(
        context = context,
        server = server,
        remoteItemId = remoteItemId,
        syncKey = syncKey,
        title = title,
        system = system,
        coreId = coreId,
        stateBytes = stateBytes,
        stateUpdatedAt = updatedAt,
        sramBytes = sramBytes,
        sramUpdatedAt = updatedAt,
        slots = emptyMap()
    )

    suspend fun uploadGameSavesBundle(
        context: Context,
        server: HostServerConfig,
        remoteItemId: String,
        syncKey: String,
        title: String,
        system: String,
        coreId: String,
        stateBytes: ByteArray? = null,
        stateUpdatedAt: Long = System.currentTimeMillis(),
        sramBytes: ByteArray? = null,
        sramUpdatedAt: Long = System.currentTimeMillis(),
        slots: Map<Int, Pair<ByteArray, Long>> = emptyMap()
    ): Boolean = withContext(Dispatchers.IO) {
        val lookupId = remoteItemId.ifBlank { syncKey }.trim()
        if (lookupId.isBlank()) return@withContext false
        val stateB64 = if (stateBytes != null && stateBytes.isNotEmpty()) {
            Base64.encodeToString(stateBytes, Base64.NO_WRAP)
        } else ""
        val sramB64 = if (sramBytes != null && sramBytes.isNotEmpty()) {
            Base64.encodeToString(sramBytes, Base64.NO_WRAP)
        } else ""
        val validSlots = slots.filterValues { it.first.isNotEmpty() }
        if (stateB64.isEmpty() && sramB64.isEmpty() && validSlots.isEmpty()) return@withContext false

        runCatching {
            val encodedId = Uri.encode(lookupId)
            val slotsJson = JSONObject()
            validSlots.forEach { (slot, pair) ->
                slotsJson.put(
                    slot.toString(),
                    JSONObject().apply {
                        put("stateBase64", Base64.encodeToString(pair.first, Base64.NO_WRAP))
                        put("updatedAt", pair.second)
                    }
                )
            }
            val payload = JSONObject().apply {
                put("title", title)
                put("system", system)
                put("coreId", coreId)
                put("syncKey", syncKey)
                put("updatedAt", maxOf(stateUpdatedAt, sramUpdatedAt, validSlots.values.maxOfOrNull { it.second } ?: 0L))
                if (stateB64.isNotEmpty()) {
                    put("stateBase64", stateB64)
                    put("stateUpdatedAt", stateUpdatedAt)
                }
                if (sramB64.isNotEmpty()) {
                    put("sramBase64", sramB64)
                    put("sramUpdatedAt", sramUpdatedAt)
                }
                if (validSlots.isNotEmpty()) {
                    put("slots", slotsJson)
                }
            }
            executeWithFallback(
                context = context,
                server = server,
                customReadTimeoutMs = 15_000L,
                customWriteTimeoutMs = 15_000L
            ) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/games/$encodedId/saves")
                    .withHostAuth(server)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                var fallbackToLegacy = false
                val primaryOk = client.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        true
                    } else {
                        if (res.code == 404) fallbackToLegacy = true
                        false
                    }
                }
                if (!fallbackToLegacy) {
                    primaryOk
                } else if (stateB64.isEmpty() && sramB64.isEmpty()) {
                    false
                } else {
                    val legacyPayload = JSONObject().apply {
                        put("title", title)
                        put("system", system)
                        put("coreId", coreId)
                        put("syncKey", syncKey)
                        put("stateBase64", stateB64)
                        put("sramBase64", sramB64)
                    }
                    val legacyReq = Request.Builder()
                        .url("$baseUrl/api/games/$encodedId/autosave")
                        .withHostAuth(server)
                        .post(legacyPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                    client.newCall(legacyReq).execute().use { res -> res.isSuccessful }
                }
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
            val encodedId = Uri.encode(remoteItemId)
            executeWithFallback(context, server, customReadTimeoutMs = 15_000L) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/items/$encodedId/subtitles?format=vtt")
                    .withHostAuth(server)
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    res.body?.string()?.takeIf { it.isNotBlank() }
                }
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
            val encodedId = Uri.encode(remoteItemId)
            executeWithFallback(
                context = context,
                server = server,
                customReadTimeoutMs = 120_000L,
                customWriteTimeoutMs = 20_000L
            ) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/items/$encodedId/subtitles/generate")
                    .withHostAuth(server)
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { res ->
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
            val encodedId = Uri.encode(remoteItemId)
            val payload = JSONObject().apply {
                put("content", content)
                put("format", format)
            }
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/items/$encodedId/subtitles/save")
                    .withHostAuth(server)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { res ->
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
            val encodedId = Uri.encode(remoteItemId)
            executeWithFallback(context, server) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/items/$encodedId/subtitles/delete")
                    .withHostAuth(server)
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { res ->
                    res.isSuccessful
                }
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun detectHostUsbCoaxTuners(
        context: Context,
        server: HostServerConfig
    ): Result<HostUsbCoaxDetectResult> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithFallback(context, server, customReadTimeoutMs = 20_000L) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl/api/dvr/usb-tuner/detect")
                    .withHostAuth(server)
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    val json = runCatching { JSONObject(raw) }.getOrNull()
                    if (!res.isSuccessful) {
                        val err = json?.optString("error").orEmpty()
                        error(err.ifBlank { "Host USB coax detection failed (HTTP ${res.code})" })
                    }
                    parseUsbCoaxDetectPayload(json, baseUrl)
                }
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    suspend fun scanHostUsbCoaxToM3u(
        context: Context,
        server: HostServerConfig,
        deviceId: String = "",
        standard: String = "ATSC",
        country: String = "US",
        freqMhz: String = "",
        channelName: String = "",
        fileName: String = "usb_coax_antenna.m3u",
        scanOutput: String = "",
        autoImport: Boolean = true
    ): Result<HostUsbCoaxScanResult> = withContext(Dispatchers.IO) {
        runCatching {
            val isConvert = scanOutput.isNotBlank()
            val endpoint = if (isConvert) "/api/dvr/usb-tuner/convert" else "/api/dvr/usb-tuner/scan"
            val payload = JSONObject().apply {
                if (deviceId.isNotBlank()) put("deviceId", deviceId)
                put("standard", standard.ifBlank { "ATSC" })
                put("country", country.ifBlank { "US" })
                if (freqMhz.isNotBlank()) put("freqMhz", freqMhz)
                if (channelName.isNotBlank()) put("channelName", channelName)
                put("fileName", fileName.ifBlank { "usb_coax_antenna.m3u" })
                if (isConvert) put("scanOutput", scanOutput)
                put("autoImport", autoImport)
            }
            executeWithFallback(
                context = context,
                server = server,
                customReadTimeoutMs = 95_000L,
                customWriteTimeoutMs = 20_000L
            ) { baseUrl, client ->
                val req = Request.Builder()
                    .url("$baseUrl$endpoint")
                    .withHostAuth(server)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    val json = runCatching { JSONObject(raw) }.getOrNull()
                    if (!res.isSuccessful && json == null) {
                        error("Host USB antenna scan failed (HTTP ${res.code})")
                    }
                    val plJson = json?.optJSONObject("playlist")
                    val playlist = parseUsbCoaxPlaylist(plJson, baseUrl)
                    var m3uText = json?.optString("m3uContent").orEmpty()
                        .ifBlank { json?.optString("m3uText").orEmpty() }
                    if (m3uText.isBlank() && playlist != null && playlist.playlistUrl.isNotBlank()) {
                        val dlReq = Request.Builder()
                            .url(playlist.playlistUrl)
                            .withHostAuth(server)
                            .get()
                            .build()
                        m3uText = runCatching {
                            client.newCall(dlReq).execute().use { dlRes ->
                                if (dlRes.isSuccessful) dlRes.body?.string().orEmpty() else ""
                            }
                        }.getOrDefault("")
                    }
                    HostUsbCoaxScanResult(
                        ok = json?.optBoolean("ok", res.isSuccessful) ?: res.isSuccessful,
                        message = json?.optString("error").orEmpty()
                            .ifBlank { json?.optString("message").orEmpty() }
                            .ifBlank { json?.optString("scanLog").orEmpty() },
                        m3uText = m3uText,
                        playlist = playlist,
                        detectResult = json?.optJSONObject("usbTuner")?.let { parseUsbCoaxDetectPayload(it, baseUrl) }
                    )
                }
            }
        }.recoverCatching { throw mapHostError(it) }
    }

    private fun parseUsbCoaxDetectPayload(json: JSONObject?, baseUrl: String): HostUsbCoaxDetectResult {
        if (json == null) return HostUsbCoaxDetectResult()
        val devArr = json.optJSONArray("tuners") ?: json.optJSONArray("devices") ?: JSONArray()
        val devices = buildList {
            for (i in 0 until devArr.length()) {
                val obj = devArr.optJSONObject(i) ?: continue
                val capsArr = obj.optJSONArray("supportedStandards")
                    ?: obj.optJSONArray("capabilities")
                    ?: JSONArray()
                val caps = buildList {
                    for (j in 0 until capsArr.length()) {
                        val v = capsArr.optString(j).trim()
                        if (v.isNotEmpty()) add(v)
                    }
                }
                val defStd = obj.optString("defaultStandard")
                    .ifBlank { caps.firstOrNull().orEmpty() }
                    .ifBlank { "ATSC" }
                add(
                    HostUsbCoaxTunerDevice(
                        id = obj.optString("id"),
                        name = obj.optString("name", obj.optString("id")),
                        platform = obj.optString("platform", json.optString("platform")),
                        kind = obj.optString("kind", "USB_COAX"),
                        driver = obj.optString("detail", obj.optString("driver")),
                        deviceNode = obj.optString("deviceNode", obj.optString("videoDevice")),
                        defaultStandard = defStd,
                        capabilities = caps
                    )
                )
            }
        }
        val plArr = json.optJSONArray("playlists") ?: JSONArray()
        val playlists = buildList {
            for (i in 0 until plArr.length()) {
                parseUsbCoaxPlaylist(plArr.optJSONObject(i), baseUrl)?.let { add(it) }
            }
        }
        val tools = json.optJSONObject("tools")
        val scanReady = tools?.let {
            it.optString("w_scan2").isNotBlank() ||
                it.optString("w_scan").isNotBlank() ||
                it.optString("dvbv5Scan").isNotBlank() ||
                it.optString("ffmpeg").isNotBlank() ||
                it.optBoolean("w_scan2") ||
                it.optBoolean("dvbv5_scan") ||
                it.optBoolean("ffmpeg")
        } ?: false
        return HostUsbCoaxDetectResult(
            devices = devices,
            playlists = playlists,
            platform = tools?.optString("platform").orEmpty().ifBlank { json.optString("platform") },
            ffmpegAvailable = tools?.optString("ffmpeg").orEmpty().isNotBlank() || (tools?.optBoolean("ffmpeg") ?: false),
            scanToolReady = scanReady,
            lastMessage = json.optString("lastError").ifBlank { json.optString("lastMessage") }
        )
    }

    private fun parseUsbCoaxPlaylist(obj: JSONObject?, baseUrl: String): HostUsbCoaxPlaylist? {
        if (obj == null) return null
        val id = obj.optString("id")
        if (id.isBlank()) return null
        val rawUrl = obj.optString("downloadUrl")
            .ifBlank { obj.optString("playlistUrl") }
            .ifBlank { "/api/dvr/usb-tuner/playlist.m3u?id=${Uri.encode(id)}" }
        val absUrl = resolveSubtitleEndpointUrl(baseUrl, rawUrl, id)
        return HostUsbCoaxPlaylist(
            id = id,
            fileName = obj.optString("fileName", "$id.m3u"),
            filePath = obj.optString("m3uPath").ifBlank { obj.optString("filePath") },
            playlistUrl = absUrl,
            channelCount = obj.optInt("channelCount", 0),
            standard = obj.optString("standard", "ATSC"),
            country = obj.optString("country", "US"),
            updatedAtMs = obj.optLong("createdAtMs", obj.optLong("updatedAtMs", 0L))
        )
    }
}
