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

    @Test
    fun messyFilenameParser_handlesDomainsRepacksCamelCaseAndNumericTitles() {
        val siteRepackMovie = MediaItem(
            id = "m_site",
            title = "www.TorrentSite.to - [1080p] The.Dark.Knight.2008.REPACK.BluRay.x264-YIFY.mkv",
            mediaType = MediaType.VIDEO,
            streamUrl = "content://media/external/video/1"
        )
        val p1 = MediaTitleParser.parse(siteRepackMovie)
        assertFalse(p1.isGame)
        assertFalse(p1.isSeries)
        assertEquals("The Dark Knight", p1.cleanTitle)
        assertEquals(2008, p1.year)

        val camelCase = MediaItem(
            id = "m_camel",
            title = "TheMatrix1999_1080p_HEVC_x265-RARBG.mp4",
            mediaType = MediaType.VIDEO,
            streamUrl = "content://media/external/video/2"
        )
        val p2 = MediaTitleParser.parse(camelCase)
        assertEquals("The Matrix", p2.cleanTitle)
        assertEquals(1999, p2.year)

        val numericTitle = MediaItem(
            id = "m_num",
            title = "1917.2019.2160p.UHD.BluRay.x265-TERMINAL.mkv",
            mediaType = MediaType.VIDEO,
            streamUrl = "content://media/external/video/3"
        )
        val p3 = MediaTitleParser.parse(numericTitle)
        assertEquals("1917", p3.cleanTitle)
        assertEquals(2019, p3.year)
    }

    @Test
    fun messyFilenameParser_extractsImdbIdJunkTitleFallbackAndAnimeEpisodes() {
        val inlineIdAndJunk = MediaItem(
            id = "m_junk",
            title = "videoplayback",
            overview = "Imported from device: Inception.2010.{imdb-tt1375666}.1080p.WEB-DL.mkv",
            mediaType = MediaType.VIDEO,
            streamUrl = "content://media/external/video/4"
        )
        val pJunk = MediaTitleParser.parse(inlineIdAndJunk)
        assertTrue(MediaTitleParser.isJunkEmbeddedTitle("videoplayback"))
        assertEquals("tt1375666", pJunk.imdbId)
        assertEquals("Inception", pJunk.cleanTitle)
        assertEquals(2010, pJunk.year)

        val gluedSeries = MediaItem(
            id = "ep_glued",
            title = "BreakingBadS01E03_720p_WEB-DL_[ABCD1234].mkv",
            mediaType = MediaType.VIDEO,
            streamUrl = "content://media/external/video/5"
        )
        val pGlued = MediaTitleParser.parse(gluedSeries)
        assertTrue(pGlued.isSeries)
        assertEquals("Breaking Bad", pGlued.extractedSeriesName)
        assertEquals(1, pGlued.seasonNumber)
        assertEquals(3, pGlued.episodeNumber)

        val animeEp = MediaItem(
            id = "ep_anime",
            title = "[SubsPlease] Frieren - 04 (1080p) [DEADBEEF].mkv",
            mediaType = MediaType.VIDEO,
            streamUrl = "content://media/external/video/6"
        )
        val pAnime = MediaTitleParser.parse(animeEp)
        assertTrue(pAnime.isSeries)
        assertEquals("Frieren", pAnime.extractedSeriesName)
        assertEquals(4, pAnime.episodeNumber)
    }

    @Test
    fun imdbFuzzyScoringAndApplyToItem_matchTypoAndRenameMessyMovie() {
        val parsed = MediaTitleParser.parse(
            MediaItem(
                id = "m_typo",
                title = "Interstelar.2014.1080p.BluRay.x264-SPARKS.mkv",
                mediaType = MediaType.VIDEO,
                streamUrl = "content://media/external/video/7"
            )
        )
        assertTrue(parsed.queryCandidates.isNotEmpty())
        val rightScore = MediaTitleParser.scoreImdbMatch(
            candidateLabel = "Interstellar",
            candidateQid = "movie",
            candidateYear = 2014,
            hasPoster = true,
            rankIndex = 0,
            searchQuery = "Interstelar",
            parsedQuery = parsed
        )
        val wrongScore = MediaTitleParser.scoreImdbMatch(
            candidateLabel = "Unrelated Documentary",
            candidateQid = "tvSeries",
            candidateYear = 2001,
            hasPoster = true,
            rankIndex = 1,
            searchQuery = "Interstelar",
            parsedQuery = parsed
        )
        assertTrue(rightScore > wrongScore && rightScore > 40.0)

        val rawVideo = MediaItem(
            id = "m_raw",
            title = "VID_20231015_The.Matrix.1999.1080p.BluRay.x264-YIFY.mkv",
            mediaType = MediaType.VIDEO,
            streamUrl = "content://media/external/video/8"
        )
        val fetched = EnrichedMetadata(
            title = "The Matrix",
            posterUrl = "https://m.media-amazon.com/images/matrix.jpg",
            overview = "A computer hacker learns about the true nature of his reality.",
            releaseYear = 1999,
            imdbId = "tt0133093",
            providerName = "IMDb",
            resolvedMediaType = MediaType.MOVIE
        )
        val applied = MediaMetadataEnricher.applyToItem(rawVideo, fetched, overwriteExisting = false)
        assertEquals("The Matrix", applied.title)
        assertEquals(MediaType.MOVIE, applied.mediaType)
        assertEquals(1999, applied.releaseYear)
        assertEquals("tt0133093", applied.imdbId)

        assertTrue(MediaMetadataEnricher.isGenericOrRawTitle("TheDarkKnight"))
        assertTrue(MediaMetadataEnricher.isGenericOrRawTitle("Movie.2022.{imdb-tt1234567}.mkv"))
        assertFalse(MediaMetadataEnricher.isGenericOrRawTitle("The Dark Knight"))
    }
}

