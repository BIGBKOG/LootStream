package com.example.data.stats

import com.example.data.model.ContentRatingLimit
import com.example.data.model.HostProfile
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.model.WatchSession
import com.example.data.model.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchStatisticsAggregatorTest {

    private val profileAlice = HostProfile(
        serverId = "srv1",
        id = "alice",
        name = "Alice",
        maxRating = ContentRatingLimit.NC_17,
        avatarColorHex = "#00E5FF",
        isDefault = true,
        isActiveOnHost = true
    )

    private val profileKids = HostProfile(
        serverId = "srv1",
        id = "kids",
        name = "Kids",
        maxRating = ContentRatingLimit.PG,
        avatarColorHex = "#00FF87",
        isDefault = false,
        isActiveOnHost = false
    )

    @Test
    fun aggregate_computesPerProfileTotalsAndComparison() {
        val now = 1_733_260_800_000L // fixed timestamp
        val sessions = listOf(
            WatchSession(
                id = "s1",
                mediaId = "m1",
                serverId = "srv1",
                profileKey = "srv1_alice",
                profileId = "alice",
                profileName = "Alice",
                mediaTitle = "Blade Runner",
                mediaType = MediaType.MOVIE.name,
                genres = listOf("Sci-Fi", "Thriller"),
                watchedMs = 3_600_000L, // 60m
                startedAtMs = now - 3_600_000L,
                recordedAtMs = now,
                hourOfDay = 21,
                dayOfWeek = 5
            ),
            WatchSession(
                id = "s2",
                mediaId = "m2",
                serverId = "srv1",
                profileKey = "srv1_alice",
                profileId = "alice",
                profileName = "Alice",
                mediaTitle = "Heat",
                mediaType = MediaType.MOVIE.name,
                genres = listOf("Thriller", "Crime"),
                watchedMs = 1_800_000L, // 30m
                startedAtMs = now - 1_800_000L,
                recordedAtMs = now,
                hourOfDay = 21,
                dayOfWeek = 5
            ),
            WatchSession(
                id = "s3",
                mediaId = "m3",
                serverId = "srv1",
                profileKey = "srv1_kids",
                profileId = "kids",
                profileName = "Kids",
                mediaTitle = "Toy Story",
                mediaType = MediaType.MOVIE.name,
                genres = listOf("Animation", "Family"),
                watchedMs = 2_400_000L, // 40m
                startedAtMs = now - 2_400_000L,
                recordedAtMs = now,
                hourOfDay = 16,
                dayOfWeek = 6
            )
        )

        val snapshotAll = WatchStatisticsAggregator.aggregate(
            profiles = listOf(profileAlice, profileKids),
            sessions = sessions,
            libraryItems = emptyList(),
            selectedProfileKey = WatchStatisticsAggregator.ALL_PROFILES_KEY,
            nowMs = now
        )

        assertEquals(WatchStatisticsAggregator.ALL_PROFILES_KEY, snapshotAll.selectedProfileKey)
        assertEquals(7_800_000L, snapshotAll.activeBucket.totalViewingTimeMs)
        assertEquals(3, snapshotAll.activeBucket.sessionsCount)
        assertEquals(3, snapshotAll.activeBucket.uniqueTitlesCount)
        assertEquals(21, snapshotAll.activeBucket.peakHour)
        assertEquals(5, snapshotAll.activeBucket.peakDay)
        assertFalse(snapshotAll.activeBucket.includesEstimatedBaseline)

        // Profile comparison should sort descending by total viewing time
        assertEquals(2, snapshotAll.profileComparison.size)
        assertEquals("Alice", snapshotAll.profileComparison[0].profileName)
        assertEquals(5_400_000L, snapshotAll.profileComparison[0].totalViewingTimeMs)
        assertEquals("Kids", snapshotAll.profileComparison[1].profileName)
        assertEquals(2_400_000L, snapshotAll.profileComparison[1].totalViewingTimeMs)

        // Single profile bucket isolation
        val kidsBucket = snapshotAll.bucketsByProfileKey["srv1_kids"]!!
        assertEquals(2_400_000L, kidsBucket.totalViewingTimeMs)
        assertEquals(16, kidsBucket.peakHour)
        assertEquals(6, kidsBucket.peakDay)
        assertEquals(1, kidsBucket.uniqueTitlesCount)
    }

    @Test
    fun aggregate_computesGenreBreakdownAndFallbackLabels() {
        val now = 1_733_260_800_000L
        val library = listOf(
            MediaItem(
                id = "m_ep",
                serverId = "srv1",
                title = "Pilot",
                mediaType = MediaType.EPISODE,
                genres = emptyList(),
                streamUrl = "http://localhost/ep.mkv"
            )
        )
        val sessions = listOf(
            WatchSession(
                id = "s1",
                mediaId = "m_scifi",
                serverId = "srv1",
                profileKey = "srv1_alice",
                profileId = "alice",
                profileName = "Alice",
                mediaTitle = "Arrival",
                mediaType = MediaType.MOVIE.name,
                genres = listOf("Sci-Fi", "Drama"),
                watchedMs = 2_000_000L,
                recordedAtMs = now,
                hourOfDay = 20,
                dayOfWeek = 2
            ),
            WatchSession(
                id = "s2",
                mediaId = "m_ep",
                serverId = "srv1",
                profileKey = "srv1_alice",
                profileId = "alice",
                profileName = "Alice",
                mediaTitle = "Pilot",
                mediaType = MediaType.EPISODE.name,
                genres = emptyList(),
                watchedMs = 1_000_000L,
                recordedAtMs = now,
                hourOfDay = 20,
                dayOfWeek = 2
            )
        )

        val snap = WatchStatisticsAggregator.aggregate(
            profiles = listOf(profileAlice),
            sessions = sessions,
            libraryItems = library,
            selectedProfileKey = "srv1_alice",
            nowMs = now
        )

        val genres = snap.activeBucket.genreBreakdown
        assertEquals(3, genres.size)
        val totalShare = genres.sumOf { it.sharePct }
        assertEquals(100.0, totalShare, 0.01)
        assertTrue(genres.any { it.genre == "TV & Series" && it.totalMs == 1_000_000L })
        assertTrue(genres.any { it.genre == "Sci-Fi" && it.totalMs == 1_000_000L })
        assertTrue(genres.any { it.genre == "Drama" && it.totalMs == 1_000_000L })
    }

    @Test
    fun aggregate_populatesHourlyAndHeatmapBucketsAndBackfillsWatchedBaseline() {
        val now = 1_733_260_800_000L
        val library = listOf(
            MediaItem(
                id = "m_watched_before",
                serverId = "srv1",
                title = "Interstellar",
                mediaType = MediaType.MOVIE,
                genres = listOf("Sci-Fi"),
                durationMs = 5_400_000L,
                watchStatus = WatchStatus.WATCHED,
                playCount = 1,
                lastPlayedAt = now - 86_400_000L,
                streamUrl = "http://localhost/interstellar.mkv"
            )
        )

        val snap = WatchStatisticsAggregator.aggregate(
            profiles = listOf(profileAlice, profileKids),
            sessions = emptyList(),
            libraryItems = library,
            selectedProfileKey = "srv1_alice",
            nowMs = now
        )

        val bucket = snap.activeBucket
        assertTrue(bucket.includesEstimatedBaseline)
        assertEquals(5_400_000L, bucket.totalViewingTimeMs)
        assertEquals(1, bucket.sessionsCount)
        assertEquals(24, bucket.hourlyFrequency.size)
        assertEquals(7, bucket.weekdayFrequency.size)
        assertEquals(7 * 24, bucket.timeHeatmap.size)
        assertEquals(14, bucket.dailyRecent.size)
        assertEquals("Sci-Fi", bucket.topGenre)

        // Non-active Kids profile should stay at 0
        val kidsBucket = snap.bucketsByProfileKey["srv1_kids"]!!
        assertEquals(0L, kidsBucket.totalViewingTimeMs)
        assertFalse(kidsBucket.includesEstimatedBaseline)
    }
}
