package com.example

import com.example.data.model.MediaItem
import com.example.data.model.MediaSortOption
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.remote.EnrichedMetadata
import com.example.data.remote.MediaMetadataEnricher
import com.example.data.remote.MediaTitleParser
import com.example.ui.MediaFilterEngine
import com.example.ui.ShowGroupingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowHierarchyAndParserTest {

    @Test
    fun mediaTitleParser_extractsEpisodeSeasonAndGameFlags() {
        val ep = MediaItem(
            id = "ep_1",
            title = "The Walking Dead S02E05 1080p",
            mediaType = MediaType.VIDEO,
            streamUrl = "http://localhost/ep1.mkv"
        )
        val parsedEp = MediaTitleParser.parse(ep)
        assertTrue(parsedEp.isSeries)
        assertFalse(parsedEp.isGame)
        assertEquals("The Walking Dead", parsedEp.cleanTitle)
        assertEquals(2, parsedEp.seasonNumber)
        assertEquals(5, parsedEp.episodeNumber)

        val game = MediaItem(
            id = "gm_1",
            title = "Cyberpunk 2077 (2020) [Game]",
            mediaType = MediaType.GAME,
            streamUrl = "http://localhost/cp2077"
        )
        val parsedGame = MediaTitleParser.parse(game)
        assertTrue(parsedGame.isGame)
        assertFalse(parsedGame.isSeries)
        assertEquals("Cyberpunk 2077", parsedGame.cleanTitle)
        assertEquals(2020, parsedGame.year)
    }

    @Test
    fun showGroupingEngine_groupsShowIntoSeasonsAndSortedEpisodes() {
        val items = listOf(
            MediaItem(
                id = "twd_s2_e2",
                title = "Bloodletting",
                seriesName = "The Walking Dead",
                seasonNumber = 2,
                episodeNumber = 2,
                mediaType = MediaType.EPISODE,
                posterUrl = "https://m.media-amazon.com/images/twd.jpg",
                streamUrl = "http://localhost/twd_s2e2.mkv"
            ),
            MediaItem(
                id = "twd_s1_e2",
                title = "Guts",
                seriesName = "The Walking Dead",
                seasonNumber = 1,
                episodeNumber = 2,
                mediaType = MediaType.EPISODE,
                posterUrl = "https://m.media-amazon.com/images/twd.jpg",
                streamUrl = "http://localhost/twd_s1e2.mkv"
            ),
            MediaItem(
                id = "twd_s1_e1",
                title = "Days Gone Bye",
                seriesName = "The Walking Dead",
                seasonNumber = 1,
                episodeNumber = 1,
                mediaType = MediaType.EPISODE,
                posterUrl = "https://m.media-amazon.com/images/twd.jpg",
                communityRating = 9.2,
                streamUrl = "http://localhost/twd_s1e1.mkv"
            ),
            MediaItem(
                id = "twd_s3_e1",
                title = "Seed",
                seriesName = "The Walking Dead",
                seasonNumber = 3,
                episodeNumber = 1,
                mediaType = MediaType.EPISODE,
                posterUrl = "https://m.media-amazon.com/images/twd.jpg",
                streamUrl = "http://localhost/twd_s3e1.mkv"
            ),
            MediaItem(
                id = "mov_1",
                title = "Dune",
                mediaType = MediaType.MOVIE,
                streamUrl = "http://localhost/dune.mkv"
            )
        )

        val groups = ShowGroupingEngine.groupTvShows(items)
        assertEquals(1, groups.size)
        val twd = groups.first()
        assertEquals("The Walking Dead", twd.showName)
        assertEquals("https://m.media-amazon.com/images/twd.jpg", twd.posterUrl)
        assertEquals(4, twd.totalEpisodes)
        assertEquals(3, twd.seasons.size)
        assertEquals(listOf(1, 2, 3), twd.seasons.map { it.seasonNumber })
        assertEquals(listOf("Days Gone Bye", "Guts"), twd.seasons[0].episodes.map { it.title })
        assertEquals(listOf("Bloodletting"), twd.seasons[1].episodes.map { it.title })
        assertEquals(listOf("Seed"), twd.seasons[2].episodes.map { it.title })
    }

    @Test
    fun applyToItem_updatesGenericEpisodeTitleWithImdbEpisodeName() {
        val rawEpisode = MediaItem(
            id = "ep_raw",
            title = "Episode 1",
            seriesName = "The Walking Dead",
            seasonNumber = 1,
            episodeNumber = 1,
            mediaType = MediaType.EPISODE,
            overview = "Hosted from Media PC",
            streamUrl = "http://localhost/s01e01.mkv",
            metadataFetchedAt = 0L
        )
        val fetched = EnrichedMetadata(
            title = "Days Gone Bye",
            posterUrl = "https://m.media-amazon.com/images/twd_poster.jpg",
            seriesPosterUrl = "https://m.media-amazon.com/images/twd_poster.jpg",
            backdropUrl = "https://m.media-amazon.com/images/twd_s01e01_still.jpg",
            overview = "Deputy Sheriff Rick Grimes awakens from a coma to find the world overrun.",
            communityRating = 9.2,
            imdbId = "tt1520211",
            providerName = "IMDb"
        )
        val updated = MediaMetadataEnricher.applyToItem(rawEpisode, fetched)
        assertEquals("Days Gone Bye", updated.title)
        assertEquals("https://m.media-amazon.com/images/twd_poster.jpg", updated.posterUrl)
        assertEquals("https://m.media-amazon.com/images/twd_s01e01_still.jpg", updated.backdropUrl)
        assertEquals("tt1520211", updated.imdbId)
    }

    @Test
    fun filterEngine_supportsGameAndSeriesFilters() {
        val sample = listOf(
            MediaItem(id = "1", title = "Elden Ring", mediaType = MediaType.GAME, sourceType = MediaSourceType.PC_HOST, streamUrl = "http://x/1"),
            MediaItem(id = "2", title = "Days Gone Bye", seriesName = "The Walking Dead", mediaType = MediaType.EPISODE, sourceType = MediaSourceType.PC_HOST, streamUrl = "http://x/2"),
            MediaItem(id = "3", title = "Inception", mediaType = MediaType.MOVIE, sourceType = MediaSourceType.PC_HOST, streamUrl = "http://x/3")
        )
        val games = MediaFilterEngine.filterAndSort(sample, "", MediaSourceType.ALL, MediaType.GAME, null, MediaSortOption.TITLE_ASC)
        assertEquals(1, games.size)
        assertEquals("Elden Ring", games.first().title)

        val series = MediaFilterEngine.filterAndSort(sample, "", MediaSourceType.ALL, MediaType.SERIES, null, MediaSortOption.TITLE_ASC)
        assertEquals(1, series.size)
        assertEquals("Days Gone Bye", series.first().title)
    }
}
