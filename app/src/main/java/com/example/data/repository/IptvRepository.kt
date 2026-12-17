package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.AppDatabase
import com.example.data.local.EpgProgramEntity
import com.example.data.local.IptvChannelEntity
import com.example.data.local.IptvSourceEntity
import com.example.data.model.DiscoveredTunerDevice
import com.example.data.model.DvrRecording
import com.example.data.model.EpgProgram
import com.example.data.model.IptvChannel
import com.example.data.model.IptvSource
import com.example.data.model.IptvSourceType
import com.example.iptv.HdHomeRunDiscovery
import com.example.iptv.IptvPlaylistParser
import com.example.iptv.LiveDvrRecorderEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class IptvImportResult(
    val source: IptvSource,
    val channelsImported: Int,
    val programsImported: Int
)

class IptvRepository(
    private val context: Context,
    private val database: AppDatabase = AppDatabase.getInstance(context)
) {
    private val sourceDao = database.iptvSourceDao()
    private val channelDao = database.iptvChannelDao()
    private val epgDao = database.epgProgramDao()
    private val dvrDao = database.dvrRecordingDao()

    val dvrEngine = LiveDvrRecorderEngine(context.applicationContext, database)

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun observeSources(): Flow<List<IptvSource>> =
        sourceDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeChannels(): Flow<List<IptvChannel>> =
        channelDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeEpgPrograms(): Flow<List<EpgProgram>> =
        epgDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeDvrRecordings(): Flow<List<DvrRecording>> =
        dvrDao.observeAll().map { list -> list.map { it.toDomain() } }

    /**
     * Imports a local .m3u, .m3u8, or .xml (XMLTV / XML channel list) file picked via SAF OpenDocument.
     */
    suspend fun importLocalFile(uri: Uri): Result<IptvImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveDisplayName(uri)
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }?.trim().orEmpty()

            if (content.isBlank()) {
                throw IllegalArgumentException("Selected file is empty or unreadable")
            }

            val looksLikeXml = fileName.endsWith(".xml", ignoreCase = true) ||
                content.startsWith("<?xml", ignoreCase = true) ||
                content.startsWith("<tv", ignoreCase = true) ||
                content.startsWith("<Lineup", ignoreCase = true) ||
                content.startsWith("<channels", ignoreCase = true) ||
                content.startsWith("<items", ignoreCase = true)

            val sourceId = "src_" + UUID.randomUUID().toString().replace("-", "").take(10)
            val cleanName = fileName.substringBeforeLast('.').ifBlank {
                if (looksLikeXml) "XMLTV Guide" else "IPTV Playlist"
            }

            if (looksLikeXml) {
                val parsed = IptvPlaylistParser.parseXml(
                    rawXml = content,
                    sourceId = sourceId,
                    sourceType = IptvSourceType.XMLTV_FILE
                )
                if (parsed.channels.isEmpty() && parsed.programs.isEmpty()) {
                    throw IllegalArgumentException("No valid channels or XMLTV guide programs found in XML file")
                }
                val source = IptvSource(
                    id = sourceId,
                    name = cleanName,
                    sourceType = IptvSourceType.XMLTV_FILE,
                    xmltvUriOrUrl = uri.toString(),
                    channelCount = parsed.channels.size,
                    epgProgramCount = parsed.programs.size,
                    lastSyncedAtMs = System.currentTimeMillis()
                )
                sourceDao.upsert(IptvSourceEntity.fromDomain(source))
                if (parsed.channels.isNotEmpty()) {
                    channelDao.upsertAll(parsed.channels.map { IptvChannelEntity.fromDomain(it) })
                }
                if (parsed.programs.isNotEmpty()) {
                    epgDao.upsertAll(parsed.programs.map { EpgProgramEntity.fromDomain(it) })
                }
                IptvImportResult(source, parsed.channels.size, parsed.programs.size)
            } else {
                val parsed = IptvPlaylistParser.parseM3u(
                    rawContent = content,
                    sourceId = sourceId,
                    sourceName = cleanName,
                    sourceType = IptvSourceType.M3U_FILE
                )
                if (parsed.channels.isEmpty()) {
                    throw IllegalArgumentException("No playable channels found in M3U / M3U8 file")
                }
                var epgCount = 0
                if (parsed.embeddedXmltvUrl.startsWith("http://", ignoreCase = true) ||
                    parsed.embeddedXmltvUrl.startsWith("https://", ignoreCase = true)
                ) {
                    val xmlText = fetchRemoteText(parsed.embeddedXmltvUrl)
                    if (!xmlText.isNullOrBlank()) {
                        val xmlParsed = IptvPlaylistParser.parseXml(xmlText, sourceId, IptvSourceType.M3U_FILE)
                        if (xmlParsed.programs.isNotEmpty()) {
                            epgDao.upsertAll(xmlParsed.programs.map { EpgProgramEntity.fromDomain(it) })
                            epgCount = xmlParsed.programs.size
                        }
                    }
                }
                val source = IptvSource(
                    id = sourceId,
                    name = cleanName,
                    sourceType = IptvSourceType.M3U_FILE,
                    m3uUriOrUrl = uri.toString(),
                    xmltvUriOrUrl = parsed.embeddedXmltvUrl,
                    channelCount = parsed.channels.size,
                    epgProgramCount = epgCount,
                    lastSyncedAtMs = System.currentTimeMillis()
                )
                sourceDao.upsert(IptvSourceEntity.fromDomain(source))
                channelDao.upsertAll(parsed.channels.map { IptvChannelEntity.fromDomain(it) })
                IptvImportResult(source, parsed.channels.size, epgCount)
            }
        }
    }

    /**
     * Imports a remote .m3u / .m3u8 URL and/or remote .xml XMLTV EPG URL.
     */
    suspend fun importRemoteSource(
        name: String,
        m3uUrl: String,
        xmltvUrl: String = ""
    ): Result<IptvImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanM3u = m3uUrl.trim()
            val cleanXml = xmltvUrl.trim()
            if (cleanM3u.isBlank() && cleanXml.isBlank()) {
                throw IllegalArgumentException("Enter an M3U/M3U8 URL or an XMLTV URL")
            }
            if (cleanM3u.isNotBlank() && !isHttpUrl(cleanM3u)) {
                throw IllegalArgumentException("M3U URL must start with http:// or https://")
            }
            if (cleanXml.isNotBlank() && !isHttpUrl(cleanXml)) {
                throw IllegalArgumentException("XML URL must start with http:// or https://")
            }

            val sourceId = stableSourceId("url|$cleanM3u|$cleanXml")
            val sourceType = if (cleanM3u.isNotBlank()) IptvSourceType.M3U_URL else IptvSourceType.XMLTV_URL
            val displayName = name.trim().ifBlank {
                if (cleanM3u.isNotBlank()) deriveSourceTitle(cleanM3u, "IPTV Playlist")
                else deriveSourceTitle(cleanXml, "XMLTV Guide")
            }

            var importedChannels = emptyList<IptvChannel>()
            var resolvedXmlUrl = cleanXml

            if (cleanM3u.isNotBlank()) {
                val m3uBody = fetchRemoteText(cleanM3u)
                    ?: throw IllegalStateException("Could not download playlist from $cleanM3u")
                val parsedM3u = IptvPlaylistParser.parseM3u(
                    rawContent = m3uBody,
                    sourceId = sourceId,
                    sourceName = displayName,
                    sourceType = sourceType,
                    originalUrl = cleanM3u
                )
                importedChannels = parsedM3u.channels
                if (resolvedXmlUrl.isBlank() && isHttpUrl(parsedM3u.embeddedXmltvUrl)) {
                    resolvedXmlUrl = parsedM3u.embeddedXmltvUrl
                }
            }

            var importedPrograms = emptyList<EpgProgram>()
            if (resolvedXmlUrl.isNotBlank()) {
                val xmlBody = fetchRemoteText(resolvedXmlUrl)
                if (!xmlBody.isNullOrBlank()) {
                    val parsedXml = IptvPlaylistParser.parseXml(xmlBody, sourceId, sourceType)
                    importedPrograms = parsedXml.programs
                    if (importedChannels.isEmpty() && parsedXml.channels.isNotEmpty()) {
                        importedChannels = parsedXml.channels
                    }
                } else if (cleanM3u.isBlank()) {
                    throw IllegalStateException("Could not download XML from $resolvedXmlUrl")
                }
            }

            if (importedChannels.isEmpty() && importedPrograms.isEmpty()) {
                throw IllegalArgumentException("No playable channels or XMLTV programs were found at that URL")
            }

            channelDao.deleteBySourceId(sourceId)
            epgDao.deleteBySourceId(sourceId)

            val source = IptvSource(
                id = sourceId,
                name = displayName,
                sourceType = sourceType,
                m3uUriOrUrl = cleanM3u,
                xmltvUriOrUrl = resolvedXmlUrl,
                channelCount = importedChannels.size,
                epgProgramCount = importedPrograms.size,
                lastSyncedAtMs = System.currentTimeMillis()
            )
            sourceDao.upsert(IptvSourceEntity.fromDomain(source))
            if (importedChannels.isNotEmpty()) {
                channelDao.upsertAll(importedChannels.map { IptvChannelEntity.fromDomain(it) })
            }
            if (importedPrograms.isNotEmpty()) {
                epgDao.upsertAll(importedPrograms.map { EpgProgramEntity.fromDomain(it) })
            }
            IptvImportResult(source, importedChannels.size, importedPrograms.size)
        }
    }

    /**
     * Imports raw .m3u playlist text (for example from Host USB Coax tuner scan or export).
     */
    suspend fun importRawM3uText(
        name: String,
        m3uContent: String,
        playlistUrl: String = "",
        sourceType: IptvSourceType = IptvSourceType.USB_COAX
    ): Result<IptvImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = m3uContent.trim()
            if (clean.isBlank()) {
                throw IllegalArgumentException("Generated M3U playlist is empty")
            }
            val displayName = name.trim().ifBlank { "USB Coax Antenna" }
            val cleanUrl = playlistUrl.trim()
            val seed = if (cleanUrl.isNotBlank()) "usb_m3u|$cleanUrl" else "usb_m3u|$displayName"
            val sourceId = stableSourceId(seed)
            val parsed = IptvPlaylistParser.parseM3u(
                rawContent = clean,
                sourceId = sourceId,
                sourceName = displayName,
                sourceType = sourceType,
                originalUrl = cleanUrl
            )
            if (parsed.channels.isEmpty()) {
                throw IllegalArgumentException("No playable channels found in M3U playlist")
            }
            channelDao.deleteBySourceId(sourceId)
            val source = IptvSource(
                id = sourceId,
                name = displayName,
                sourceType = sourceType,
                m3uUriOrUrl = cleanUrl,
                xmltvUriOrUrl = parsed.embeddedXmltvUrl,
                channelCount = parsed.channels.size,
                epgProgramCount = 0,
                lastSyncedAtMs = System.currentTimeMillis()
            )
            sourceDao.upsert(IptvSourceEntity.fromDomain(source))
            channelDao.upsertAll(parsed.channels.map { IptvChannelEntity.fromDomain(it) })
            IptvImportResult(source, parsed.channels.size, 0)
        }
    }

    suspend fun discoverHdHomeRunTuners(): List<DiscoveredTunerDevice> =
        HdHomeRunDiscovery.discoverTuners(context)

    suspend fun probeHdHomeRunHost(hostOrUrl: String): DiscoveredTunerDevice? =
        HdHomeRunDiscovery.probeHdHomeRunHost(hostOrUrl)

    suspend fun addOrSyncHdHomeRunDevice(device: DiscoveredTunerDevice): Result<IptvImportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sourceId = "hdhr_" + device.deviceId.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                    .ifBlank { stableSourceId(device.baseUrl) }
                val channels = HdHomeRunDiscovery.fetchDeviceLineup(device, sourceId).getOrThrow()
                if (channels.isEmpty()) {
                    throw IllegalStateException("Connected to ${device.friendlyName}, but its channel lineup is empty. Run a channel scan on your HDHomeRun.")
                }

                channelDao.deleteBySourceId(sourceId)
                channelDao.upsertAll(channels.map { IptvChannelEntity.fromDomain(it) })

                val source = IptvSource(
                    id = sourceId,
                    name = device.friendlyName,
                    sourceType = IptvSourceType.HDHOMERUN,
                    m3uUriOrUrl = device.lineupUrl,
                    deviceId = device.deviceId,
                    modelNumber = device.modelNumber,
                    baseUrl = device.baseUrl,
                    tunerCount = device.tunerCount,
                    channelCount = channels.size,
                    epgProgramCount = 0,
                    lastSyncedAtMs = System.currentTimeMillis()
                )
                sourceDao.upsert(IptvSourceEntity.fromDomain(source))
                IptvImportResult(source, channels.size, 0)
            }
        }

    suspend fun refreshSource(sourceId: String): Result<IptvImportResult> = withContext(Dispatchers.IO) {
        val existing = sourceDao.getById(sourceId)?.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Source not found"))
        when (existing.sourceType) {
            IptvSourceType.HDHOMERUN -> {
                val probed = HdHomeRunDiscovery.probeHdHomeRunHost(existing.baseUrl)
                    ?: DiscoveredTunerDevice(
                        deviceId = existing.deviceId,
                        friendlyName = existing.name,
                        modelNumber = existing.modelNumber,
                        baseUrl = existing.baseUrl,
                        lineupUrl = existing.m3uUriOrUrl.ifBlank { "${existing.baseUrl.trimEnd('/')}/lineup.json" },
                        tunerCount = existing.tunerCount.coerceAtLeast(1)
                    )
                addOrSyncHdHomeRunDevice(probed)
            }
            IptvSourceType.M3U_URL, IptvSourceType.XMLTV_URL -> {
                importRemoteSource(
                    name = existing.name,
                    m3uUrl = existing.m3uUriOrUrl,
                    xmltvUrl = existing.xmltvUriOrUrl
                )
            }
            IptvSourceType.M3U_FILE -> {
                val uri = runCatching { Uri.parse(existing.m3uUriOrUrl) }.getOrNull()
                    ?: return@withContext Result.failure(IllegalArgumentException("Local M3U URI unavailable"))
                importLocalFile(uri)
            }
            IptvSourceType.XMLTV_FILE -> {
                val uri = runCatching { Uri.parse(existing.xmltvUriOrUrl) }.getOrNull()
                    ?: return@withContext Result.failure(IllegalArgumentException("Local XML URI unavailable"))
                importLocalFile(uri)
            }
            IptvSourceType.USB_COAX -> {
                if (isHttpUrl(existing.m3uUriOrUrl)) {
                    val body = fetchRemoteText(existing.m3uUriOrUrl)
                        ?: return@withContext Result.failure(IllegalStateException("Could not download USB Coax .m3u from host"))
                    importRawM3uText(
                        name = existing.name,
                        m3uContent = body,
                        playlistUrl = existing.m3uUriOrUrl,
                        sourceType = IptvSourceType.USB_COAX
                    )
                } else {
                    Result.failure(IllegalArgumentException("Re-scan the USB coax antenna from Sources & Tuners to refresh channels"))
                }
            }
        }
    }

    suspend fun deleteSource(sourceId: String) = withContext(Dispatchers.IO) {
        channelDao.deleteBySourceId(sourceId)
        epgDao.deleteBySourceId(sourceId)
        sourceDao.deleteById(sourceId)
    }

    suspend fun toggleChannelFavorite(channelId: String, favorite: Boolean) = withContext(Dispatchers.IO) {
        channelDao.updateFavorite(channelId, favorite)
    }

    suspend fun startInstantRecording(
        channel: IptvChannel,
        programTitle: String,
        programSubtitle: String = "",
        durationMinutes: Int = 60
    ): DvrRecording = dvrEngine.startInstantRecording(channel, programTitle, programSubtitle, durationMinutes)

    suspend fun scheduleRecording(
        channel: IptvChannel,
        programTitle: String,
        programSubtitle: String = "",
        startTimeMs: Long,
        endTimeMs: Long
    ): DvrRecording = dvrEngine.scheduleRecording(channel, programTitle, programSubtitle, startTimeMs, endTimeMs)

    suspend fun stopRecording(recordingId: String) = dvrEngine.stopRecording(recordingId)
    suspend fun cancelScheduledRecording(recordingId: String) = dvrEngine.cancelScheduledRecording(recordingId)
    suspend fun deleteRecording(recordingId: String) = dvrEngine.deleteRecording(recordingId)

    private fun fetchRemoteText(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "LootStream-IPTV/2.1")
            .get()
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun resolveDisplayName(uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Imported Playlist"
    }

    private fun isHttpUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    private fun deriveSourceTitle(url: String, fallback: String): String {
        return runCatching {
            val uri = java.net.URI(url)
            uri.host?.removePrefix("www.") ?: fallback
        }.getOrDefault(fallback)
    }

    private fun stableSourceId(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(seed.toByteArray(Charsets.UTF_8))
        return "src_" + digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
