package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.data.model.DvrRecording
import com.example.data.model.DvrRecordingStatus
import com.example.data.model.EpgProgram
import com.example.data.model.IptvChannel
import com.example.data.model.IptvSource
import com.example.data.model.IptvSourceType
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "iptv_sources")
data class IptvSourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sourceType: String,
    val m3uUriOrUrl: String = "",
    val xmltvUriOrUrl: String = "",
    val deviceId: String = "",
    val modelNumber: String = "",
    val baseUrl: String = "",
    val tunerCount: Int = 0,
    val channelCount: Int = 0,
    val epgProgramCount: Int = 0,
    val lastSyncedAtMs: Long = 0L,
    val isEnabled: Boolean = true
) {
    fun toDomain() = IptvSource(
        id = id,
        name = name,
        sourceType = runCatching { IptvSourceType.valueOf(sourceType) }.getOrDefault(IptvSourceType.M3U_FILE),
        m3uUriOrUrl = m3uUriOrUrl,
        xmltvUriOrUrl = xmltvUriOrUrl,
        deviceId = deviceId,
        modelNumber = modelNumber,
        baseUrl = baseUrl,
        tunerCount = tunerCount,
        channelCount = channelCount,
        epgProgramCount = epgProgramCount,
        lastSyncedAtMs = lastSyncedAtMs,
        isEnabled = isEnabled
    )

    companion object {
        fun fromDomain(s: IptvSource) = IptvSourceEntity(
            id = s.id,
            name = s.name,
            sourceType = s.sourceType.name,
            m3uUriOrUrl = s.m3uUriOrUrl,
            xmltvUriOrUrl = s.xmltvUriOrUrl,
            deviceId = s.deviceId,
            modelNumber = s.modelNumber,
            baseUrl = s.baseUrl,
            tunerCount = s.tunerCount,
            channelCount = s.channelCount,
            epgProgramCount = s.epgProgramCount,
            lastSyncedAtMs = s.lastSyncedAtMs,
            isEnabled = s.isEnabled
        )
    }
}

@Entity(
    tableName = "iptv_channels",
    indices = [Index(value = ["sourceId"])]
)
data class IptvChannelEntity(
    @PrimaryKey val id: String,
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
    val sourceType: String = "M3U_FILE",
    val userAgent: String = "",
    val referer: String = "",
    val sortOrder: Int = 0
) {
    fun toDomain() = IptvChannel(
        id = id,
        sourceId = sourceId,
        channelNumber = channelNumber,
        name = name,
        streamUrl = streamUrl,
        logoUrl = logoUrl,
        groupTitle = groupTitle,
        tvgId = tvgId,
        tvgName = tvgName,
        isHd = isHd,
        isFavorite = isFavorite,
        sourceType = runCatching { IptvSourceType.valueOf(sourceType) }.getOrDefault(IptvSourceType.M3U_FILE),
        userAgent = userAgent,
        referer = referer,
        sortOrder = sortOrder
    )

    companion object {
        fun fromDomain(c: IptvChannel) = IptvChannelEntity(
            id = c.id,
            sourceId = c.sourceId,
            channelNumber = c.channelNumber,
            name = c.name,
            streamUrl = c.streamUrl,
            logoUrl = c.logoUrl,
            groupTitle = c.groupTitle,
            tvgId = c.tvgId,
            tvgName = c.tvgName,
            isHd = c.isHd,
            isFavorite = c.isFavorite,
            sourceType = c.sourceType.name,
            userAgent = c.userAgent,
            referer = c.referer,
            sortOrder = c.sortOrder
        )
    }
}

@Entity(
    tableName = "iptv_epg_programs",
    indices = [Index(value = ["sourceId"]), Index(value = ["channelTvgId", "startTimeMs"])]
)
data class EpgProgramEntity(
    @PrimaryKey val id: String,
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
    fun toDomain() = EpgProgram(
        id = id,
        sourceId = sourceId,
        channelTvgId = channelTvgId,
        title = title,
        subtitle = subtitle,
        description = description,
        category = category,
        startTimeMs = startTimeMs,
        endTimeMs = endTimeMs,
        iconUrl = iconUrl
    )

    companion object {
        fun fromDomain(p: EpgProgram) = EpgProgramEntity(
            id = p.id,
            sourceId = p.sourceId,
            channelTvgId = p.channelTvgId,
            title = p.title,
            subtitle = p.subtitle,
            description = p.description,
            category = p.category,
            startTimeMs = p.startTimeMs,
            endTimeMs = p.endTimeMs,
            iconUrl = p.iconUrl
        )
    }
}

