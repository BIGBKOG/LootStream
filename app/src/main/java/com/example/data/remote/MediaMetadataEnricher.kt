package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.model.ContentRatingLimit
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class ParsedMediaQuery(
    val cleanTitle: String,
    val year: Int?,
    val isSeries: Boolean,
    val isGame: Boolean = false,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val extractedSeriesName: String? = null
)

data class EnrichedMetadata(
    val title: String = "",
    val posterUrl: String = "",
    val seriesPosterUrl: String = "",
    val seriesOverview: String = "",
    val backdropUrl: String = "",
    val overview: String = "",
    val releaseYear: Int? = null,
    val communityRating: Double? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val director: String = "",
    val imdbId: String = "",
    val contentRating: String = "",
    val providerName: String = ""
)

data class HostMetadataFetchOutcome(
    val metadata: EnrichedMetadata? = null,
    val anyHostReached: Boolean = false,
    val anyHostProviderConfigured: Boolean = false
)

object MediaTitleParser {
    private val sxeExtractRegex = Regex("""(?i)\bS(\d{1,2})[\s._-]*E(\d{1,3})\b|\b(\d{1,2})x(\d{1,3})\b""")
    private val folderSeasonEpRegex = Regex("""(?i)\bSeason[\s._-]*(\d{1,2})\b.*?\b(?:E|Ep|Episode)?[\s._-]*(\d{1,3})\b""")
    private val seasonEpisodeRegex = Regex("""(?i)[\s._-]*(?:S\d{1,2}[\s._-]*E\d{1,3}|\d{1,2}x\d{1,3}|Season[\s._-]*\d{1,2})\b.*$""")
    private val gameTagRegex = Regex("""(?i)[\[(]game[\])]|\b(?:repack|fitgirl|dodi|codex|rune|gog|steam)\b""")
    private val bracketYearRegex = Regex("""[\(\[]((?:19|20)\d{2})[\)\]]""")
    private val yearRegex = Regex("""(?:^|[\s._(\[])((?:19|20)\d{2})(?:[\s._)\]]|$)""")
    private val releaseTagsRegex = Regex(
        """(?i)\b(2160p|1080p|720p|480p|4k|uhd|hdr10\+?|hdr|dv|dolby|bluray|blu-ray|bdrip|brrip|web-dl|webdl|webrip|hdtv|dvdrip|remux|proper|repack|extended|unrated|directors?\.?cut|x264|x265|h\.?264|h\.?265|hevc|av1|aac|ac3|eac3|dts|atmos|truehd|10bit|8bit|nf|amzn|dsnp|hmax)\b.*$"""
    )
    private val bracketGroupRegex = Regex("""\[[^\]]*]|\([^)]*\)""")
    private val multiSpaceRegex = Regex("""\s+""")

    fun parse(item: MediaItem): ParsedMediaQuery {
        val combinedText = listOfNotNull(item.seriesName, item.title, item.subtitle).joinToString(" ")
        val sxeMatch = sxeExtractRegex.find(item.title) ?: sxeExtractRegex.find(item.subtitle)
        val folderMatch = if (sxeMatch == null) folderSeasonEpRegex.find(item.title) else null

        val extractedSeason = item.seasonNumber ?: when {
            sxeMatch != null -> (sxeMatch.groupValues[1].ifBlank { sxeMatch.groupValues[3] }).toIntOrNull()
            folderMatch != null -> folderMatch.groupValues[1].toIntOrNull()
            else -> null
        }
        val extractedEpisode = item.episodeNumber ?: when {
            sxeMatch != null -> (sxeMatch.groupValues[2].ifBlank { sxeMatch.groupValues[4] }).toIntOrNull()
            folderMatch != null -> folderMatch.groupValues[2].toIntOrNull()
            else -> null
        }

        val isGame = item.mediaType == MediaType.GAME || gameTagRegex.containsMatchIn(combinedText)
        val hasEpisodeMarker = sxeMatch != null || folderMatch != null || extractedSeason != null
        val isSeries = !isGame && (
            item.mediaType == MediaType.SERIES ||
                item.mediaType == MediaType.EPISODE ||
                !item.seriesName.isNullOrBlank() ||
                hasEpisodeMarker
            )

        val rawSourceTitle = if (isSeries && !item.seriesName.isNullOrBlank()) {
            item.seriesName
        } else {
            item.title
        }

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

        val bracketYearMatch = bracketYearRegex.find(working)
        val bareYearMatch = if (bracketYearMatch == null) {
            yearRegex.findAll(working)
                .mapNotNull { m ->
                    val yr = m.groupValues.getOrNull(1)?.toIntOrNull()
                    if (yr != null && yr in 1920..2035) yr else null
                }
                .lastOrNull()
        } else null
        val extractedYear = item.releaseYear
            ?: bracketYearMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1920..2035 }
            ?: bareYearMatch

