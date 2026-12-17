package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.ChannelScheduleMode
import com.example.data.model.ContentRatingLimit
import com.example.data.model.HostProfile
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.VirtualChannel
import com.example.data.model.WatchSession
import com.example.data.model.WatchStatus

@Entity(tableName = "media_items")
data class MediaItemEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val overview: String,
    val mediaType: String,
    val sourceType: String,
    val streamUrl: String,
    val posterUrl: String,
    val backdropUrl: String,
    val durationMs: Long,
    val playbackPositionMs: Long,
    val releaseYear: Int?,
    val communityRating: Double?,
    val genresCsv: String,
    val castCsv: String = "",
    val director: String = "",
    val imdbId: String = "",
    val contentRating: String = "",
    val metadataFetchedAt: Long = 0L,
    val codecBadge: String,
    val serverId: String?,
    val remoteItemId: String?,
    val seriesName: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val isFavorite: Boolean,
    val isWatchlist: Boolean,
    val watchStatus: String,
    val playCount: Int,
    val lastPlayedAt: Long,
    val addedAt: Long,
    val fileSizeBytes: Long,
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
    fun toDomain(): MediaItem {
        return MediaItem(
            id = id,
            title = title,
            subtitle = subtitle,
            overview = overview,
            mediaType = runCatching { MediaType.valueOf(mediaType) }.getOrDefault(MediaType.VIDEO),
            sourceType = runCatching { MediaSourceType.valueOf(sourceType) }.getOrDefault(MediaSourceType.LOCAL),
            streamUrl = streamUrl,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            durationMs = durationMs,
            playbackPositionMs = playbackPositionMs,
            releaseYear = releaseYear,
            communityRating = communityRating,
            genres = genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            cast = castCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() },
            director = director,
            imdbId = imdbId,
            contentRating = contentRating,
            metadataFetchedAt = metadataFetchedAt,
            codecBadge = codecBadge,
            serverId = serverId,
            remoteItemId = remoteItemId,
            seriesName = seriesName,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            isFavorite = isFavorite,
            isWatchlist = isWatchlist,
            watchStatus = runCatching { WatchStatus.valueOf(watchStatus) }.getOrDefault(WatchStatus.UNWATCHED),
            playCount = playCount,
            lastPlayedAt = lastPlayedAt,
            addedAt = addedAt,
            fileSizeBytes = fileSizeBytes,
            subtitleUrl = subtitleUrl,
            offlineFilePath = offlineFilePath,
            offlineSubtitlePath = offlineSubtitlePath,
            downloadedBytes = downloadedBytes,
            downloadedAt = downloadedAt,
            originServerId = originServerId,
            originServerName = originServerName,
            originItemId = originItemId,
            isFederatedPeer = isFederatedPeer
        )
    }

    companion object {
        fun fromDomain(item: MediaItem): MediaItemEntity {
            return MediaItemEntity(
                id = item.id,
                title = item.title,
                subtitle = item.subtitle,
                overview = item.overview,
                mediaType = item.mediaType.name,
                sourceType = item.sourceType.name,
                streamUrl = item.streamUrl,
                posterUrl = item.posterUrl,
                backdropUrl = item.backdropUrl,
                durationMs = item.durationMs,
                playbackPositionMs = item.playbackPositionMs,
                releaseYear = item.releaseYear,
                communityRating = item.communityRating,
                genresCsv = item.genres.joinToString(","),
                castCsv = item.cast.joinToString("|"),
                director = item.director,
                imdbId = item.imdbId,
                contentRating = item.contentRating,
                metadataFetchedAt = item.metadataFetchedAt,
                codecBadge = item.codecBadge,
                serverId = item.serverId,
                remoteItemId = item.remoteItemId,
                seriesName = item.seriesName,
                seasonNumber = item.seasonNumber,
                episodeNumber = item.episodeNumber,
                isFavorite = item.isFavorite,
                isWatchlist = item.isWatchlist,
                watchStatus = item.watchStatus.name,
                playCount = item.playCount,
                lastPlayedAt = item.lastPlayedAt,
                addedAt = item.addedAt,
                fileSizeBytes = item.fileSizeBytes,
                subtitleUrl = item.subtitleUrl,
                offlineFilePath = item.offlineFilePath,
                offlineSubtitlePath = item.offlineSubtitlePath,
                downloadedBytes = item.downloadedBytes,
                downloadedAt = item.downloadedAt,
                originServerId = item.originServerId,
                originServerName = item.originServerName,
                originItemId = item.originItemId,
                isFederatedPeer = item.isFederatedPeer
            )
        }
    }
}

