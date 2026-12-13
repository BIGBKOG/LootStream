package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.preferences.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

object ApiClient {
    private const val HTTP_CACHE_SIZE = 48L * 1024L * 1024L // 48 MB HTTP cache for artwork/images
    internal const val HEADER_DIRECT_HOST_PROBE = "X-LootStream-Direct"

    @Volatile
    private var okHttpClientInstance: OkHttpClient? = null

    @Volatile
    private var noCacheOkHttpClientInstance: OkHttpClient? = null

    @Volatile
    private var seededFromPrefs: Boolean = false

    @Volatile
    private var networkCallbackRegistered: Boolean = false

    private val _networkEpoch = MutableStateFlow(0L)
    val networkEpoch: StateFlow<Long> = _networkEpoch.asStateFlow()

    private val tokenByAuthority = ConcurrentHashMap<String, String>()
    private val registeredHosts = ConcurrentHashMap.newKeySet<String>()
    private val activeOverrideByAuthority = ConcurrentHashMap<String, HttpUrl>()

    private fun authorityKey(url: HttpUrl): String {
        return "${url.host.lowercase(Locale.US)}:${url.port}"
    }

    private fun schemeAuthorityKey(url: HttpUrl): String {
        return "${url.scheme.lowercase(Locale.US)}://${url.host.lowercase(Locale.US)}:${url.port}"
    }

    internal fun isLocalOrTailscaleHost(rawHost: String?): Boolean {
        val host = rawHost?.trim()?.trim('[', ']')?.lowercase(Locale.US).orEmpty()
        if (host.isEmpty()) return false
        if (host == "localhost" || host == "10.0.2.2" || host.endsWith(".local") || host.endsWith(".ts.net")) {
            return true
        }
        val parts = host.split('.')
        if (parts.size == 4) {
            val o1 = parts[0].toIntOrNull()
            val o2 = parts[1].toIntOrNull()
            val o3 = parts[2].toIntOrNull()
            val o4 = parts[3].toIntOrNull()
            if (o1 != null && o2 != null && o3 != null && o4 != null &&
                o1 in 0..255 && o2 in 0..255 && o3 in 0..255 && o4 in 0..255
            ) {
                if (o1 == 10 || o1 == 127) return true
                if (o1 == 192 && o2 == 168) return true
                if (o1 == 172 && o2 in 16..31) return true
                if (o1 == 169 && o2 == 254) return true
                if (o1 == 100 && o2 in 64..127) return true // Tailscale CGNAT
            }
        }
        if (host.contains(':')) {
            if (host == "::1" || host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")) {
                return true
            }
        }
        return registeredHosts.contains(host)
    }