        working = releaseTagsRegex.replace(working, " ")
        if (extractedYear != null) {
            working = working.replace(Regex("""[\[(\s]*$extractedYear[\])\s]*"""), " ")
        }
        working = bracketGroupRegex.replace(working, " ")
        working = working.trim().trim('-', ':', '|').trim()
        working = multiSpaceRegex.replace(working, " ")

        val clean = working.ifBlank { item.seriesName ?: item.title }
        return ParsedMediaQuery(
            cleanTitle = clean,
            year = extractedYear,
            isSeries = isSeries,
            isGame = isGame,
            seasonNumber = extractedSeason,
            episodeNumber = extractedEpisode,
            extractedSeriesName = if (isSeries) clean else null
        )
    }
}

/**
 * Fetches metadata first via paired LootStream Host servers (keeping optional OMDb/TMDb keys
 * private on the user's host PC), with automatic zero-key IMDb fallback for movies, TV shows,
 * games, and per-season episode names.
 */
class MediaMetadataEnricher(
    private val context: Context,
    private val proxyApiProvider: (String) -> LootStreamMetadataProxyApi = { serverUrl ->
        MediaMetadataApiFactory.getHostMetadataApi(context, serverUrl)
    },
    private val httpClientProvider: () -> OkHttpClient = {
        ApiClient.getNoCacheOkHttpClient(context)
    }
) {
    private data class ImdbSuggestionCandidate(
        val id: String,
        val title: String,
        val qid: String,
        val year: Int?,
        val posterUrl: String,
        val cast: List<String>
    )

    private data class ImdbSeasonEpisodeInfo(
        val episodeNumber: Int,
        val imdbId: String,
        val title: String,
        val overview: String,
        val imageUrl: String,
        val rating: Double?
    )

    private data class ImdbTitleJsonLd(
        val overview: String = "",
        val posterUrl: String = "",
        val rating: Double? = null,
        val genres: List<String> = emptyList(),
        val director: String = "",
        val cast: List<String> = emptyList(),
        val contentRating: String = ""
    )

    private val sessionCache = ConcurrentHashMap<String, EnrichedMetadata>()
    private val negativeCache = ConcurrentHashMap.newKeySet<String>()
    private val seasonEpisodesCache = ConcurrentHashMap<String, Map<Int, ImdbSeasonEpisodeInfo>>()
    private val seasonFetchLocks = ConcurrentHashMap<String, Any>()
    private val titleJsonLdCache = ConcurrentHashMap<String, ImdbTitleJsonLd>()

    fun isEligibleForAutoEnrichment(item: MediaItem): Boolean {
        return item.mediaType == MediaType.MOVIE ||
            item.mediaType == MediaType.SERIES ||
            item.mediaType == MediaType.EPISODE ||
            item.mediaType == MediaType.GAME ||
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
        val missingEpisodeTitle = item.mediaType == MediaType.EPISODE && isGenericOrRawTitle(item.title)
        val missingEpisodePicture = item.mediaType == MediaType.EPISODE &&
            (item.backdropUrl.isBlank() || (item.posterUrl.isNotBlank() && item.backdropUrl == item.posterUrl))
        return missingEpisodePicture ||
            (item.metadataFetchedAt == 0L && (missingPoster || missingOverview || missingCast || missingEpisodeTitle))
    }

    suspend fun fetchMetadataForItem(
        item: MediaItem,
        hosts: List<HostServerConfig>,
        dataSaverMode: Boolean = false,
        bypassCache: Boolean = false
    ): HostMetadataFetchOutcome = withContext(Dispatchers.IO) {
        val query = MediaTitleParser.parse(item)
        if (query.cleanTitle.isBlank()) {
            return@withContext HostMetadataFetchOutcome(
                metadata = null,
                anyHostReached = true,
                anyHostProviderConfigured = true
            )
        }

        val kindKey = when {
            query.isGame -> "gm"
            query.isSeries -> "tv"
            else -> "mv"
        }
        val epKey = if (query.isSeries && query.seasonNumber != null && query.episodeNumber != null) {
            ":s${query.seasonNumber}e${query.episodeNumber}"
        } else ""
        val cacheKey = "$kindKey:${query.cleanTitle.lowercase(Locale.US)}:${query.year ?: ""}$epKey"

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

        val activeHosts = prioritizeHosts(item, hosts.filter { it.isActive })
        var anyReached = false
        val lookupType = when {
            query.isGame -> "game"
            query.isSeries -> "tv"
            else -> "movie"
        }

        for (server in activeHosts) {
            val lookup = runCatching {
                val api = proxyApiProvider(server.serverUrl)
                val authHeader = server.accessToken.trim().takeIf { it.isNotEmpty() }?.let { "Bearer $it" }
                api.lookupMetadata(
                    authorization = authHeader,
                    title = query.cleanTitle,
                    year = query.year,
                    type = lookupType,
                    dataSaver = if (dataSaverMode) 1 else 0,
                    season = query.seasonNumber,
                    episode = query.episodeNumber
                )
            }.onFailure { err ->
                Log.w(TAG, "Host metadata proxy lookup failed on ${server.name}: ${err.message}")
            }.getOrNull() ?: continue

            if (!lookup.isSuccessful) continue
            val body = lookup.body() ?: continue
            anyReached = true

            val payload = body.metadata
            if (body.matched && payload != null) {
                val seriesPoster = payload.seriesPosterUrl.orEmpty().trim()
                val rawPoster = payload.posterUrl.orEmpty().trim()
                var rawBackdrop = payload.backdropUrl.orEmpty().trim()
                var enrichedTitle = payload.title.orEmpty().trim()
                var enrichedOverview = payload.overview.orEmpty().trim()
                var enrichedRating = payload.communityRating

                if (query.isSeries && query.seasonNumber != null && query.episodeNumber != null &&
                    (rawBackdrop.isBlank() || rawBackdrop == seriesPoster || rawBackdrop == rawPoster)
                ) {
                    val imdbEpFallback = runCatching {
                        fetchImdbZeroKeyMetadata(query = query, dataSaverMode = dataSaverMode)
                    }.getOrNull()
                    if (imdbEpFallback != null) {
                        if (imdbEpFallback.backdropUrl.isNotBlank()) rawBackdrop = imdbEpFallback.backdropUrl
                        if (enrichedTitle.isBlank() && imdbEpFallback.title.isNotBlank()) enrichedTitle = imdbEpFallback.title
                        if (enrichedOverview.isBlank() && imdbEpFallback.overview.isNotBlank()) enrichedOverview = imdbEpFallback.overview
                        if (enrichedRating == null && imdbEpFallback.communityRating != null) enrichedRating = imdbEpFallback.communityRating
                    }
                }

                val safeEpisodeBackdrop = if (query.isSeries && query.episodeNumber != null &&
                    (rawBackdrop == seriesPoster || rawBackdrop == rawPoster)
                ) "" else rawBackdrop

                val enriched = EnrichedMetadata(
                    title = enrichedTitle,
                    posterUrl = rawPoster.ifBlank { seriesPoster },
                    seriesPosterUrl = seriesPoster.ifBlank { rawPoster },
                    seriesOverview = payload.seriesOverview.orEmpty().trim(),
                    backdropUrl = safeEpisodeBackdrop,
                    overview = enrichedOverview,
                    releaseYear = payload.releaseYear,
                    communityRating = enrichedRating,
                    genres = payload.genres.orEmpty().map { it.trim() }.filter { it.isNotEmpty() },
                    cast = payload.cast.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.take(10),
                    director = payload.director.orEmpty().trim(),
                    imdbId = payload.imdbId.orEmpty().trim(),
                    contentRating = ContentRatingLimit.normalizeItemRating(payload.contentRating),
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

        // Direct zero-key IMDb fallback (works offline-from-PC-host and with zero API keys)
        val imdbEnriched = runCatching {
            fetchImdbZeroKeyMetadata(
                query = query,
                dataSaverMode = dataSaverMode
            )
        }.onFailure { err ->
            Log.w(TAG, "IMDb lookup failed for ${query.cleanTitle}: ${err.message}")
        }.getOrNull()

        if (imdbEnriched != null) {
            sessionCache[cacheKey] = imdbEnriched
            negativeCache.remove(cacheKey)
            return@withContext HostMetadataFetchOutcome(
                metadata = imdbEnriched,
                anyHostReached = anyReached || activeHosts.isEmpty(),
                anyHostProviderConfigured = true
            )
        }

        negativeCache.add(cacheKey)
        HostMetadataFetchOutcome(
            metadata = null,
            anyHostReached = anyReached || activeHosts.isEmpty(),
            anyHostProviderConfigured = true
        )
    }

    private fun fetchImdbZeroKeyMetadata(
        query: ParsedMediaQuery,
        dataSaverMode: Boolean
    ): EnrichedMetadata? {
        val candidate = searchImdbSuggestion(query, dataSaverMode) ?: return null
        val jsonLd = fetchImdbTitleJsonLd(candidate.id, dataSaverMode)

        val seriesPoster = candidate.posterUrl.ifBlank { jsonLd.posterUrl }
        val seriesOverview = jsonLd.overview
        var finalTitle = ""
        var finalBackdrop = ""
        var finalOverview = seriesOverview
        var finalRating = jsonLd.rating

        val isEpisodeQuery = query.isSeries && query.seasonNumber != null && query.episodeNumber != null
        if (isEpisodeQuery) {
            val seasonNum = query.seasonNumber!!
            val epNum = query.episodeNumber!!
            val seasonMap = fetchImdbSeasonEpisodes(
                imdbId = candidate.id,
                season = seasonNum,
                dataSaverMode = dataSaverMode
            )
            val epInfo = seasonMap[epNum]
            if (epInfo != null) {
                if (epInfo.title.isNotBlank()) finalTitle = epInfo.title
                if (epInfo.overview.isNotBlank()) finalOverview = epInfo.overview
                if (epInfo.imageUrl.isNotBlank()) finalBackdrop = epInfo.imageUrl
                if (epInfo.rating != null) finalRating = epInfo.rating
            }

            if (finalBackdrop.isBlank() || finalTitle.isBlank()) {
                val tvMazeMap = fetchTvmazeSeasonEpisodes(
                    seriesImdbId = candidate.id,
                    season = seasonNum,
                    title = query.cleanTitle
                )
                val mazeEp = tvMazeMap[epNum]
                if (mazeEp != null) {
                    if (finalBackdrop.isBlank() && mazeEp.imageUrl.isNotBlank()) finalBackdrop = mazeEp.imageUrl
                    if (finalTitle.isBlank() && mazeEp.title.isNotBlank()) finalTitle = mazeEp.title
                    if ((finalOverview.isBlank() || finalOverview == seriesOverview) && mazeEp.overview.isNotBlank()) {
                        finalOverview = mazeEp.overview
                    }
                    if (finalRating == null && mazeEp.rating != null) finalRating = mazeEp.rating
                }
            }

            if (finalBackdrop.isBlank() && epInfo != null && epInfo.imdbId.startsWith("tt", ignoreCase = true)) {
                val epPage = fetchImdbTitleJsonLd(epInfo.imdbId, dataSaverMode)
                if (epPage.posterUrl.isNotBlank() && epPage.posterUrl != seriesPoster) {
                    finalBackdrop = epPage.posterUrl
                }
                if (finalOverview.isBlank() && epPage.overview.isNotBlank()) finalOverview = epPage.overview
                if (finalRating == null && epPage.rating != null) finalRating = epPage.rating
            }
        }

        return EnrichedMetadata(
            title = finalTitle,
            posterUrl = seriesPoster,
            seriesPosterUrl = seriesPoster,
            seriesOverview = seriesOverview,
            backdropUrl = if (isEpisodeQuery) finalBackdrop else finalBackdrop.ifBlank { seriesPoster },
            overview = finalOverview,
            releaseYear = candidate.year,
            communityRating = finalRating,
            genres = jsonLd.genres,
            cast = candidate.cast.ifEmpty { jsonLd.cast }.take(10),
            director = jsonLd.director,
            imdbId = candidate.id,
            contentRating = jsonLd.contentRating,
            providerName = "IMDb"
        )
    }

    private fun searchImdbSuggestion(query: ParsedMediaQuery, dataSaverMode: Boolean): ImdbSuggestionCandidate? {
        val normalized = query.cleanTitle.trim().lowercase(Locale.US)
        if (normalized.isBlank()) return null
        val firstChar = normalized.firstOrNull { it.isLetterOrDigit() } ?: 'x'
        val encoded = URLEncoder.encode(normalized, "UTF-8").replace("+", "%20")
        val url = "https://v3.sg.media-imdb.com/suggestion/$firstChar/$encoded.json"
        val body = httpGetText(url) ?: return null
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val items = root.optJSONArray("d") ?: return null

        val targetWidth = if (dataSaverMode) 320 else 480
        val queryWords = normalized.split(Regex("""\s+""")).filter { it.length > 1 }.toSet()

        var best: ImdbSuggestionCandidate? = null
        var bestScore = Double.NEGATIVE_INFINITY

        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            if (!id.startsWith("tt")) continue
            val label = obj.optString("l").trim()
            if (label.isBlank()) continue
            val qid = obj.optString("qid").ifBlank { obj.optString("q") }.trim().lowercase(Locale.US)
            val yr = obj.optInt("y", 0).takeIf { it in 1880..2035 }
            val imageUrl = obj.optJSONObject("i")?.optString("imageUrl").orEmpty().trim()
            val resizedPoster = resizeImdbImage(imageUrl, targetWidth)
            val starsRaw = obj.optString("s")
            val cast = starsRaw.split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .take(8)

            var score = 0.0
            val labelLower = label.lowercase(Locale.US)
            if (labelLower == normalized) score += 60.0
            else if (labelLower.startsWith(normalized)) score += 35.0
            else if (queryWords.isNotEmpty()) {
                val labelWords = labelLower.split(Regex("""\s+""")).toSet()
                val overlap = queryWords.intersect(labelWords).size
                score += (overlap.toDouble() / queryWords.size) * 30.0
            }

            if (query.isGame) {
                score += when {
                    qid.contains("videogame") || qid.contains("game") -> 50.0
                    qid.contains("tv") -> -15.0
                    else -> -5.0
                }
            } else if (query.isSeries) {
                score += when {
                    qid == "tvseries" || qid == "tvminiseries" -> 45.0
                    qid.contains("tv") -> 25.0
                    qid.contains("game") -> -25.0
                    else -> 0.0
                }
            } else {
                score += when {
                    qid == "movie" || qid == "tvmovie" || qid == "feature" -> 35.0
                    qid.contains("tvseries") -> 10.0
                    qid.contains("game") -> -20.0
                    else -> 5.0
                }
            }

            if (query.year != null && yr != null) {
                score += when (kotlin.math.abs(query.year - yr)) {
                    0 -> 25.0
                    1 -> 12.0
                    else -> -10.0
                }
            }
            if (resizedPoster.isNotBlank()) score += 8.0
            score -= i * 0.5

            if (score > bestScore) {
                bestScore = score
                best = ImdbSuggestionCandidate(
                    id = id,
                    title = label,
                    qid = qid,
                    year = yr,
                    posterUrl = resizedPoster,
                    cast = cast
                )
            }
        }
        return best
    }

    private fun fetchImdbTitleJsonLd(imdbId: String, dataSaverMode: Boolean): ImdbTitleJsonLd {
        titleJsonLdCache[imdbId]?.let { return it }
        val html = httpGetText("https://www.imdb.com/title/$imdbId/") ?: return ImdbTitleJsonLd()
        val ldMatch = Regex("""<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html) ?: return ImdbTitleJsonLd()
        val obj = runCatching { JSONObject(ldMatch.groupValues[1]) }.getOrNull() ?: return ImdbTitleJsonLd()

        val overview = decodeHtmlEntities(obj.optString("description").trim())
        val image = resizeImdbImage(obj.optString("image").trim(), if (dataSaverMode) 320 else 480)
        val rating = obj.optJSONObject("aggregateRating")?.optDouble("ratingValue")?.takeIf { !it.isNaN() && it > 0.0 }

        val genres = mutableListOf<String>()
        when (val g = obj.opt("genre")) {
            is JSONArray -> {
                for (i in 0 until g.length()) {
                    val item = g.optString(i).trim()
                    if (item.isNotBlank()) genres.add(item)
                }
            }
            is String -> if (g.isNotBlank()) genres.add(g.trim())
        }

        val director = extractPersonNames(obj.opt("director"))
            .ifEmpty { extractPersonNames(obj.opt("creator")) }
            .take(2)
            .joinToString(", ")

        val cast = extractPersonNames(obj.opt("actor")).take(10)
        val contentRating = ContentRatingLimit.normalizeItemRating(obj.optString("contentRating"))

        return ImdbTitleJsonLd(
            overview = overview,
            posterUrl = image,
            rating = rating,
            genres = genres.take(4),
            director = director,
            cast = cast,
            contentRating = contentRating
        ).also { titleJsonLdCache[imdbId] = it }
    }

    private fun fetchImdbSeasonEpisodes(
        imdbId: String,
        season: Int,
        dataSaverMode: Boolean
    ): Map<Int, ImdbSeasonEpisodeInfo> {
        val seasonKey = "$imdbId:s$season"
        seasonEpisodesCache[seasonKey]?.let { return it }

        val lockObj = seasonFetchLocks.computeIfAbsent(seasonKey) { Any() }
        synchronized(lockObj) {
            seasonEpisodesCache[seasonKey]?.let { return it }

            val html = httpGetText("https://www.imdb.com/title/$imdbId/episodes/?season=$season") ?: return emptyMap()
            val nextMatch = Regex("""<script[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
                .find(html) ?: return emptyMap()
            val root = runCatching { JSONObject(nextMatch.groupValues[1]) }.getOrNull() ?: return emptyMap()

            val items = root.optJSONObject("props")
                ?.optJSONObject("pageProps")
                ?.optJSONObject("contentData")
                ?.optJSONObject("section")
                ?.optJSONObject("episodes")
                ?.optJSONArray("items")
                ?: findImdbEpisodesArray(root)
                ?: return emptyMap()

            val map = mutableMapOf<Int, ImdbSeasonEpisodeInfo>()
            val targetWidth = if (dataSaverMode) 360 else 520
        for (i in 0 until items.length()) {
            val ep = items.optJSONObject(i) ?: continue
            val epNum = ep.optInt("episode", -1).takeIf { it > 0 }
                ?: ep.optString("episode").trim().toIntOrNull()?.takeIf { it > 0 }
                ?: continue
            val epImdbId = ep.optString("id").trim()
            val epTitle = decodeHtmlEntities(ep.optString("titleText").trim())
            val epPlot = decodeHtmlEntities(ep.optString("plot").trim())
            val rawImg = ep.optJSONObject("image")?.optString("url").orEmpty().trim()
                .ifBlank { ep.optJSONObject("primaryImage")?.optString("url").orEmpty().trim() }
            val epImage = resizeImdbImage(rawImg, targetWidth)
            val epRating = ep.optJSONObject("aggregateRating")?.optDouble("voteAverage")
                ?.takeIf { !it.isNaN() && it > 0.0 }
                ?: ep.optDouble("aggregateRating").takeIf { !it.isNaN() && it > 0.0 }
            map[epNum] = ImdbSeasonEpisodeInfo(
                episodeNumber = epNum,
                imdbId = epImdbId,
                title = epTitle,
                overview = epPlot,
                imageUrl = epImage,
                rating = epRating
            )
        }
            if (map.isNotEmpty()) {
                seasonEpisodesCache[seasonKey] = map
            }
            return map
        }
    }

    private fun findImdbEpisodesArray(node: Any?): JSONArray? {
        when (node) {
            is JSONObject -> {
                val directEp = node.optJSONObject("episodes")?.optJSONArray("items")
                if (directEp != null && directEp.length() > 0) return directEp
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val found = findImdbEpisodesArray(node.opt(key))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                val first = node.optJSONObject(0)
                if (first != null && first.has("episode") && (first.has("titleText") || first.has("image") || first.has("plot"))) {
                    return node
                }
                for (i in 0 until node.length()) {
                    val found = findImdbEpisodesArray(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun fetchTvmazeSeasonEpisodes(
        seriesImdbId: String,
        season: Int,
        title: String
    ): Map<Int, ImdbSeasonEpisodeInfo> {
        val seasonKey = "tvmaze:${seriesImdbId.lowercase(Locale.US)}:s$season"
        seasonEpisodesCache[seasonKey]?.let { return it }

        val lockObj = seasonFetchLocks.computeIfAbsent(seasonKey) { Any() }
        synchronized(lockObj) {
            seasonEpisodesCache[seasonKey]?.let { return it }

        val urls = buildList {
            if (seriesImdbId.startsWith("tt", ignoreCase = true)) {
                add("https://api.tvmaze.com/lookup/shows?imdb=${URLEncoder.encode(seriesImdbId, "UTF-8")}&embed=episodes")
            }
            if (title.isNotBlank()) {
                add("https://api.tvmaze.com/singlesearch/shows?q=${URLEncoder.encode(title, "UTF-8")}&embed=episodes")
            }
        }
        for (url in urls) {
            val body = runCatching { httpGetText(url) }.getOrNull() ?: continue
            val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
            val eps = root.optJSONObject("_embedded")?.optJSONArray("episodes") ?: continue
            val map = mutableMapOf<Int, ImdbSeasonEpisodeInfo>()
            for (i in 0 until eps.length()) {
                val ep = eps.optJSONObject(i) ?: continue
                if (ep.optInt("season", -1) != season) continue
                val epNum = ep.optInt("number", -1).takeIf { it > 0 } ?: continue
                val imgObj = ep.optJSONObject("image")
                val rawImg = imgObj?.optString("original").orEmpty().ifBlank { imgObj?.optString("medium").orEmpty() }.trim()
                val httpsImg = if (rawImg.startsWith("http://", ignoreCase = true)) "https://${rawImg.substring(7)}" else rawImg
                val cleanPlot = ep.optString("summary").replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
                val rating = ep.optJSONObject("rating")?.optDouble("average")?.takeIf { !it.isNaN() && it > 0.0 }
                map[epNum] = ImdbSeasonEpisodeInfo(
                    episodeNumber = epNum,
                    imdbId = "",
                    title = ep.optString("name").trim(),
                    overview = cleanPlot,
                    imageUrl = httpsImg,
                    rating = rating
                )
            }
                if (map.isNotEmpty()) {
                    seasonEpisodesCache[seasonKey] = map
                    return map
                }
            }
            return emptyMap()
        }
    }

    private fun extractPersonNames(raw: Any?): List<String> {
        val out = mutableListOf<String>()
        when (raw) {
            is JSONObject -> {
                val n = raw.optString("name").trim()
                if (n.isNotBlank()) out.add(decodeHtmlEntities(n))
            }
            is JSONArray -> {
                for (i in 0 until raw.length()) {
                    val item = raw.optJSONObject(i) ?: continue
                    val type = item.optString("@type")
                    if (type.isBlank() || type.equals("Person", ignoreCase = true)) {
                        val n = item.optString("name").trim()
                        if (n.isNotBlank()) out.add(decodeHtmlEntities(n))
                    }
                }
            }
        }
        return out
    }

    private fun resizeImdbImage(url: String, width: Int): String {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return ""
        val https = if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://${trimmed.substring(7)}"
        } else trimmed
        return https.replace(Regex("""\._V1_[^/]*?(\.\w+)$"""), "._V1_UX${width}_$1")
    }

    private fun decodeHtmlEntities(text: String): String {
        if (!text.contains('&')) return text
        return text
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    private fun httpGetText(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            )
            .header("Accept", "application/json,text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        return httpClientProvider().newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string()
        }
    }

    private fun prioritizeHosts(item: MediaItem, activeHosts: List<HostServerConfig>): List<HostServerConfig> {
        if (item.serverId.isNullOrBlank()) return activeHosts
        val matching = activeHosts.filter { it.id == item.serverId }
        val others = activeHosts.filter { it.id != item.serverId }
        return matching + others
    }

    companion object {
        private const val TAG = "MediaMetadataEnricher"

        private val genericEpisodeTitleRegex = Regex("""(?i)^(?:episode\s*\d+|ep\.?\s*\d+|s\d{1,2}e\d{1,3}|\d{1,2}x\d{1,3}|\d{1,3})$""")

        fun isGenericOrRawTitle(title: String): Boolean {
            val trimmed = title.trim()
            if (trimmed.isBlank()) return true
            if (genericEpisodeTitleRegex.matches(trimmed)) return true
            if (Regex("""\.(mkv|mp4|avi|mov|m4v|webm|ts)$""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) return true
            if (trimmed.contains('_') && !trimmed.contains(' ')) return true
            if (Regex("""(?i)S\d{1,2}E\d{1,3}""").containsMatchIn(trimmed) &&
                Regex("""(?i)\b(1080p|720p|2160p|web-dl|webrip|bluray|x264|x265|hevc)\b""").containsMatchIn(trimmed)
            ) {
                return true
            }
            return false
        }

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
            val shouldReplaceTitle = fetched.title.isNotBlank() && (
                overwriteExisting ||
                    isGenericOrRawTitle(item.title) ||
                    (item.mediaType == MediaType.EPISODE && item.metadataFetchedAt == 0L)
                )

            val preferredPoster = fetched.seriesPosterUrl.ifBlank { fetched.posterUrl }
            val nextTitle = if (shouldReplaceTitle) fetched.title else item.title
            val nextPoster = if (preferredPoster.isNotBlank() && (hasGenericLocalPoster || overwriteExisting)) {
                preferredPoster
            } else {
                item.posterUrl
            }
            val hasPollutedEpisodeBackdrop = item.mediaType == MediaType.EPISODE &&
                item.posterUrl.isNotBlank() &&
                item.backdropUrl == item.posterUrl
            val nextBackdrop = if (fetched.backdropUrl.isNotBlank() &&
                (item.backdropUrl.isBlank() || hasPollutedEpisodeBackdrop || overwriteExisting)
            ) {
                fetched.backdropUrl
            } else if (hasPollutedEpisodeBackdrop || (item.mediaType == MediaType.EPISODE && fetched.backdropUrl.isBlank() && overwriteExisting)) {
                ""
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

            val nextContentRating = if (fetched.contentRating.isNotBlank() && (item.contentRating.isBlank() || overwriteExisting)) {
                ContentRatingLimit.normalizeItemRating(fetched.contentRating)
            } else {
                ContentRatingLimit.normalizeItemRating(item.contentRating)
            }

            return item.copy(
                title = nextTitle,
                posterUrl = nextPoster,
                backdropUrl = nextBackdrop,
                overview = nextOverview,
                releaseYear = nextYear,
                communityRating = nextRating,
                genres = nextGenres,
                cast = nextCast,
                director = nextDirector,
                imdbId = fetched.imdbId.ifBlank { item.imdbId },
                contentRating = nextContentRating,
                metadataFetchedAt = fetchedAt
            )
        }
    }
}
