package com.example.ui

import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.model.WatchStatus
import com.example.data.remote.MediaTitleParser
import java.util.Locale

data class SeasonGroup(
    val seasonNumber: Int,
    val label: String,
    val episodes: List<MediaItem>
)

data class ShowGroup(
    val key: String,
    val showName: String,
    val posterUrl: String,
    val backdropUrl: String,
    val overview: String,
    val rating: Double?,
    val seasons: List<SeasonGroup>,
    val totalEpisodes: Int,
    val watchedEpisodes: Int,
    val firstPlayableItem: MediaItem
)

object ShowGroupingEngine {

    fun resolveShowName(item: MediaItem): String {
        val explicit = item.seriesName?.trim().orEmpty()
        if (explicit.isNotBlank()) return explicit
        return MediaTitleParser.parse(item).cleanTitle.ifBlank { item.title }
    }

    fun normalizeShowKey(showName: String): String =
        showName.trim().lowercase(Locale.US).replace(Regex("""\s+"""), " ")

    fun groupTvShows(items: List<MediaItem>): List<ShowGroup> {
        val tvItems = items.filter { it.mediaType == MediaType.SERIES || it.mediaType == MediaType.EPISODE }
        if (tvItems.isEmpty()) return emptyList()

        val byKey = linkedMapOf<String, MutableList<MediaItem>>()
        val displayNames = mutableMapOf<String, String>()

        for (item in tvItems) {
            val name = resolveShowName(item)
            val key = normalizeShowKey(name)
            byKey.getOrPut(key) { mutableListOf() }.add(item)
            if (key !in displayNames || !item.seriesName.isNullOrBlank()) {
                displayNames[key] = name
            }
        }

        return byKey.entries.map { (key, list) ->
            val showName = displayNames[key] ?: list.first().title
            val seasonMap = sortedMapOf<Int, MutableList<MediaItem>>()
            for (ep in list) {
                val parsed = if (ep.seasonNumber == null) MediaTitleParser.parse(ep) else null
                val sNum = (ep.seasonNumber ?: parsed?.seasonNumber ?: 1).coerceAtLeast(0)
                seasonMap.getOrPut(sNum) { mutableListOf() }.add(ep)
            }

            val seasons = seasonMap.entries.map { (sNum, eps) ->
                val sortedEps = eps.sortedWith(
                    compareBy<MediaItem> { ep ->
                        ep.episodeNumber ?: MediaTitleParser.parse(ep).episodeNumber ?: Int.MAX_VALUE
                    }.thenBy { it.title.lowercase(Locale.US) }
                )
                SeasonGroup(
                    seasonNumber = sNum,
                    label = if (sNum == 0) "Specials" else "Season $sNum",
                    episodes = sortedEps
                )
            }

            val bestPoster = list.firstOrNull { it.posterUrl.isNotBlank() }?.posterUrl.orEmpty()
            val bestBackdrop = list.firstOrNull { it.backdropUrl.isNotBlank() }?.backdropUrl.orEmpty()
            val bestOverview = list.firstOrNull {
                it.overview.isNotBlank() &&
                    !it.overview.startsWith("Hosted from", ignoreCase = true) &&
                    !it.overview.startsWith("Imported from", ignoreCase = true)
            }?.overview.orEmpty()
            val bestRating = list.mapNotNull { it.communityRating }.maxOrNull()
            val watchedCount = list.count { it.watchStatus == WatchStatus.WATCHED }
            val nextResume = list.firstOrNull { it.isResumeAvailable }
            val firstEp = nextResume
                ?: seasons.firstOrNull()?.episodes?.firstOrNull()
                ?: list.first()

            ShowGroup(
                key = key,
                showName = showName,
                posterUrl = bestPoster.ifBlank { bestBackdrop },
                backdropUrl = bestBackdrop.ifBlank { bestPoster },
                overview = bestOverview,
                rating = bestRating,
                seasons = seasons,
                totalEpisodes = list.size,
                watchedEpisodes = watchedCount,
                firstPlayableItem = firstEp
            )
        }.sortedBy { it.showName.lowercase(Locale.US) }
    }
}