    private fun ensureNetworkMonitor(appContext: Context) {
        if (networkCallbackRegistered) return
        synchronized(this) {
            if (networkCallbackRegistered) return
            runCatching {
                val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return@runCatching
                cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        clearActiveRouteOverrides()
                        _networkEpoch.value = System.currentTimeMillis()
                    }

                    override fun onLost(network: Network) {
                        clearActiveRouteOverrides()
                        _networkEpoch.value = System.currentTimeMillis()
                    }

                    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                        // Refresh route epoch when transport switches (e.g. Wi-Fi <-> Cellular/VPN)
                        _networkEpoch.value = System.currentTimeMillis()
                    }
                })
                networkCallbackRegistered = true
            }
        }
    }

    private fun ensureSeeded(context: Context) {
        val appContext = context.applicationContext
        ensureNetworkMonitor(appContext)
        if (seededFromPrefs) return
        synchronized(this) {
            if (seededFromPrefs) return
            runCatching {
                val prefs = AppPreferences(appContext)
                val token = prefs.pairingToken
                registerHostCredentials(
                    localUrl = prefs.localHostUrl,
                    remoteUrl = prefs.remoteTailscaleUrl,
                    token = token
                )
            }
            seededFromPrefs = true
        }
    }

    fun registerHostCredentials(localUrl: String?, remoteUrl: String?, token: String) {
        val cleanToken = token.trim()
        listOfNotNull(localUrl, remoteUrl).forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) {
                val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                    trimmed
                } else {
                    "http://$trimmed"
                }
                normalized.toHttpUrlOrNull()?.let { parsed ->
                    registeredHosts.add(parsed.host.lowercase(Locale.US))
                    if (cleanToken.isNotBlank()) {
                        tokenByAuthority[schemeAuthorityKey(parsed)] = cleanToken
                        tokenByAuthority[authorityKey(parsed)] = cleanToken
                    }
                }
            }
        }
    }

    fun clearActiveRouteOverrides() {
        activeOverrideByAuthority.clear()
    }

    fun markActiveHostRoute(localUrl: String?, remoteUrl: String?, activeBaseUrl: String) {
        val localParsed = localUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
            runCatching { LootStreamHostClient.normalizeServerUrl(it) }.getOrNull()?.toHttpUrlOrNull()
        } ?: return
        val activeParsed = activeBaseUrl.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { LootStreamHostClient.normalizeServerUrl(it) }.getOrNull()?.toHttpUrlOrNull()
        } ?: return

        registeredHosts.add(localParsed.host.lowercase(Locale.US))
        registeredHosts.add(activeParsed.host.lowercase(Locale.US))

        val localKey = authorityKey(localParsed)
        val activeKey = authorityKey(activeParsed)
        if (localKey == activeKey && localParsed.scheme.equals(activeParsed.scheme, ignoreCase = true)) {
            activeOverrideByAuthority.remove(localKey)
        } else {
            val remoteParsed = remoteUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
                runCatching { LootStreamHostClient.normalizeServerUrl(it) }.getOrNull()?.toHttpUrlOrNull()
            }
            if (remoteParsed != null) {
                registeredHosts.add(remoteParsed.host.lowercase(Locale.US))
            }
            if (remoteParsed == null || authorityKey(remoteParsed) == activeKey || localKey == activeKey) {
                activeOverrideByAuthority[localKey] = activeParsed
            }
        }
    }

    private fun findToken(url: HttpUrl): String? {
        return tokenByAuthority[schemeAuthorityKey(url)]
            ?: tokenByAuthority[authorityKey(url)]
    }

    fun getTokenForUrl(context: Context, rawUrl: String): String? {
        ensureSeeded(context)
        val parsed = rawUrl.toHttpUrlOrNull() ?: return null
        return findToken(parsed)
    }

    fun resolveActiveUrl(context: Context, rawUrl: String): String {
        ensureSeeded(context)
        val parsed = rawUrl.toHttpUrlOrNull() ?: return rawUrl
        if (!parsed.encodedPath.startsWith("/api/")) return rawUrl
        val override = activeOverrideByAuthority[authorityKey(parsed)] ?: return rawUrl
        return parsed.newBuilder()
            .scheme(override.scheme)
            .host(override.host)
            .port(override.port)
            .build()
            .toString()
    }

    fun getOkHttpClient(context: Context): OkHttpClient {
        val appContext = context.applicationContext
        ensureSeeded(appContext)
        return okHttpClientInstance ?: synchronized(this) {
            okHttpClientInstance ?: buildOkHttpClient(appContext, enableDiskCache = true).also {
                okHttpClientInstance = it
            }
        }
    }

    /**
     * Non-caching client for authenticated API calls, pairing exchanges, and metadata proxy lookups
     * so bearer tokens and responses are never persisted to the HTTP disk cache.
     */
    fun getNoCacheOkHttpClient(context: Context): OkHttpClient {
        val appContext = context.applicationContext
        ensureSeeded(appContext)
        return noCacheOkHttpClientInstance ?: synchronized(this) {
            noCacheOkHttpClientInstance ?: getOkHttpClient(appContext)
                .newBuilder()
                .cache(null)
                .build()
                .also { noCacheOkHttpClientInstance = it }
        }
    }

    private fun configureScopedLocalHostTls(builder: OkHttpClient.Builder) {
        runCatching {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            val defaultTm = tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull() ?: return
            val defaultHostnameVerifier = HttpsURLConnection.getDefaultHostnameVerifier()

            val scopedTrustManager = object : X509ExtendedTrustManager() {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    defaultTm.checkClientTrusted(chain, authType)
                }

                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {
                    defaultTm.checkClientTrusted(chain, authType)
                }

                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {
                    defaultTm.checkClientTrusted(chain, authType)
                }

                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    defaultTm.checkServerTrusted(chain, authType)
                }

                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {
                    try {
                        defaultTm.checkServerTrusted(chain, authType)
                    } catch (ex: CertificateException) {
                        val addr = socket?.inetAddress
                        if (!isTrustedLocalOrSelfSignedPeer(addr, addr?.hostName, chain)) {
                            throw ex
                        }
                    }
                }

                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {
                    try {
                        defaultTm.checkServerTrusted(chain, authType)
                    } catch (ex: CertificateException) {
                        val peerHost = engine?.peerHost
                        if (!isTrustedLocalOrSelfSignedPeer(null, peerHost, chain)) {
                            throw ex
                        }
                    }
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = defaultTm.acceptedIssuers

                private fun isTrustedLocalOrSelfSignedPeer(
                    addr: InetAddress?,
                    peerHost: String?,
                    chain: Array<out X509Certificate>?
                ): Boolean {
                    if (chain.isNullOrEmpty()) return false
                    if (addr != null && (addr.isSiteLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress)) {
                        return true
                    }
                    if (isLocalOrTailscaleHost(addr?.hostAddress) || isLocalOrTailscaleHost(peerHost)) {
                        return true
                    }
                    return false
                }
            }

            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, arrayOf(scopedTrustManager), SecureRandom())
            val verifier = HostnameVerifier { hostname, session ->
                if (defaultHostnameVerifier.verify(hostname, session)) {
                    true
                } else {
                    isLocalOrTailscaleHost(hostname)
                }
            }
            builder.sslSocketFactory(sslContext.socketFactory, scopedTrustManager)
            builder.hostnameVerifier(verifier)
        }
    }

    private fun buildOkHttpClient(appContext: Context, enableDiskCache: Boolean): OkHttpClient {
        val cache = if (enableDiskCache) {
            val cacheDir = File(appContext.cacheDir, "http_cache")
            runCatching { Cache(cacheDir, HTTP_CACHE_SIZE) }.getOrNull()
        } else null

        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }

        val builder = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .apply {
                if (cache != null) cache(cache)
            }
            .addInterceptor { chain ->
                ensureSeeded(appContext)
                val originalRequest = chain.request()
                val isDirectProbe = originalRequest.header(HEADER_DIRECT_HOST_PROBE) == "1"
                val originalUrl = originalRequest.url
                val effectiveUrl = if (!isDirectProbe && originalUrl.encodedPath.startsWith("/api/")) {
                    val override = activeOverrideByAuthority[authorityKey(originalUrl)]
                    if (override != null) {
                        originalUrl.newBuilder()
                            .scheme(override.scheme)
                            .host(override.host)
                            .port(override.port)
                            .build()
                    } else {
                        originalUrl
                    }
                } else {
                    originalUrl
                }

                val builder = originalRequest.newBuilder()
                    .url(effectiveUrl)
                    .removeHeader(HEADER_DIRECT_HOST_PROBE)
                    .header("User-Agent", "LootStream-Android/2.1.0")

                if (originalRequest.header("Authorization").isNullOrBlank() &&
                    effectiveUrl.encodedPath.startsWith("/api/")
                ) {
                    val token = findToken(effectiveUrl)
                    if (!token.isNullOrBlank()) {
                        builder.header("Authorization", "Bearer $token")
                    }
                }
                chain.proceed(builder.build())
            }
            .let { HttpLoggingConfigurator.configure(it) }

        configureScopedLocalHostTls(builder)
        return builder.build()
    }

    fun getHttpCacheSizeBytes(context: Context): Long {
        return runCatching {
            val cacheDir = File(context.cacheDir, "http_cache")
            if (cacheDir.exists()) {
                cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            } else 0L
        }.getOrDefault(0L)
    }

    fun clearHttpCache(context: Context): Long {
        var reclaimed = 0L
        runCatching {
            val cacheDir = File(context.cacheDir, "http_cache")
            if (cacheDir.exists()) {
                reclaimed = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                okHttpClientInstance?.cache?.evictAll()
                cacheDir.deleteRecursively()
            }
        }
        return reclaimed
    }
}
