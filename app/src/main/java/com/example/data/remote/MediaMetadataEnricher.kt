package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class ParsedMediaQuery(
    val cleanTitle: String,
    val year: Int?,
    val isSeries: Boolean
)

data class EnrichedMetadata(
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val overview: String = "",
    val releaseYear: Int? = null,
    val communityRating: Double? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val director: String = "",
    val imdbId: String = "",
    val providerName: String = ""
)

data class HostMetadataFetchOutcome(
    val metadata: EnrichedMetadata? = null,
    val anyHostReached: Boolean = false,
    val anyHostProviderConfigured: Boolean = false
)

object MediaTitleParser {
    private val seasonEpisodeRegex = Regex("""(?i)[\s._-]*(?:S\d{1,2}\s*E\d{1,3}|\d{1,2}x\d{1,3})\b.*$""")
    private val yearRegex = Regex("""(?:^|[\s._(\[])((?:19|20)\d{2})(?:[\s._)\]]|$)""")
    private val releaseTagsRegex = Regex(
        """(?i)\b(2160p|1080p|720p|480p|4k|uhd|hdr10\+?|hdr|dv|dolby|bluray|blu-ray|bdrip|brrip|web-dl|webdl|webrip|hdtv|dvdrip|remux|proper|repack|extended|unrated|directors?\.?cut|x264|x265|h\.?264|h\.?265|hevc|av1|aac|ac3|eac3|dts|atmos|truehd|10bit|8bit|nf|amzn|dsnp|hmax)\b.*$"""
    )
    private val bracketGroupRegex = Regex("""\[[^\]]*]|\([^)]*\)""")
    private val multiSpaceRegex = Regex("""\s+""")

    fun parse(item: MediaItem): ParsedMediaQuery {
        val rawSourceTitle = if (item.mediaType == MediaType.EPISODE && !item.seriesName.isNullOrBlank()) {
            item.seriesName
        } else {
            item.title
        }

        val hasEpisodeMarker = seasonEpisodeRegex.containsMatchIn(item.title) ||
            seasonEpisodeRegex.containsMatchIn(rawSourceTitle)
        val isSeries = item.mediaType == MediaType.SERIES ||
            item.mediaType == MediaType.EPISODE ||
            (!item.seriesName.isNullOrBlank()) ||
            hasEpisodeMarker

        var working = rawSourceTitle
            .substringBeforeLast('.', missingDelimiterValue = rawSourceTitle)
            .let { candidate ->
                val ext = rawSourceTitle.substringAfterLast('.', "")
                if (ext.length in 2..4 && ext.all { it.isLetterOrDigit() } && !rawSourceTitle.contains(' ')) {
                    candidate
                } else {
                    rawSourceTitle
                }
            }

        working = seasonEpisodeRegex.replace(working, " ")
        working = working.replace('.', ' ').replace('_', ' ')

        val extractedYear = item.releaseYear ?: yearRegex.find(working)?.groupValues?.getOrNull(1)?.toIntOrNull()
        working = releaseTagsRegex.replace(working, " ")
        if (extractedYear != null) {
            working = working.replace(Regex("""[\[(\s]*$extractedYear[\])\s]*"""), " ")
        }
        working = bracketGroupRegex.replace(working, " ")
        working = working.trim().trim('-', ':', '|').trim()
        working = multiSpaceRegex.replace(working, " ")

        return ParsedMediaQuery(
            cleanTitle = working.ifBlank { item.seriesName ?: item.title },
            year = extractedYear,
            isSeries = isSeries
        )
    }
}

/**
 * Fetches OMDb / TMDb metadata exclusively via paired LootStream Host servers'
 * `/api/metadata/lookup` proxy so third-party API keys remain private on the user's host PC
 * and never exist in the Android APK or device backups.
 */
