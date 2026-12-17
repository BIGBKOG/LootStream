package com.example.data.model

import java.util.Locale

enum class MediaSourceType(
    val label: String,
    val badgeColorHex: Long
) {
    ALL("All Sources", 0xFF00E5FF),
    PC_HOST("PC Host", 0xFFAA5CC3),
    LOCAL("Device", 0xFF00FF87),
    STREAM_URL("Stream URL", 0xFF38BDF8)
}

enum class MediaType(
    val label: String,
    val badgeColorHex: Long
) {
    ALL("All Media", 0xFF00E5FF),
    MOVIE("Movies", 0xFF00E5FF),
    SERIES("TV Shows", 0xFFA855F7),
    EPISODE("Episodes", 0xFF8B5CF6),
    VIDEO("Videos", 0xFF38BDF8),
    AUDIO("Audio", 0xFF00FF87),
    GAME("Games", 0xFFF59E0B),
    LIVE_STREAM("Streams", 0xFFF59E0B)
}

enum class WatchStatus(
    val label: String,
    val colorHex: Long
) {
    UNWATCHED("Unwatched", 0xFF94A3B8),
    IN_PROGRESS("In Progress", 0xFF00E5FF),
    WATCHED("Watched", 0xFF00FF87),
    ON_HOLD("Paused", 0xFFFBBF24)
}

enum class MediaSortOption(val label: String) {
    RECENTLY_PLAYED("Recently Played"),
    NEWEST_ADDED("Recently Added"),
    TITLE_ASC("Title (A-Z)"),
    DURATION_DESC("Longest Duration"),
    RATING_DESC("Highest Rated")
}

enum class MainTab(val label: String) {
    HOME("Home"),
    LIBRARY("Library"),
    LIVE_TV("Live TV"),
    COLLECTIONS("Vault"),
    SETTINGS("Settings")
}

enum class CollectionsFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    IN_PROGRESS("Continue"),
    WATCHED("Watched"),
    HOST_ONLY("PC Host"),
    LOCAL_ONLY("Local"),
    DOWNLOADED("Offline")
}

enum class PlayerResizeMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom")
}

enum class AudioNightModeLevel(
    val shortLabel: String,
    val title: String,
    val description: String,
    val thresholdDb: Float,
    val ratio: Float,
    val makeupGainDb: Float,
    val limiterCeilingDb: Float,
    val attackMs: Float,
    val releaseMs: Float
) {
    OFF(
        shortLabel = "Off",
        title = "Standard",
        description = "Unprocessed full dynamic range audio",
        thresholdDb = 0f,
        ratio = 1.0f,
        makeupGainDb = 0f,
        limiterCeilingDb = -0.2f,
        attackMs = 10f,
        releaseMs = 200f
    ),
    BALANCED(
        shortLabel = "DRC",
        title = "Balanced DRC",
        description = "Gently boosts quiet dialogue (+5 dB) and tames sudden loud peaks",
        thresholdDb = -20f,
        ratio = 3.2f,
        makeupGainDb = 5.0f,
        limiterCeilingDb = -1.5f,
        attackMs = 10f,
        releaseMs = 220f
    ),
    NIGHT(
        shortLabel = "Night",
        title = "Night Mode",
        description = "Strong dialogue boost (+9.5 dB) & firm peak clamp (-3 dBFS) for late-night viewing",
        thresholdDb = -25f,
        ratio = 6.5f,
        makeupGainDb = 9.5f,
        limiterCeilingDb = -3.0f,
        attackMs = 6f,
        releaseMs = 260f
    );

    val isEnabled: Boolean get() = this != OFF
}

