package com.example.data.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class IptvSourceType(val label: String) {
    M3U_FILE("M3U File"),
    M3U_URL("M3U / M3U8 URL"),
    XMLTV_FILE("XML / XMLTV File"),
    XMLTV_URL("XMLTV URL"),
    HDHOMERUN("HDHomeRun Tuner"),
    USB_COAX("USB Coax Antenna")
}

data class IptvSource(
    val id: String,
    val name: String,
    val sourceType: IptvSourceType,
    val m3uUriOrUrl: String = "",
    val xmltvUriOrUrl: String = "",
    val deviceId: String = "",
    val modelNumber: String = "",
    val baseUrl: String = "",
    val tunerCount: Int = 0,
    val channelCount: Int = 0,
    val epgProgramCount: Int = 0,
    val lastSyncedAtMs: Long = System.currentTimeMillis(),
    val isEnabled: Boolean = true
)

data class IptvChannel(
    val id: String,
    val sourceId: String,
    val channelNumber: String = "",
    val name: String,
    val streamUrl: String,
    val logoUrl: String = "",
    val groupTitle: String = "Live TV",
    val tvgId: String = "",
    val tvgName: String = "",
    val isHd: Boolean = false,
    val isFavorite: Boolean = false,
    val sourceType: IptvSourceType = IptvSourceType.M3U_FILE,
    val userAgent: String = "",
    val referer: String = "",
    val sortOrder: Int = 0
) {
    val displayNumber: String
        get() = channelNumber.ifBlank { (sortOrder + 1).toString() }

    val hasPlayableStream: Boolean
        get() = streamUrl.startsWith("http://", ignoreCase = true) ||
            streamUrl.startsWith("https://", ignoreCase = true) ||
            streamUrl.startsWith("rtsp://", ignoreCase = true) ||
            streamUrl.startsWith("rtmp://", ignoreCase = true) ||
            streamUrl.startsWith("udp://", ignoreCase = true)

    fun toPlayableMediaItem(nowProgramTitle: String? = null): MediaItem {
        val subtitleText = buildString {
            if (channelNumber.isNotBlank()) append("CH $channelNumber")
            if (groupTitle.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(groupTitle)
            }
            if (!nowProgramTitle.isNullOrBlank()) {
                if (isNotEmpty()) append(" • ")
                append(nowProgramTitle)
            }
        }
        return MediaItem(
            id = "iptv_$id",
            title = name,
            subtitle = subtitleText.ifBlank { sourceType.label },
            overview = nowProgramTitle ?: "Live IPTV / Tuner Broadcast",
            mediaType = MediaType.LIVE_STREAM,
            sourceType = MediaSourceType.STREAM_URL,
            streamUrl = streamUrl,
            posterUrl = logoUrl,
            backdropUrl = logoUrl,
            codecBadge = when {
                sourceType == IptvSourceType.HDHOMERUN -> if (isHd) "HDHomeRun HD" else "HDHomeRun"
                sourceType == IptvSourceType.USB_COAX -> if (isHd) "USB Coax HD" else "USB Coax"
                streamUrl.contains(".m3u8", ignoreCase = true) -> if (isHd) "HLS HD" else "HLS"
                else -> if (isHd) "IPTV HD" else "IPTV"
            }
        )
    }
}

