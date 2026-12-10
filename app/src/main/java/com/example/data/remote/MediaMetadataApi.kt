package com.example.data.remote

import android.content.Context
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.util.concurrent.ConcurrentHashMap

@JsonClass(generateAdapter = true)
data class HostMetadataPayload(
    val title: String? = null,
    val posterUrl: String? = null,
    val seriesPosterUrl: String? = null,
    val seriesOverview: String? = null,
    val backdropUrl: String? = null,
    val overview: String? = null,
    val releaseYear: Int? = null,
    val communityRating: Double? = null,
    val genres: List<String>? = null,
    val cast: List<String>? = null,
    val director: String? = null,
    val imdbId: String? = null,
    val contentRating: String? = null,
    val providerName: String? = null
)

@JsonClass(generateAdapter = true)
data class HostMetadataLookupResponse(
    val providerConfigured: Boolean = false,
    val matched: Boolean = false,
    val metadata: HostMetadataPayload? = null,
    val error: String? = null
)

interface LootStreamMetadataProxyApi {
    @GET("api/metadata/lookup")
    suspend fun lookupMetadata(
        @Header("Authorization") authorization: String?,
        @Query("title") title: String,
        @Query("year") year: Int? = null,
        @Query("type") type: String = "movie",
        @Query("dataSaver") dataSaver: Int = 0,
        @Query("season") season: Int? = null,
        @Query("episode") episode: Int? = null,
        @Query("imdbId") imdbId: String? = null
    ): Response<HostMetadataLookupResponse>
}

object MediaMetadataApiFactory {
    private val moshi: Moshi by lazy { Moshi.Builder().build() }
    private val serviceCache = ConcurrentHashMap<String, LootStreamMetadataProxyApi>()

    fun getHostMetadataApi(context: Context, rawServerUrl: String): LootStreamMetadataProxyApi {
        val baseUrl = ensureTrailingSlash(LootStreamHostClient.normalizeServerUrl(rawServerUrl))
        return serviceCache.getOrPut(baseUrl) {
            createRetrofit(baseUrl, ApiClient.getNoCacheOkHttpClient(context))
                .create(LootStreamMetadataProxyApi::class.java)
        }
    }

    private fun ensureTrailingSlash(url: String): String {
        return if (url.endsWith('/')) url else "$url/"
    }

    private fun createRetrofit(baseUrl: String, client: OkHttpClient): Retrofit {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }
}