@Entity(tableName = "media_servers")
data class MediaServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val serverUrl: String,
    val remoteUrl: String = "",
    val hostPlatform: String,
    val accessToken: String,
    val deviceId: String,
    val serverVersion: String,
    val lastSyncedAt: Long,
    val itemCount: Int,
    val isActive: Boolean
) {
    fun toDomain(): HostServerConfig {
        return HostServerConfig(
            id = id,
            name = name,
            serverUrl = serverUrl,
            remoteUrl = remoteUrl,
            hostPlatform = hostPlatform,
            accessToken = accessToken,
            deviceId = deviceId,
            serverVersion = serverVersion,
            lastSyncedAt = lastSyncedAt,
            itemCount = itemCount,
            isActive = isActive
        )
    }

    companion object {
        fun fromDomain(server: HostServerConfig): MediaServerEntity {
            return MediaServerEntity(
                id = server.id,
                name = server.name,
                serverUrl = server.serverUrl,
                remoteUrl = server.remoteUrl,
                hostPlatform = server.hostPlatform,
                accessToken = server.accessToken,
                deviceId = server.deviceId,
                serverVersion = server.serverVersion,
                lastSyncedAt = server.lastSyncedAt,
                itemCount = server.itemCount,
                isActive = server.isActive
            )
        }
    }
}

