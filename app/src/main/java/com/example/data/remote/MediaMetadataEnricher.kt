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
    val providerName: String = "",
    val resolvedMediaType: MediaType? = null
)

data class HostMetadataFetchOutcome(
    val metadata: EnrichedMetadata? = null,
    val anyHostReached: Boolean = false,
    val anyHostProviderConfigured: Boolean = false
)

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
        val title: String = "",
        val overview: String = "",
        val posterUrl: String = "",
        val rating: Double? = null,
        val genres: List<String> = emptyList(),
        val director: String = "",
        val cast: List<String> = emptyList(),
        val contentRating: String = "",
        val releaseYear: Int? = null,
        val mediaType: MediaType? = null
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
        if (query.cleanTitle.isBlank() && query.imdbId.isNullOrBlank()) {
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
        val idKey = query.imdbId.orEmpty()
        val cacheKey = "$kindKey:$idKey:${query.cleanTitle.lowercase(Locale.US)}:${query.year ?: ""}$epKey"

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
                    episode = query.episodeNumber,
                    imdbId = query.imdbId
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
        val candidate = if (!query.imdbId.isNullOrBlank()) {
            val directLd = fetchImdbTitleJsonLd(query.imdbId, dataSaverMode)
            ImdbSuggestionCandidate(
                id = query.imdbId,
                title = directLd.title.ifBlank { query.cleanTitle },
                qid = when (directLd.mediaType) {
                    MediaType.SERIES, MediaType.EPISODE -> "tvseries"
                    MediaType.GAME -> "videogame"
                    else -> "movie"
                },
                year = directLd.releaseYear ?: query.year,
                posterUrl = directLd.posterUrl,
                cast = directLd.cast
            )
        } else {
            searchImdbCandidateMultiPass(query, dataSaverMode) ?: return null
        }

        val jsonLd = fetchImdbTitleJsonLd(candidate.id, dataSaverMode)

        val seriesPoster = candidate.posterUrl.ifBlank { jsonLd.posterUrl }
        val seriesOverview = jsonLd.overview
        val resolvedTopTitle = candidate.title.ifBlank { jsonLd.title }
        var finalTitle = resolvedTopTitle
        var finalBackdrop = ""
        var finalOverview = seriesOverview
        var finalRating = jsonLd.rating

        val isEpisodeQuery = query.isSeries && query.seasonNumber != null && query.episodeNumber != null
        if (isEpisodeQuery) {
            finalTitle = ""
            val seasonNum = query.seasonNumber
            val epNum = query.episodeNumber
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
                    title = resolvedTopTitle.ifBlank { query.cleanTitle }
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

        val resolvedType = when {
            isEpisodeQuery -> MediaType.EPISODE
            else -> mapImdbQidToMediaType(candidate.qid) ?: jsonLd.mediaType
        }

        return EnrichedMetadata(
            title = finalTitle,
            posterUrl = seriesPoster,
            seriesPosterUrl = seriesPoster,
            seriesOverview = seriesOverview,
            backdropUrl = if (isEpisodeQuery) finalBackdrop else finalBackdrop.ifBlank { seriesPoster },
            overview = finalOverview,
            releaseYear = candidate.year ?: jsonLd.releaseYear,
            communityRating = finalRating,
            genres = jsonLd.genres,
            cast = candidate.cast.ifEmpty { jsonLd.cast }.take(10),
            director = jsonLd.director,
            imdbId = candidate.id,
            contentRating = jsonLd.contentRating,
            providerName = "IMDb",
            resolvedMediaType = resolvedType
        )
    }

    private fun mapImdbQidToMediaType(rawQid: String): MediaType? {
        val q = rawQid.trim().lowercase(Locale.US)
        return when {
            q.contains("videogame") || q == "game" -> MediaType.GAME
            q == "tvepisode" || q == "tv episode" -> MediaType.EPISODE
            q == "tvseries" || q == "tvminiseries" || q == "tv series" || q == "tv mini series" -> MediaType.SERIES
            q == "movie" || q == "tvmovie" || q == "feature" || q == "short" || q == "tv movie" -> MediaType.MOVIE
            else -> null
        }
    }

    private fun searchImdbCandidateMultiPass(
        query: ParsedMediaQuery,
        dataSaverMode: Boolean
    ): ImdbSuggestionCandidate? {
        val candidatesToTry = query.queryCandidates.ifEmpty {
            listOf(query.cleanTitle).filter { it.isNotBlank() }
        }
        val targetWidth = if (dataSaverMode) 320 else 480

        var bestOverall: ImdbSuggestionCandidate? = null
        var bestScore = Double.NEGATIVE_INFINITY

        // Pass 1: IMDb Suggestion API across progressively cleaned query variants
        for (searchText in candidatesToTry.take(5)) {
            val (cand, score) = queryImdbSuggestionsForText(
                searchText = searchText,
                parsedQuery = query,
                targetWidth = targetWidth
            )
            if (cand != null && score > bestScore) {
                bestOverall = cand
                bestScore = score
            }
            if (bestScore >= 88.0) {
                return bestOverall
            }
        }

        // Pass 2: IMDb full /find/?q=... __NEXT_DATA__ search fallback when suggestion results are missing or weak
        if (bestOverall == null || bestScore < 48.0) {
            for (searchText in candidatesToTry.take(2)) {
                val (findCand, findScore) = queryImdbFindHtml(
                    searchText = searchText,
                    parsedQuery = query,
                    targetWidth = targetWidth
                )
                if (findCand != null && findScore > bestScore) {
                    bestOverall = findCand
                    bestScore = findScore
                }
                if (bestScore >= 72.0) break
            }
        }

        // Pass 3: TVMaze fuzzy show search fallback if series-like and IMDb search missed
        if (bestOverall == null && (query.isSeries || !query.episodeTitleHint.isNullOrBlank())) {
            val mazeCand = queryTvmazeFallbackCandidate(candidatesToTry.firstOrNull().orEmpty(), query)
            if (mazeCand != null) {
                return mazeCand
            }
        }

        return if (bestScore >= 32.0) bestOverall else null
    }

    private fun queryImdbSuggestionsForText(
        searchText: String,
        parsedQuery: ParsedMediaQuery,
        targetWidth: Int
    ): Pair<ImdbSuggestionCandidate?, Double> {
        val folded = MediaTitleParser.foldAccents(searchText).trim()
        val firstChar = folded.firstOrNull { it.isLetterOrDigit() }?.lowercaseChar() ?: 'x'
        val encoded = URLEncoder.encode(folded.lowercase(Locale.US), "UTF-8").replace("+", "%20")
        val url = "https://v3.sg.media-imdb.com/suggestion/$firstChar/$encoded.json"
        val body = httpGetText(url) ?: return null to Double.NEGATIVE_INFINITY
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null to Double.NEGATIVE_INFINITY
        val items = root.optJSONArray("d") ?: return null to Double.NEGATIVE_INFINITY

        var best: ImdbSuggestionCandidate? = null
        var bestScore = Double.NEGATIVE_INFINITY

        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            if (!id.startsWith("tt")) continue
            val label = decodeHtmlEntities(obj.optString("l").trim())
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

            val score = MediaTitleParser.scoreImdbMatch(
                candidateLabel = label,
                candidateQid = qid,
                candidateYear = yr,
                hasPoster = resizedPoster.isNotBlank(),
                rankIndex = i,
                searchQuery = searchText,
                parsedQuery = parsedQuery
            )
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
        return best to bestScore
    }

    private fun queryImdbFindHtml(
        searchText: String,
        parsedQuery: ParsedMediaQuery,
        targetWidth: Int
    ): Pair<ImdbSuggestionCandidate?, Double> {
        val clean = searchText.trim()
        if (clean.isBlank()) return null to Double.NEGATIVE_INFINITY
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val html = httpGetText("https://www.imdb.com/find/?q=$encoded&s=tt") ?: return null to Double.NEGATIVE_INFINITY
        val nextMatch = Regex("""<script[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html) ?: return null to Double.NEGATIVE_INFINITY
        val root = runCatching { JSONObject(nextMatch.groupValues[1]) }.getOrNull() ?: return null to Double.NEGATIVE_INFINITY

        val results = root.optJSONObject("props")
            ?.optJSONObject("pageProps")
            ?.optJSONObject("titleResults")
            ?.optJSONArray("results")
            ?: return null to Double.NEGATIVE_INFINITY

        var best: ImdbSuggestionCandidate? = null
        var bestScore = Double.NEGATIVE_INFINITY

        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            if (!id.startsWith("tt")) continue
            val label = decodeHtmlEntities(obj.optString("titleNameText").trim())
            if (label.isBlank()) continue
            val qid = obj.optString("titleTypeText").trim().lowercase(Locale.US)
            val yr = Regex("""((?:19|20)\d{2})""").find(obj.optString("titleReleaseText"))
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
            val rawPoster = obj.optJSONObject("titlePosterImageModel")?.optString("url").orEmpty().trim()
            val resizedPoster = resizeImdbImage(rawPoster, targetWidth)
            val creditsArr = obj.optJSONArray("topCredits")
            val cast = buildList {
                if (creditsArr != null) {
                    for (c in 0 until creditsArr.length()) {
                        val name = creditsArr.optString(c).trim()
                        if (name.isNotBlank()) add(name)
                    }
                }
            }

            val score = MediaTitleParser.scoreImdbMatch(
                candidateLabel = label,
                candidateQid = qid,
                candidateYear = yr,
                hasPoster = resizedPoster.isNotBlank(),
                rankIndex = i,
                searchQuery = searchText,
                parsedQuery = parsedQuery
            )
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
        return best to bestScore
    }

    private fun queryTvmazeFallbackCandidate(
        searchText: String,
        parsedQuery: ParsedMediaQuery
    ): ImdbSuggestionCandidate? {
        if (searchText.isBlank()) return null
        val url = "https://api.tvmaze.com/search/shows?q=${URLEncoder.encode(searchText, "UTF-8")}"
        val body = runCatching { httpGetText(url) }.getOrNull() ?: return null
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return null
        for (i in 0 until minOf(arr.length(), 6)) {
            val show = arr.optJSONObject(i)?.optJSONObject("show") ?: continue
            val imdbId = show.optJSONObject("externals")?.optString("imdb").orEmpty().trim()
            if (!imdbId.startsWith("tt", ignoreCase = true)) continue
            val name = show.optString("name").trim()
            if (name.isBlank()) continue
            val yr = show.optString("premiered").take(4).toIntOrNull()
            val imgObj = show.optJSONObject("image")
            val rawImg = imgObj?.optString("original").orEmpty().ifBlank { imgObj?.optString("medium").orEmpty() }.trim()
            val httpsImg = if (rawImg.startsWith("http://", ignoreCase = true)) "https://${rawImg.substring(7)}" else rawImg
            val score = MediaTitleParser.scoreImdbMatch(
                candidateLabel = name,
                candidateQid = "tvseries",
                candidateYear = yr,
                hasPoster = httpsImg.isNotBlank(),
                rankIndex = i,
                searchQuery = searchText,
                parsedQuery = parsedQuery
            )
            if (score >= 40.0) {
                return ImdbSuggestionCandidate(
                    id = imdbId,
                    title = name,
                    qid = "tvseries",
                    year = yr,
                    posterUrl = httpsImg,
                    cast = emptyList()
                )
            }
        }
        return null
    }

    private fun fetchImdbTitleJsonLd(imdbId: String, dataSaverMode: Boolean): ImdbTitleJsonLd {
        titleJsonLdCache[imdbId]?.let { return it }
        val html = httpGetText("https://www.imdb.com/title/$imdbId/") ?: return ImdbTitleJsonLd()
        val ldMatch = Regex("""<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html) ?: return ImdbTitleJsonLd()
        val obj = runCatching { JSONObject(ldMatch.groupValues[1]) }.getOrNull() ?: return ImdbTitleJsonLd()

        val name = decodeHtmlEntities(obj.optString("name").trim())
        val overview = decodeHtmlEntities(obj.optString("description").trim())
        val image = resizeImdbImage(obj.optString("image").trim(), if (dataSaverMode) 320 else 480)
        val rating = obj.optJSONObject("aggregateRating")?.optDouble("ratingValue")?.takeIf { !it.isNaN() && it > 0.0 }
        val datePublished = obj.optString("datePublished").trim()
        val releaseYear = datePublished.take(4).toIntOrNull()?.takeIf { it in 1880..2035 }
        val atType = obj.optString("@type").trim().lowercase(Locale.US)
        val ldMediaType = when (atType) {
            "tvseries" -> MediaType.SERIES
            "tvepisode" -> MediaType.EPISODE
            "videogame" -> MediaType.GAME
            "movie" -> MediaType.MOVIE
            else -> null
        }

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
            title = name,
            overview = overview,
            posterUrl = image,
            rating = rating,
            genres = genres.take(4),
            director = director,
            cast = cast,
            contentRating = contentRating,
            releaseYear = releaseYear,
            mediaType = ldMediaType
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

        private val rawReleaseMarkerRegex = Regex(
            """(?i)(?:\.(?:mkv|mp4|avi|mov|m4v|webm|wmv|flv|ts|m2ts)$|\b(?:2160p|1080p|720p|480p|4k|uhd|web-dl|webdl|webrip|bluray|blu-ray|bdrip|brrip|hdtv|dvdrip|hdrip|remux|x264|x265|h264|h265|hevc|av1|xvid|yify|yts|rarbg|repack|proper|subsplease|galaxyrg|tigole|qxr|aac|ac3|eac3|atmos|10bit|hdcam|telesync)\b|\bS\d{1,2}[\s._-]*E\d{1,3}(?![A-Za-z0-9])|(?<![A-Za-z0-9])tt\d{6,9}(?![A-Za-z0-9])|\[[^\]]{2,}\]|\{[a-z]+-[^\}]+\})"""
        )

        fun isGenericOrRawTitle(title: String): Boolean {
            val trimmed = title.trim()
            if (MediaTitleParser.isJunkEmbeddedTitle(trimmed)) return true
            if (genericEpisodeTitleRegex.matches(trimmed)) return true
            if (rawReleaseMarkerRegex.containsMatchIn(trimmed)) return true
            if (trimmed.contains('_')) return true
            // Dot-separated messy filename such as "The.Dark.Knight.2008"
            if (trimmed.count { it == '.' } >= 2 && !trimmed.contains(' ')) return true
            // Unspaced CamelCase such as "TheDarkKnight" or "TheMatrix1999"
            if (!trimmed.contains(' ') && Regex("""[a-z][A-Z]""").containsMatchIn(trimmed)) return true
            if (!trimmed.contains(' ') && Regex("""[A-Za-z]{3,}(?:19|20)\d{2}$""").containsMatchIn(trimmed)) return true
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
            val nextMediaType = when {
                item.mediaType == MediaType.EPISODE -> MediaType.EPISODE
                item.mediaType == MediaType.GAME -> MediaType.GAME
                item.mediaType == MediaType.VIDEO && fetched.resolvedMediaType != null -> fetched.resolvedMediaType
                overwriteExisting && fetched.resolvedMediaType != null && item.mediaType != MediaType.AUDIO -> fetched.resolvedMediaType
                else -> item.mediaType
            }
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
                mediaType = nextMediaType,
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
