package com.example.data.remote

import android.content.Context
import com.example.preferences.AppPreferences
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object ApiClient {
    private const val HTTP_CACHE_SIZE = 48L * 1024L * 1024L // 48 MB HTTP cache for artwork/images
    internal const val HEADER_DIRECT_HOST_PROBE = "X-LootStream-Direct"

    @Volatile
    private var okHttpClientInstance: OkHttpClient? = null

    @Volatile
    private var noCacheOkHttpClientInstance: OkHttpClient? = null

    @Volatile
    private var seededFromPrefs: Boolean = false

    private val tokenByAuthority = ConcurrentHashMap<String, String>()
    private val activeOverrideByAuthority = ConcurrentHashMap<String, HttpUrl>()

    private fun authorityKey(url: HttpUrl): String {
        return "${url.host.lowercase(Locale.US)}:${url.port}"
    }

    private fun schemeAuthorityKey(url: HttpUrl): String {
        return "${url.scheme.lowercase(Locale.US)}://${url.host.lowercase(Locale.US)}:${url.port}"
    }

    private fun ensureSeeded(context: Context) {
        if (seededFromPrefs) return
        synchronized(this) {
            if (seededFromPrefs) return
            runCatching {
                val prefs = AppPreferences(context.applicationContext)
                val token = prefs.pairingToken
                if (token.isNotBlank()) {
                    registerHostCredentials(
                        localUrl = prefs.localHostUrl,
                        remoteUrl = prefs.remoteTailscaleUrl,
                        token = token
                    )
                }
            }
            seededFromPrefs = true
        }
    }

    fun registerHostCredentials(localUrl: String?, remoteUrl: String?, token: String) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) return
        listOfNotNull(localUrl, remoteUrl).forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) {
                val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                    trimmed
                } else {
                    "http://$trimmed"
                }
                normalized.toHttpUrlOrNull()?.let { parsed ->
                    tokenByAuthority[schemeAuthorityKey(parsed)] = cleanToken
                    tokenByAuthority[authorityKey(parsed)] = cleanToken
                }
            }
        }
    }

    fun markActiveHostRoute(localUrl: String?, remoteUrl: String?, activeBaseUrl: String) {
        val localParsed = localUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
            runCatching { LootStreamHostClient.normalizeServerUrl(it) }.getOrNull()?.toHttpUrlOrNull()
        } ?: return
        val activeParsed = activeBaseUrl.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { LootStreamHostClient.normalizeServerUrl(it) }.getOrNull()?.toHttpUrlOrNull()
        } ?: return

        val localKey = authorityKey(localParsed)
        val activeKey = authorityKey(activeParsed)
        if (localKey == activeKey && localParsed.scheme.equals(activeParsed.scheme, ignoreCase = true)) {
            activeOverrideByAuthority.remove(localKey)
        } else {
            val remoteParsed = remoteUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
                runCatching { LootStreamHostClient.normalizeServerUrl(it) }.getOrNull()?.toHttpUrlOrNull()
            }
            if (remoteParsed == null || authorityKey(remoteParsed) == activeKey) {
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

    private fun buildOkHttpClient(appContext: Context, enableDiskCache: Boolean): OkHttpClient {
        val cache = if (enableDiskCache) {
            val cacheDir = File(appContext.cacheDir, "http_cache")
            runCatching { Cache(cacheDir, HTTP_CACHE_SIZE) }.getOrNull()
        } else null

        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }

        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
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
                    .header("User-Agent", "LootStream-Android/1.0")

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
            .build()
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