@Entity(tableName = "host_profiles")
data class HostProfileEntity(
    @PrimaryKey val compositeKey: String,
    val serverId: String,
    val profileId: String,
    val name: String,
    val maxRating: String = "NC-17",
    val avatarColorHex: String = "#00E5FF",
    val isDefault: Boolean = false,
    val isActiveOnHost: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun toDomain(): HostProfile {
        return HostProfile(
            serverId = serverId,
            id = profileId,
            name = name,
            maxRating = ContentRatingLimit.fromWire(maxRating),
            avatarColorHex = avatarColorHex.ifBlank { "#00E5FF" },
            isDefault = isDefault,
            isActiveOnHost = isActiveOnHost,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(profile: HostProfile): HostProfileEntity {
            return HostProfileEntity(
                compositeKey = profile.compositeKey,
                serverId = profile.serverId,
                profileId = profile.id,
                name = profile.name,
                maxRating = profile.maxRating.wireValue,
                avatarColorHex = profile.avatarColorHex.ifBlank { "#00E5FF" },
                isDefault = profile.isDefault,
                isActiveOnHost = profile.isActiveOnHost,
                createdAt = profile.createdAt,
                updatedAt = profile.updatedAt
            )
        }
    }
}

@Entity(tableName = "watch_sessions")
data class WatchSessionEntity(
    @PrimaryKey val id: String,
    val mediaId: String,
    val serverId: String?,
    val profileKey: String,
    val profileId: String,
    val profileName: String,
    val mediaTitle: String,
    val mediaType: String = "VIDEO",
    val genresCsv: String = "",
    val watchedMs: Long = 0L,
    val startedAtMs: Long = 0L,
    val recordedAtMs: Long = 0L,
    val hourOfDay: Int = 0,
    val dayOfWeek: Int = 0
) {
    fun toDomain(): WatchSession {
        return WatchSession(
            id = id,
            mediaId = mediaId,
            serverId = serverId,
            profileKey = profileKey,
            profileId = profileId,
            profileName = profileName,
            mediaTitle = mediaTitle,
            mediaType = mediaType,
            genres = genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            watchedMs = watchedMs,
            startedAtMs = startedAtMs,
            recordedAtMs = recordedAtMs,
            hourOfDay = hourOfDay.coerceIn(0, 23),
            dayOfWeek = dayOfWeek.coerceIn(0, 6)
        )
    }

    companion object {
        fun fromDomain(session: WatchSession): WatchSessionEntity {
            return WatchSessionEntity(
                id = session.id,
                mediaId = session.mediaId,
                serverId = session.serverId,
                profileKey = session.profileKey,
                profileId = session.profileId,
                profileName = session.profileName,
                mediaTitle = session.mediaTitle,
                mediaType = session.mediaType,
                genresCsv = session.genres.joinToString(","),
                watchedMs = session.watchedMs,
                startedAtMs = session.startedAtMs,
                recordedAtMs = session.recordedAtMs,
                hourOfDay = session.hourOfDay.coerceIn(0, 23),
                dayOfWeek = session.dayOfWeek.coerceIn(0, 6)
            )
        }
    }
}

@Entity(tableName = "virtual_channels")
data class VirtualChannelEntity(
    @PrimaryKey val id: String,
    val channelNumber: Int,
    val name: String,
    val tagline: String = "",
    val accentColorHex: String = "#00E5FF",
    val scheduleMode: String = ChannelScheduleMode.SHUFFLE.name,
    val mediaTypesCsv: String = "",
    val genreFilter: String = "",
    val favoritesOnly: Boolean = false,
    val seed: Long = 101L,
    val epochMs: Long = VirtualChannel.DEFAULT_BROADCAST_EPOCH_MS,
    val isAutoGenerated: Boolean = true,
    val autoSlug: String = "",
    val isPinned: Boolean = false,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    fun toDomain(): VirtualChannel {
        val types = mediaTypesCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { name -> runCatching { MediaType.valueOf(name) }.getOrNull() }
            .toSet()
        return VirtualChannel(
            id = id,
            channelNumber = channelNumber,
            name = name,
            tagline = tagline,
            accentColorHex = accentColorHex.ifBlank { "#00E5FF" },
            scheduleMode = runCatching { ChannelScheduleMode.valueOf(scheduleMode) }
                .getOrDefault(ChannelScheduleMode.SHUFFLE),
            mediaTypesFilter = types,
            genreFilter = genreFilter,
            favoritesOnly = favoritesOnly,
            seed = seed,
            epochMs = if (epochMs > 0L) epochMs else VirtualChannel.DEFAULT_BROADCAST_EPOCH_MS,
            isAutoGenerated = isAutoGenerated,
            autoSlug = autoSlug,
            isPinned = isPinned,
            createdAtMs = createdAtMs,
            updatedAtMs = updatedAtMs
        )
    }

    companion object {
        fun fromDomain(channel: VirtualChannel): VirtualChannelEntity {
            return VirtualChannelEntity(
                id = channel.id,
                channelNumber = channel.channelNumber,
                name = channel.name,
                tagline = channel.tagline,
                accentColorHex = channel.accentColorHex.ifBlank { "#00E5FF" },
                scheduleMode = channel.scheduleMode.name,
                mediaTypesCsv = channel.mediaTypesFilter.joinToString(",") { it.name },
                genreFilter = channel.genreFilter,
                favoritesOnly = channel.favoritesOnly,
                seed = channel.seed,
                epochMs = channel.epochMs,
                isAutoGenerated = channel.isAutoGenerated,
                autoSlug = channel.autoSlug,
                isPinned = channel.isPinned,
                createdAtMs = channel.createdAtMs,
                updatedAtMs = channel.updatedAtMs
            )
        }
    }
}
