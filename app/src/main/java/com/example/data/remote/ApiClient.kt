package com.example.data.remote

import android.content.Context
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

object ApiClient {
    private const val HTTP_CACHE_SIZE = 48L * 1024L * 1024L // 48 MB HTTP cache for artwork/images

    @Volatile
    private var okHttpClientInstance: OkHttpClient? = null

    @Volatile
    private var noCacheOkHttpClientInstance: OkHttpClient? = null

    fun getOkHttpClient(context: Context): OkHttpClient {
        return okHttpClientInstance ?: synchronized(this) {
            okHttpClientInstance ?: buildOkHttpClient(context.applicationContext, enableDiskCache = true).also {
                okHttpClientInstance = it
            }
        }
    }

    /**
     * Non-caching client for authenticated API calls, pairing exchanges, and metadata proxy lookups
     * so bearer tokens and responses are never persisted to the HTTP disk cache.
     */
    fun getNoCacheOkHttpClient(context: Context): OkHttpClient {
        return noCacheOkHttpClientInstance ?: synchronized(this) {
            noCacheOkHttpClientInstance ?: getOkHttpClient(context.applicationContext)
                .newBuilder()
                .cache(null)
                .build()
                .also { noCacheOkHttpClientInstance = it }
        }
    }

    private fun buildOkHttpClient(context: Context, enableDiskCache: Boolean): OkHttpClient {
        val cache = if (enableDiskCache) {
            val cacheDir = File(context.cacheDir, "http_cache")
            runCatching { Cache(cacheDir, HTTP_CACHE_SIZE) }.getOrNull()
        } else null

        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }

        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .apply {
                if (cache != null) cache(cache)
            }
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "LootStream-Android/1.0")
                    .build()
                chain.proceed(request)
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