data class MediaItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val overview: String = "",
    val mediaType: MediaType = MediaType.VIDEO,
    val sourceType: MediaSourceType = MediaSourceType.LOCAL,
    val streamUrl: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val durationMs: Long = 0L,
    val playbackPositionMs: Long = 0L,
    val releaseYear: Int? = null,
    val communityRating: Double? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val director: String = "",
    val imdbId: String = "",
    val contentRating: String = "",
    val metadataFetchedAt: Long = 0L,
    val codecBadge: String = "",
    val serverId: String? = null,
    val remoteItemId: String? = null,
    val seriesName: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val isFavorite: Boolean = false,
    val isWatchlist: Boolean = false,
    val watchStatus: WatchStatus = WatchStatus.UNWATCHED,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val fileSizeBytes: Long = 0L,
    val subtitleUrl: String = "",
    val offlineFilePath: String = "",
    val offlineSubtitlePath: String = "",
    val downloadedBytes: Long = 0L,
    val downloadedAt: Long = 0L,
    val originServerId: String = "",
    val originServerName: String = "",
    val originItemId: String = "",
    val isFederatedPeer: Boolean = false
) {
    val isDownloadedOffline: Boolean
        get() = offlineFilePath.isNotBlank()

    val isAvailableOffline: Boolean
        get() = sourceType == MediaSourceType.LOCAL || isDownloadedOffline

    val supportsDownload: Boolean
        get() = (sourceType == MediaSourceType.PC_HOST || sourceType == MediaSourceType.STREAM_URL) &&
            streamUrl.isNotBlank() &&
            !isEmulatedGame &&
            mediaType != MediaType.LIVE_STREAM

    val hasSubtitles: Boolean
        get() = subtitleUrl.isNotBlank() || offlineSubtitlePath.isNotBlank()

    val supportsSubtitles: Boolean
        get() = mediaType == MediaType.MOVIE || mediaType == MediaType.EPISODE || mediaType == MediaType.VIDEO

    val progressFraction: Float
        get() = if (durationMs > 0L && playbackPositionMs > 0L) {
            (playbackPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val isResumeAvailable: Boolean
        get() = playbackPositionMs > 5_000L && watchStatus != WatchStatus.WATCHED && progressFraction in 0.01f..0.95f

    val effectiveThumbnail: String
        get() = if (mediaType == MediaType.EPISODE) {
            backdropUrl.ifBlank { posterUrl }
        } else {
            posterUrl.ifBlank { backdropUrl }
        }

    val formattedDuration: String
        get() = formatMediaDuration(durationMs)

    val formattedRemaining: String
        get() {
            if (durationMs <= 0L) return ""
            val rem = (durationMs - playbackPositionMs).coerceAtLeast(0L)
            return "${formatMediaDuration(rem)} left"
        }

    val episodeCode: String?
        get() = if (seasonNumber != null && episodeNumber != null) {
            String.format(Locale.US, "S%02dE%02d", seasonNumber, episodeNumber)
        } else null

    val genresText: String
        get() = genres.joinToString(" • ")

    val detectedRomSystem: String?
        get() {
            val badge = codecBadge.trim().uppercase(Locale.US)
            if (badge == "NES" || badge == "FC" || badge == "FAMICOM") return "nes"
            if (badge == "SNES" || badge == "SFC" || badge == "SMC") return "snes"
            val path = streamUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
            return when {
                path.endsWith(".nes") -> "nes"
                path.endsWith(".sfc") || path.endsWith(".smc") -> "snes"
                mediaType == MediaType.GAME && path.endsWith(".zip") -> "nes"
                else -> null
            }
        }

    val isEmulatedGame: Boolean
        get() = detectedRomSystem != null && (
            mediaType == MediaType.GAME ||
                codecBadge.equals("NES", ignoreCase = true) ||
                codecBadge.equals("SNES", ignoreCase = true) ||
                streamUrl.substringBefore('?').lowercase(Locale.US).let {
                    it.endsWith(".nes") || it.endsWith(".sfc") || it.endsWith(".smc")
                }
            )

    val formattedFileSize: String
        get() = formatByteSize(fileSizeBytes)

    val formattedDownloadedSize: String
        get() = formatByteSize(downloadedBytes.takeIf { it > 0L } ?: fileSizeBytes)
}

data class HostServerConfig(
    val id: String,
    val name: String,
    val serverUrl: String,
    val remoteUrl: String = "",
    val hostPlatform: String = "Windows",
    val accessToken: String = "",
    val deviceId: String = "",
    val serverVersion: String = "1.0.0",
    val lastSyncedAt: Long = 0L,
    val itemCount: Int = 0,
    val isActive: Boolean = true
)

data class MediaLibraryStats(
    val totalItems: Int = 0,
    val movieCount: Int = 0,
    val seriesCount: Int = 0,
    val audioCount: Int = 0,
    val videoCount: Int = 0,
    val streamUrlCount: Int = 0,
    val pcHostCount: Int = 0,
    val localCount: Int = 0,
    val continueWatchingCount: Int = 0,
    val favoritesCount: Int = 0,
    val watchedCount: Int = 0,
    val watchlistCount: Int = 0,
    val totalDurationHours: Double = 0.0,
    val watchedDurationHours: Double = 0.0,
    val connectedServersCount: Int = 0,
    val gameCount: Int = 0,
    val downloadedCount: Int = 0,
    val downloadedBytes: Long = 0L
)

data class WatchSession(
    val id: String,
    val mediaId: String,
    val serverId: String? = null,
    val profileKey: String,
    val profileId: String,
    val profileName: String,
    val mediaTitle: String,
    val mediaType: String = "VIDEO",
    val genres: List<String> = emptyList(),
    val watchedMs: Long = 0L,
    val startedAtMs: Long = 0L,
    val recordedAtMs: Long = 0L,
    val hourOfDay: Int = 0,
    val dayOfWeek: Int = 0
)

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.0f MB", mb)
        else -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }
}

fun formatMediaDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return when {
        hours > 0 -> String.format(Locale.US, "%dh %02dm", hours, minutes)
        minutes > 0 -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
        else -> String.format(Locale.US, "%ds", seconds)
    }
}

fun formatPlayerTimestamp(positionMs: Long): String {
    val totalSeconds = (positionMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