class MediaMetadataEnricher(
    private val context: Context,
    private val proxyApiProvider: (String) -> LootStreamMetadataProxyApi = { serverUrl ->
        MediaMetadataApiFactory.getHostMetadataApi(context, serverUrl)
    }
) {
    private val sessionCache = ConcurrentHashMap<String, EnrichedMetadata>()
    private val negativeCache = ConcurrentHashMap.newKeySet<String>()

    fun isEligibleForAutoEnrichment(item: MediaItem): Boolean {
        return item.mediaType == MediaType.MOVIE ||
            item.mediaType == MediaType.SERIES ||
            item.mediaType == MediaType.EPISODE ||
            item.mediaType == MediaType.VIDEO
    }

    fun needsEnrichment(item: MediaItem, forceRefresh: Boolean = false): Boolean {
        if (!isEligibleForAutoEnrichment(item)) return false
        if (forceRefresh) return true
        val missingPoster = item.posterUrl.isBlank() || item.posterUrl.contains("local_thumbs")
        val missingOverview = item.overview.isBlank() ||
            item.overview.startsWith("Imported from device", ignoreCase = true) ||
            item.overview.startsWith("Direct network stream:", ignoreCase = true) ||
            item.overview.startsWith("Streamed directly from", ignoreCase = true) ||
            item.overview.startsWith("Hosted from", ignoreCase = true)
        val missingCast = item.cast.isEmpty()
        return item.metadataFetchedAt == 0L && (missingPoster || missingOverview || missingCast)
    }

    suspend fun fetchMetadataForItem(
        item: MediaItem,
        hosts: List<HostServerConfig>,
        dataSaverMode: Boolean = false,
        bypassCache: Boolean = false
    ): HostMetadataFetchOutcome = withContext(Dispatchers.IO) {
        val activeHosts = prioritizeHosts(item, hosts.filter { it.isActive })
        if (activeHosts.isEmpty()) {
            return@withContext HostMetadataFetchOutcome(
                metadata = null,
                anyHostReached = false,
                anyHostProviderConfigured = false
            )
        }

        val query = MediaTitleParser.parse(item)
        if (query.cleanTitle.isBlank()) {
            return@withContext HostMetadataFetchOutcome(
                metadata = null,
                anyHostReached = true,
                anyHostProviderConfigured = true
            )
        }

        val cacheKey = "${if (query.isSeries) "tv" else "mv"}:${query.cleanTitle.lowercase()}:${query.year ?: ""}"
        if (!bypassCache) {
            sessionCache[cacheKey]?.let {
                return@withContext HostMetadataFetchOutcome(
                    metadata = it,
                    anyHostReached = true,
                    anyHostProviderConfigured = true
                )
            }
            if (negativeCache.contains(cacheKey)) {
                return@withContext HostMetadataFetchOutcome(
                    metadata = null,
                    anyHostReached = true,
                    anyHostProviderConfigured = true
                )
            }
        }

        var anyReached = false
        var anyConfigured = false

        for (server in activeHosts) {
            val lookup = runCatching {
                val api = proxyApiProvider(server.serverUrl)
                val authHeader = server.accessToken.trim().takeIf { it.isNotEmpty() }?.let { "Bearer $it" }
                api.lookupMetadata(
                    authorization = authHeader,
                    title = query.cleanTitle,
                    year = query.year,
                    type = if (query.isSeries) "tv" else "movie",
                    dataSaver = if (dataSaverMode) 1 else 0
                )
            }.onFailure { err ->
                Log.w(TAG, "Host metadata proxy lookup failed on ${server.name}: ${err.message}")
            }.getOrNull() ?: continue

            if (!lookup.isSuccessful) continue
            val body = lookup.body() ?: continue
            anyReached = true
            if (body.providerConfigured) {
                anyConfigured = true
            }

            val payload = body.metadata
            if (body.matched && payload != null) {
                val enriched = EnrichedMetadata(
                    posterUrl = payload.posterUrl.orEmpty().trim(),
                    backdropUrl = payload.backdropUrl.orEmpty().trim(),
                    overview = payload.overview.orEmpty().trim(),
                    releaseYear = payload.releaseYear,
                    communityRating = payload.communityRating,
                    genres = payload.genres.orEmpty().map { it.trim() }.filter { it.isNotEmpty() },
                    cast = payload.cast.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.take(10),
                    director = payload.director.orEmpty().trim(),
                    imdbId = payload.imdbId.orEmpty().trim(),
                    providerName = payload.providerName.orEmpty().trim().ifBlank { "Host Proxy" }
                )
                sessionCache[cacheKey] = enriched
                negativeCache.remove(cacheKey)
                return@withContext HostMetadataFetchOutcome(
                    metadata = enriched,
                    anyHostReached = true,
                    anyHostProviderConfigured = true
                )
            }
        }

        if (anyConfigured) {
            negativeCache.add(cacheKey)
        }
        HostMetadataFetchOutcome(
            metadata = null,
            anyHostReached = anyReached,
            anyHostProviderConfigured = anyConfigured
        )
    }

    private fun prioritizeHosts(item: MediaItem, activeHosts: List<HostServerConfig>): List<HostServerConfig> {
        if (item.serverId.isNullOrBlank()) return activeHosts
        val matching = activeHosts.filter { it.id == item.serverId }
        val others = activeHosts.filter { it.id != item.serverId }
        return matching + others
    }

    companion object {
        private const val TAG = "MediaMetadataEnricher"

        fun applyToItem(
            item: MediaItem,
            fetched: EnrichedMetadata,
            overwriteExisting: Boolean = false,
            fetchedAt: Long = System.currentTimeMillis()
        ): MediaItem {
            val hasGenericOverview = item.overview.isBlank() ||
                item.overview.startsWith("Imported from device", ignoreCase = true) ||
                item.overview.startsWith("Direct network stream:", ignoreCase = true) ||
                item.overview.startsWith("Streamed directly from", ignoreCase = true) ||
                item.overview.startsWith("Hosted from", ignoreCase = true)
            val hasGenericLocalPoster = item.posterUrl.isBlank() || item.posterUrl.contains("local_thumbs")

            val nextPoster = if (fetched.posterUrl.isNotBlank() && (hasGenericLocalPoster || overwriteExisting)) {
                fetched.posterUrl
            } else {
                item.posterUrl
            }
            val nextBackdrop = if (fetched.backdropUrl.isNotBlank() && (item.backdropUrl.isBlank() || overwriteExisting)) {
                fetched.backdropUrl
            } else {
                item.backdropUrl
            }
            val nextOverview = if (fetched.overview.isNotBlank() && (hasGenericOverview || overwriteExisting)) {
                fetched.overview
            } else {
                item.overview
            }
            val nextCast = if (fetched.cast.isNotEmpty() && (item.cast.isEmpty() || overwriteExisting)) {
                fetched.cast
            } else {
                item.cast
            }
            val nextDirector = if (fetched.director.isNotBlank() && (item.director.isBlank() || overwriteExisting)) {
                fetched.director
            } else {
                item.director
            }
            val nextGenres = if (fetched.genres.isNotEmpty() && (item.genres.isEmpty() || overwriteExisting)) {
                fetched.genres
            } else {
                item.genres
            }
            val nextYear = if (overwriteExisting) {
                fetched.releaseYear ?: item.releaseYear
            } else {
                item.releaseYear ?: fetched.releaseYear
            }
            val nextRating = if (overwriteExisting) {
                fetched.communityRating ?: item.communityRating
            } else {
                item.communityRating ?: fetched.communityRating
            }

            return item.copy(
                posterUrl = nextPoster,
                backdropUrl = nextBackdrop,
                overview = nextOverview,
                releaseYear = nextYear,
                communityRating = nextRating,
                genres = nextGenres,
                cast = nextCast,
                director = nextDirector,
                imdbId = fetched.imdbId.ifBlank { item.imdbId },
                metadataFetchedAt = fetchedAt
            )
        }
    }
}