@Entity(
    tableName = "dvr_recordings",
    indices = [Index(value = ["status", "startTimeMs"])]
)
data class DvrRecordingEntity(
    @PrimaryKey val id: String,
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
    val status: String = "SCHEDULED",
    val filePath: String = "",
    val bytesRecorded: Long = 0L,
    val errorMessage: String = "",
    val sourceType: String = "M3U_FILE",
    val userAgent: String = "",
    val referer: String = "",
    val createdAtMs: Long = 0L
) {
    fun toDomain() = DvrRecording(
        id = id,
        channelId = channelId,
        channelName = channelName,
        channelNumber = channelNumber,
        streamUrl = streamUrl,
        programTitle = programTitle,
        programSubtitle = programSubtitle,
        startTimeMs = startTimeMs,
        endTimeMs = endTimeMs,
        actualStartMs = actualStartMs,
        actualEndMs = actualEndMs,
        status = runCatching { DvrRecordingStatus.valueOf(status) }.getOrDefault(DvrRecordingStatus.SCHEDULED),
        filePath = filePath,
        bytesRecorded = bytesRecorded,
        errorMessage = errorMessage,
        sourceType = runCatching { IptvSourceType.valueOf(sourceType) }.getOrDefault(IptvSourceType.M3U_FILE),
        userAgent = userAgent,
        referer = referer,
        createdAtMs = createdAtMs
    )

    companion object {
        fun fromDomain(r: DvrRecording) = DvrRecordingEntity(
            id = r.id,
            channelId = r.channelId,
            channelName = r.channelName,
            channelNumber = r.channelNumber,
            streamUrl = r.streamUrl,
            programTitle = r.programTitle,
            programSubtitle = r.programSubtitle,
            startTimeMs = r.startTimeMs,
            endTimeMs = r.endTimeMs,
            actualStartMs = r.actualStartMs,
            actualEndMs = r.actualEndMs,
            status = r.status.name,
            filePath = r.filePath,
            bytesRecorded = r.bytesRecorded,
            errorMessage = r.errorMessage,
            sourceType = r.sourceType.name,
            userAgent = r.userAgent,
            referer = r.referer,
            createdAtMs = r.createdAtMs
        )
    }
}

@Dao
interface IptvSourceDao {
    @Query("SELECT * FROM iptv_sources ORDER BY lastSyncedAtMs DESC, name ASC")
    fun observeAll(): Flow<List<IptvSourceEntity>>

    @Query("SELECT * FROM iptv_sources")
    suspend fun getAllOnce(): List<IptvSourceEntity>

    @Query("SELECT * FROM iptv_sources WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): IptvSourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: IptvSourceEntity)

    @Query("DELETE FROM iptv_sources WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface IptvChannelDao {
    @Query("SELECT * FROM iptv_channels ORDER BY isFavorite DESC, sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<IptvChannelEntity>>

    @Query("SELECT * FROM iptv_channels ORDER BY isFavorite DESC, sortOrder ASC, name ASC")
    suspend fun getAllOnce(): List<IptvChannelEntity>

    @Query("SELECT * FROM iptv_channels WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): IptvChannelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(channels: List<IptvChannelEntity>)

    @Query("UPDATE iptv_channels SET isFavorite = :favorite WHERE id = :id")
    suspend fun updateFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM iptv_channels WHERE sourceId = :sourceId")
    suspend fun deleteBySourceId(sourceId: String)

    @Query("DELETE FROM iptv_channels WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface EpgProgramDao {
    @Query("SELECT * FROM iptv_epg_programs WHERE endTimeMs >= :minEndTimeMs ORDER BY startTimeMs ASC")
    fun observeUpcoming(minEndTimeMs: Long): Flow<List<EpgProgramEntity>>

    @Query("SELECT * FROM iptv_epg_programs ORDER BY startTimeMs ASC")
    fun observeAll(): Flow<List<EpgProgramEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM iptv_epg_programs WHERE sourceId = :sourceId")
    suspend fun deleteBySourceId(sourceId: String)

    @Query("DELETE FROM iptv_epg_programs WHERE endTimeMs < :cutoffMs")
    suspend fun pruneEndedBefore(cutoffMs: Long)
}

@Dao
interface DvrRecordingDao {
    @Query("SELECT * FROM dvr_recordings ORDER BY startTimeMs DESC, createdAtMs DESC")
    fun observeAll(): Flow<List<DvrRecordingEntity>>

    @Query("SELECT * FROM dvr_recordings ORDER BY startTimeMs DESC, createdAtMs DESC")
    suspend fun getAllOnce(): List<DvrRecordingEntity>

    @Query("SELECT * FROM dvr_recordings WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DvrRecordingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recording: DvrRecordingEntity)

    @Query("UPDATE dvr_recordings SET status = :status, bytesRecorded = :bytesRecorded, actualStartMs = :actualStartMs, actualEndMs = :actualEndMs, filePath = :filePath, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateProgress(
        id: String,
        status: String,
        bytesRecorded: Long,
        actualStartMs: Long,
        actualEndMs: Long,
        filePath: String,
        errorMessage: String
    )

    @Query("DELETE FROM dvr_recordings WHERE id = :id")
    suspend fun deleteById(id: String)
}