data class EpgProgram(
    val id: String,
    val sourceId: String,
    val channelTvgId: String,
    val title: String,
    val subtitle: String = "",
    val description: String = "",
    val category: String = "",
    val startTimeMs: Long,
    val endTimeMs: Long,
    val iconUrl: String = ""
) {
    val durationMs: Long
        get() = (endTimeMs - startTimeMs).coerceAtLeast(0L)

    val durationMinutes: Int
        get() = ((durationMs / 60_000L).toInt()).coerceAtLeast(1)

    fun progressFraction(nowMs: Long = System.currentTimeMillis()): Float {
        val dur = durationMs
        if (dur <= 0L) return 0f
        return ((nowMs - startTimeMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    }

    fun formattedTimeRange(): String {
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        return "${fmt.format(Date(startTimeMs))} – ${fmt.format(Date(endTimeMs))}"
    }

    fun formattedStartTime(): String {
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        return fmt.format(Date(startTimeMs))
    }
}

data class IptvChannelGuideRow(
    val channel: IptvChannel,
    val nowPlaying: EpgProgram? = null,
    val upcomingPrograms: List<EpgProgram> = emptyList(),
    val activeRecording: DvrRecording? = null
)

enum class DvrRecordingStatus(val label: String) {
    SCHEDULED("Scheduled"),
    RECORDING("Recording"),
    COMPLETED("Recorded"),
    CANCELLED("Cancelled"),
    FAILED("Failed")
}

data class DvrRecording(
    val id: String,
    val channelId: String,
    val channelName: String,
    val channelNumber: String = "",
    val streamUrl: String,
    val programTitle: String,
    val programSubtitle: String = "",
    val startTimeMs: Long,
    val endTimeMs: Long,
    val actualStartMs: Long = 0L,
    val actualEndMs: Long = 0L,
    val status: DvrRecordingStatus = DvrRecordingStatus.SCHEDULED,
    val filePath: String = "",
    val bytesRecorded: Long = 0L,
    val errorMessage: String = "",
    val sourceType: IptvSourceType = IptvSourceType.M3U_FILE,
    val userAgent: String = "",
    val referer: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val formattedSize: String
        get() {
            val mb = bytesRecorded / (1024.0 * 1024.0)
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
                bytesRecorded >= 1024L -> "${bytesRecorded / 1024L} KB"
                else -> "$bytesRecorded B"
            }
        }

    val scheduledDurationMinutes: Int
        get() = (((endTimeMs - startTimeMs).coerceAtLeast(60_000L)) / 60_000L).toInt()

    fun formattedScheduleRange(): String {
        val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        val endFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        return "${fmt.format(Date(startTimeMs))} – ${endFmt.format(Date(endTimeMs))}"
    }

    fun toPlayableMediaItem(): MediaItem {
        val durMs = when {
            actualEndMs > actualStartMs && actualStartMs > 0L -> actualEndMs - actualStartMs
            else -> (endTimeMs - startTimeMs).coerceAtLeast(0L)
        }
        return MediaItem(
            id = "dvr_$id",
            title = programTitle,
            subtitle = listOfNotNull(
                channelNumber.takeIf { it.isNotBlank() }?.let { "CH $it" },
                channelName.takeIf { it.isNotBlank() },
                "DVR Recording"
            ).joinToString(" • "),
            overview = programSubtitle.ifBlank { "Recorded from $channelName (${formattedScheduleRange()})" },
            mediaType = MediaType.VIDEO,
            sourceType = MediaSourceType.LOCAL,
            streamUrl = if (filePath.isNotBlank()) "file://$filePath" else streamUrl,
            durationMs = durMs,
            codecBadge = "DVR TS",
            fileSizeBytes = bytesRecorded,
            offlineFilePath = filePath,
            downloadedBytes = bytesRecorded,
            downloadedAt = actualEndMs.takeIf { it > 0L } ?: createdAtMs
        )
    }
}

data class DiscoveredTunerDevice(
    val deviceId: String,
    val friendlyName: String,
    val modelNumber: String,
    val firmwareVersion: String = "",
    val baseUrl: String,
    val lineupUrl: String,
    val tunerCount: Int = 2,
    val deviceAuth: String = "",
    val ipAddress: String = "",
    val discoveryMethod: String = "HDHomeRun UDP"
)

data class HostUsbCoaxTunerDevice(
    val id: String,
    val name: String,
    val platform: String = "",
    val kind: String = "USB_COAX",
    val driver: String = "",
    val deviceNode: String = "",
    val defaultStandard: String = "ATSC",
    val capabilities: List<String> = emptyList()
)

data class HostUsbCoaxPlaylist(
    val id: String,
    val fileName: String,
    val filePath: String = "",
    val playlistUrl: String = "",
    val channelCount: Int = 0,
    val standard: String = "ATSC",
    val country: String = "US",
    val updatedAtMs: Long = 0L
)

data class HostUsbCoaxDetectResult(
    val devices: List<HostUsbCoaxTunerDevice> = emptyList(),
    val playlists: List<HostUsbCoaxPlaylist> = emptyList(),
    val platform: String = "",
    val ffmpegAvailable: Boolean = false,
    val scanToolReady: Boolean = false,
    val lastMessage: String = ""
)

data class HostUsbCoaxScanResult(
    val ok: Boolean,
    val message: String = "",
    val m3uText: String = "",
    val playlist: HostUsbCoaxPlaylist? = null,
    val detectResult: HostUsbCoaxDetectResult? = null
)
