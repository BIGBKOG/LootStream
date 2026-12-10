package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaItemDao {
    @Query("SELECT * FROM media_items ORDER BY lastPlayedAt DESC, addedAt DESC")
    fun observeAll(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items")
    suspend fun getAllOnce(): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Query(
        "UPDATE media_items SET playbackPositionMs = :positionMs, durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END, watchStatus = :watchStatus, lastPlayedAt = :lastPlayedAt, playCount = playCount + :playIncrement WHERE id = :id"
    )
    suspend fun updatePlaybackProgress(
        id: String,
        positionMs: Long,
        durationMs: Long,
        watchStatus: String,
        lastPlayedAt: Long,
        playIncrement: Int = 0
    )

    @Query("UPDATE media_items SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: String, isFavorite: Boolean)

    @Query("UPDATE media_items SET isWatchlist = :isWatchlist WHERE id = :id")
    suspend fun updateWatchlist(id: String, isWatchlist: Boolean)

    @Query("UPDATE media_items SET watchStatus = :watchStatus WHERE id = :id")
    suspend fun updateWatchStatus(id: String, watchStatus: String)

    @Query("UPDATE media_items SET subtitleUrl = :subtitleUrl WHERE id = :id")
    suspend fun updateSubtitleUrl(id: String, subtitleUrl: String)

    @Query(
        """
        UPDATE media_items SET
            offlineFilePath = :offlineFilePath,
            offlineSubtitlePath = :offlineSubtitlePath,
            downloadedBytes = :downloadedBytes,
            downloadedAt = :downloadedAt
        WHERE id = :id
        """
    )
    suspend fun updateOfflineDownload(
        id: String,
        offlineFilePath: String,
        offlineSubtitlePath: String,
        downloadedBytes: Long,
        downloadedAt: Long
    )

    @Query("UPDATE media_items SET offlineFilePath = '', offlineSubtitlePath = '', downloadedBytes = 0, downloadedAt = 0")
    suspend fun clearAllOfflineDownloads()

    @Query(
        """
        UPDATE media_items SET
            title = CASE WHEN :title != '' THEN :title ELSE title END,
            mediaType = CASE WHEN :mediaType != '' THEN :mediaType ELSE mediaType END,
            posterUrl = :posterUrl,
            backdropUrl = :backdropUrl,
            overview = :overview,
            releaseYear = :releaseYear,
            communityRating = :communityRating,
            genresCsv = :genresCsv,
            castCsv = :castCsv,
            director = :director,
            imdbId = :imdbId,
            contentRating = CASE WHEN :contentRating != '' THEN :contentRating ELSE contentRating END,
            metadataFetchedAt = :metadataFetchedAt
        WHERE id = :id
        """
    )
    suspend fun updateEnrichedMetadata(
        id: String,
        title: String = "",
        mediaType: String = "",
        posterUrl: String,
        backdropUrl: String,
        overview: String,
        releaseYear: Int?,
        communityRating: Double?,
        genresCsv: String,
        castCsv: String,
        director: String,
        imdbId: String,
        contentRating: String = "",
        metadataFetchedAt: Long
    )

    @Query("DELETE FROM media_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM media_items WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM media_items WHERE sourceType != 'PC_HOST'")
    suspend fun deleteAllNonServerMedia()

    @Query("DELETE FROM media_items")
    suspend fun clearAll()
}

@Dao
interface MediaServerDao {
    @Query("SELECT * FROM media_servers ORDER BY lastSyncedAt DESC")
    fun observeAll(): Flow<List<MediaServerEntity>>

    @Query("SELECT * FROM media_servers")
    suspend fun getAllOnce(): List<MediaServerEntity>

    @Query("SELECT * FROM media_servers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaServerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(server: MediaServerEntity)

    @Query("DELETE FROM media_servers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM media_servers")
    suspend fun clearAll()
}

@Dao
interface HostProfileDao {
    @Query("SELECT * FROM host_profiles ORDER BY isDefault DESC, createdAt ASC, name ASC")
    fun observeAll(): Flow<List<HostProfileEntity>>

    @Query("SELECT * FROM host_profiles ORDER BY isDefault DESC, createdAt ASC, name ASC")
    suspend fun getAllOnce(): List<HostProfileEntity>

    @Query("SELECT * FROM host_profiles WHERE serverId = :serverId ORDER BY isDefault DESC, createdAt ASC")
    suspend fun getByServerOnce(serverId: String): List<HostProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: HostProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(profiles: List<HostProfileEntity>)

    @Query("DELETE FROM host_profiles WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM host_profiles")
    suspend fun clearAll()
}

@Dao
interface WatchSessionDao {
    @Query("SELECT * FROM watch_sessions ORDER BY recordedAtMs DESC")
    fun observeAll(): Flow<List<WatchSessionEntity>>

    @Query("SELECT * FROM watch_sessions ORDER BY recordedAtMs DESC")
    suspend fun getAllOnce(): List<WatchSessionEntity>

    @Query("SELECT * FROM watch_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WatchSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: WatchSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(sessions: List<WatchSessionEntity>)

    @Query("DELETE FROM watch_sessions WHERE serverId = :serverId AND id LIKE 'hostevt_%'")
    suspend fun deleteHostSyncedByServerId(serverId: String)

    @Query("DELETE FROM watch_sessions WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM watch_sessions")
    suspend fun clearAll()
}

@Dao
interface VirtualChannelDao {
    @Query("SELECT * FROM virtual_channels ORDER BY isPinned DESC, channelNumber ASC, name ASC")
    fun observeAll(): Flow<List<VirtualChannelEntity>>

    @Query("SELECT * FROM virtual_channels ORDER BY isPinned DESC, channelNumber ASC, name ASC")
    suspend fun getAllOnce(): List<VirtualChannelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(channel: VirtualChannelEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(channels: List<VirtualChannelEntity>)

    @Query("DELETE FROM virtual_channels WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM virtual_channels WHERE isAutoGenerated = 1")
    suspend fun deleteAutoGenerated()

    @Query("DELETE FROM virtual_channels")
    suspend fun clearAll()
}
