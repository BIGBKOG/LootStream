package com.example.iptv

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.DvrRecordingEntity
import com.example.data.local.MediaItemEntity
import com.example.data.model.DvrRecording
import com.example.data.model.DvrRecordingStatus
import com.example.data.model.IptvChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Real built-in DVR recording engine for IPTV (HLS .m3u8 & HTTP MPEG-TS) and HDHomeRun tuners.
 * Stores recorded .ts files in app-scoped storage (zero storage permissions required) and
 * automatically registers completed recordings into the LootStream media library.
 */
class LiveDvrRecorderEngine(
    private val context: Context,
    private val database: AppDatabase
) {
    private val dvrDao = database.dvrRecordingDao()
    private val mediaDao = database.mediaItemDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val stopRequestedIds = ConcurrentHashMap.newKeySet<String>()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val dvrDir: File
        get() {
            val base = context.getExternalFilesDir("DVR") ?: File(context.filesDir, "dvr")
            if (!base.exists()) base.mkdirs()
            return base
        }

    init {
        // Recover any interrupted recordings from a prior session and start the DVR scheduler loop.
        scope.launch {
            recoverInterruptedRecordings()
            runSchedulerLoop()
        }
    }

    private suspend fun recoverInterruptedRecordings() {
        val all = runCatching { dvrDao.getAllOnce() }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        for (entity in all) {
            if (entity.status == DvrRecordingStatus.RECORDING.name) {
                val file = entity.filePath.takeIf { it.isNotBlank() }?.let { File(it) }
                if (file != null && file.exists() && file.length() > 8_192L) {
                    val completed = entity.copy(
                        status = DvrRecordingStatus.COMPLETED.name,
                        bytesRecorded = file.length(),
                        actualEndMs = now
                    )
                    dvrDao.upsert(completed)
                    registerCompletedRecordingInLibrary(completed.toDomain())
                } else {
                    dvrDao.upsert(
                        entity.copy(
                            status = DvrRecordingStatus.FAILED.name,
                            actualEndMs = now,
                            errorMessage = "Recording interrupted before stream data was captured"
                        )
                    )
                }
            }
        }
    }

    private suspend fun runSchedulerLoop() {
        while (scope.isActive) {
            runCatching {
                val now = System.currentTimeMillis()
                val scheduled = dvrDao.getAllOnce().filter {
                    it.status == DvrRecordingStatus.SCHEDULED.name
                }
                for (entity in scheduled) {
                    if (entity.endTimeMs <= now) {
                        dvrDao.upsert(
                            entity.copy(
                                status = DvrRecordingStatus.FAILED.name,
                                errorMessage = "Scheduled broadcast window elapsed while app was closed"
                            )
                        )
                    } else if (entity.startTimeMs <= now && !activeJobs.containsKey(entity.id)) {
                        launchRecordingJob(entity.toDomain())
                    }
                }
            }
            delay(4_000L)
        }
    }

    suspend fun startInstantRecording(
        channel: IptvChannel,
        programTitle: String,
        programSubtitle: String = "",
        durationMinutes: Int = 60
    ): DvrRecording {
        val now = System.currentTimeMillis()
        val safeMinutes = durationMinutes.coerceIn(1, 360)
        val recording = DvrRecording(
            id = "rec_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            channelId = channel.id,
            channelName = channel.name,
            channelNumber = channel.channelNumber,
            streamUrl = channel.streamUrl,
            programTitle = programTitle.ifBlank { "${channel.name} Live" },
            programSubtitle = programSubtitle,
            startTimeMs = now,
            endTimeMs = now + safeMinutes * 60_000L,
            actualStartMs = now,
            status = DvrRecordingStatus.RECORDING,
            filePath = buildOutputFile(channel.name, programTitle, now).absolutePath,
            sourceType = channel.sourceType,
            userAgent = channel.userAgent,
            referer = channel.referer,
            createdAtMs = now
        )
        dvrDao.upsert(DvrRecordingEntity.fromDomain(recording))
        launchRecordingJob(recording)
        return recording
    }

    suspend fun scheduleRecording(
        channel: IptvChannel,
        programTitle: String,
        programSubtitle: String = "",
        startTimeMs: Long,
        endTimeMs: Long
    ): DvrRecording {
        val now = System.currentTimeMillis()
        val effectiveStart = startTimeMs.coerceAtLeast(now)
        val effectiveEnd = endTimeMs.coerceAtLeast(effectiveStart + 60_000L)
        val shouldStartNow = effectiveStart <= now + 3_000L
        val recording = DvrRecording(
            id = "rec_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            channelId = channel.id,
            channelName = channel.name,
            channelNumber = channel.channelNumber,
            streamUrl = channel.streamUrl,
            programTitle = programTitle.ifBlank { "${channel.name} Recording" },
            programSubtitle = programSubtitle,
            startTimeMs = effectiveStart,
            endTimeMs = effectiveEnd,
            actualStartMs = if (shouldStartNow) now else 0L,
            status = if (shouldStartNow) DvrRecordingStatus.RECORDING else DvrRecordingStatus.SCHEDULED,
            filePath = buildOutputFile(channel.name, programTitle, effectiveStart).absolutePath,
            sourceType = channel.sourceType,
            userAgent = channel.userAgent,
            referer = channel.referer,
            createdAtMs = now
        )
        dvrDao.upsert(DvrRecordingEntity.fromDomain(recording))
        if (shouldStartNow) {
            launchRecordingJob(recording)
        }
        return recording
    }

    suspend fun stopRecording(recordingId: String) {
        stopRequestedIds.add(recordingId)
        activeJobs[recordingId]?.cancel()
    }

    suspend fun cancelScheduledRecording(recordingId: String) {
        stopRequestedIds.add(recordingId)
        activeJobs[recordingId]?.cancel()
        val existing = dvrDao.getById(recordingId) ?: return
        if (existing.status == DvrRecordingStatus.SCHEDULED.name) {
            dvrDao.upsert(existing.copy(status = DvrRecordingStatus.CANCELLED.name))
        }
    }

    suspend fun deleteRecording(recordingId: String) {
        stopRequestedIds.add(recordingId)
        activeJobs.remove(recordingId)?.cancel()
        val existing = dvrDao.getById(recordingId)
        if (existing != null && existing.filePath.isNotBlank()) {
            runCatching { File(existing.filePath).delete() }
        }
        dvrDao.deleteById(recordingId)
        mediaDao.deleteById("dvr_$recordingId")
    }

    private fun launchRecordingJob(recording: DvrRecording) {
        if (activeJobs.containsKey(recording.id)) return
        stopRequestedIds.remove(recording.id)

        val job = scope.launch {
            val startedAt = System.currentTimeMillis()
            val outFile = if (recording.filePath.isNotBlank()) {
                File(recording.filePath).also { it.parentFile?.mkdirs() }
            } else {
                buildOutputFile(recording.channelName, recording.programTitle, startedAt)
            }
            var totalBytes = 0L
            var errorMsg = ""

            dvrDao.updateProgress(
                id = recording.id,
                status = DvrRecordingStatus.RECORDING.name,
                bytesRecorded = 0L,
                actualStartMs = startedAt,
                actualEndMs = 0L,
                filePath = outFile.absolutePath,
                errorMessage = ""
            )

            try {
                val isHls = isHlsUrl(recording.streamUrl)
                totalBytes = if (isHls) {
                    recordHlsStream(recording, outFile, startedAt)
                } else {
                    recordContinuousStream(recording, outFile, startedAt)
                }
            } catch (_: CancellationException) {
                // Clean user-initiated stop
            } catch (err: Throwable) {
                errorMsg = err.message?.takeIf { it.isNotBlank() } ?: "Stream recording failed"
            } finally {
                val endedAt = System.currentTimeMillis()
                val actualBytes = if (outFile.exists()) outFile.length().coerceAtLeast(totalBytes) else totalBytes
                val wasManualStop = stopRequestedIds.remove(recording.id)
                val finalStatus = when {
                    actualBytes > 4_096L -> DvrRecordingStatus.COMPLETED
                    wasManualStop -> DvrRecordingStatus.CANCELLED
                    errorMsg.isNotBlank() -> DvrRecordingStatus.FAILED
                    else -> DvrRecordingStatus.FAILED
                }
                val finalError = if (finalStatus == DvrRecordingStatus.COMPLETED) "" else {
                    errorMsg.ifBlank { if (wasManualStop) "Stopped before stream data arrived" else "No stream data received" }
                }

                if (finalStatus != DvrRecordingStatus.COMPLETED && outFile.exists() && actualBytes <= 4_096L) {
                    runCatching { outFile.delete() }
                }

                dvrDao.updateProgress(
                    id = recording.id,
                    status = finalStatus.name,
                    bytesRecorded = actualBytes,
                    actualStartMs = startedAt,
                    actualEndMs = endedAt,
                    filePath = if (finalStatus == DvrRecordingStatus.COMPLETED) outFile.absolutePath else "",
                    errorMessage = finalError
                )

                if (finalStatus == DvrRecordingStatus.COMPLETED) {
                    val updated = dvrDao.getById(recording.id)?.toDomain()
                    if (updated != null) {
                        registerCompletedRecordingInLibrary(updated)
                    }
                }
                activeJobs.remove(recording.id)
            }
        }
        activeJobs[recording.id] = job
    }

    private suspend fun recordContinuousStream(
        recording: DvrRecording,
        outFile: File,
        startedAt: Long
    ): Long {
        val req = buildRequest(recording.streamUrl, recording.userAgent, recording.referer)
        var totalBytes = 0L
        var lastDbFlush = startedAt

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Stream returned HTTP ${resp.code}")
            }
            val contentType = resp.header("Content-Type").orEmpty()
            if (contentType.contains("mpegurl", ignoreCase = true) ||
                contentType.contains("vnd.apple.mpegurl", ignoreCase = true)
            ) {
                resp.close()
                return recordHlsStream(recording, outFile, startedAt)
            }

            val bodyStream = resp.body?.byteStream()
                ?: throw IllegalStateException("Empty stream body")

            BufferedOutputStream(FileOutputStream(outFile, true), 64 * 1024).use { out ->
                val buf = ByteArray(32 * 1024)
                while (scope.isActive && !stopRequestedIds.contains(recording.id) &&
                    System.currentTimeMillis() < recording.endTimeMs
                ) {
                    val read = bodyStream.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    totalBytes += read
                    val now = System.currentTimeMillis()
                    if (now - lastDbFlush >= 1_500L) {
                        out.flush()
                        lastDbFlush = now
                        dvrDao.updateProgress(
                            id = recording.id,
                            status = DvrRecordingStatus.RECORDING.name,
                            bytesRecorded = totalBytes,
                            actualStartMs = startedAt,
                            actualEndMs = 0L,
                            filePath = outFile.absolutePath,
                            errorMessage = ""
                        )
                    }
                }
                out.flush()
            }
        }
        return totalBytes
    }

    private suspend fun recordHlsStream(
        recording: DvrRecording,
        outFile: File,
        startedAt: Long
    ): Long {
        var mediaPlaylistUrl = recording.streamUrl
        var totalBytes = 0L
        var lastDbFlush = startedAt
        val seenSegments = LinkedHashSet<String>()

        BufferedOutputStream(FileOutputStream(outFile, true), 64 * 1024).use { out ->
            while (scope.isActive && !stopRequestedIds.contains(recording.id) &&
                System.currentTimeMillis() < recording.endTimeMs
            ) {
                val playlistText = fetchText(mediaPlaylistUrl, recording.userAgent, recording.referer)
                    ?: run {
                        delay(2_000L)
                        continue
                    }

                // If this is a master HLS playlist, select the highest bandwidth variant stream
                if (playlistText.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
                    val bestVariant = pickHighestBandwidthVariant(mediaPlaylistUrl, playlistText)
                    if (bestVariant != null && bestVariant != mediaPlaylistUrl) {
                        mediaPlaylistUrl = bestVariant
                        continue
                    }
                }

                val targetSec = parseTargetDurationSec(playlistText)
                val segments = extractHlsMediaSegments(mediaPlaylistUrl, playlistText)
                var downloadedAny = false

                for (segUrl in segments) {
                    if (stopRequestedIds.contains(recording.id) || System.currentTimeMillis() >= recording.endTimeMs) {
                        break
                    }
                    if (!seenSegments.add(segUrl)) continue
                    if (seenSegments.size > 500) {
                        val oldest = seenSegments.firstOrNull()
                        if (oldest != null) seenSegments.remove(oldest)
                    }
                    val segBytes = downloadSegmentToStream(segUrl, recording.userAgent, recording.referer, out)
                    if (segBytes > 0L) {
                        totalBytes += segBytes
                        downloadedAny = true
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastDbFlush >= 1_500L) {
                        out.flush()
                        lastDbFlush = now
                        dvrDao.updateProgress(
                            id = recording.id,
                            status = DvrRecordingStatus.RECORDING.name,
                            bytesRecorded = totalBytes,
                            actualStartMs = startedAt,
                            actualEndMs = 0L,
                            filePath = outFile.absolutePath,
                            errorMessage = ""
                        )
                    }
                }

                if (playlistText.contains("#EXT-X-ENDLIST", ignoreCase = true) && !downloadedAny) {
                    break
                }

                val pollDelayMs = ((targetSec * 500L).coerceIn(1_500L, 4_500L))
                delay(pollDelayMs)
            }
            out.flush()
        }
        return totalBytes
    }

    private fun fetchText(url: String, userAgent: String, referer: String): String? {
        val req = buildRequest(url, userAgent, referer)
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun downloadSegmentToStream(
        segUrl: String,
        userAgent: String,
        referer: String,
        out: BufferedOutputStream
    ): Long {
        val req = buildRequest(segUrl, userAgent, referer)
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use 0L
                val input = resp.body?.byteStream() ?: return@use 0L
                val buf = ByteArray(32 * 1024)
                var written = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    written += read
                }
                written
            }
        }.getOrDefault(0L)
    }

    private fun pickHighestBandwidthVariant(baseUrl: String, masterText: String): String? {
        val lines = masterText.lineSequence().map { it.trim() }.toList()
        var bestBandwidth = -1L
        var bestUrl: String? = null
        var pendingBandwidth = 0L
        var expectingVariantUrl = false

        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                val bwMatch = Regex("BANDWIDTH=(\\d+)").find(line)
                pendingBandwidth = bwMatch?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                expectingVariantUrl = true
            } else if (expectingVariantUrl && line.isNotBlank() && !line.startsWith("#")) {
                val resolved = resolveUrl(baseUrl, line)
                if (resolved != null && pendingBandwidth >= bestBandwidth) {
                    bestBandwidth = pendingBandwidth
                    bestUrl = resolved
                }
                expectingVariantUrl = false
            }
        }
        return bestUrl
    }

    private fun extractHlsMediaSegments(baseUrl: String, playlistText: String): List<String> {
        val result = mutableListOf<String>()
        for (raw in playlistText.lineSequence()) {
            val line = raw.trim()
            if (line.isBlank() || line.startsWith("#")) continue
            resolveUrl(baseUrl, line)?.let { result.add(it) }
        }
        return result
    }

    private fun parseTargetDurationSec(playlistText: String): Long {
        val match = Regex("#EXT-X-TARGETDURATION:(\\d+)").find(playlistText)
        return match?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(2L, 12L) ?: 4L
    }

    private fun resolveUrl(baseUrl: String, relativeOrAbs: String): String? {
        return runCatching {
            URI(baseUrl).resolve(relativeOrAbs.trim()).toString()
        }.getOrNull()
    }

    private fun isHlsUrl(url: String): Boolean {
        val path = url.substringBefore('?').lowercase(Locale.US)
        return path.endsWith(".m3u8") || path.endsWith(".m3u") || url.contains("m3u8", ignoreCase = true)
    }

    private fun buildRequest(url: String, userAgent: String, referer: String): Request {
        val builder = Request.Builder().url(url).get()
        if (userAgent.isNotBlank()) builder.header("User-Agent", userAgent)
        if (referer.isNotBlank()) builder.header("Referer", referer)
        return builder.build()
    }

    private fun buildOutputFile(channelName: String, programTitle: String, timestampMs: Long): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(timestampMs))
        val safeTitle = (programTitle.ifBlank { channelName })
            .replace(Regex("[^a-zA-Z0-9._-]+"), "_")
            .trim('_')
            .take(42)
            .ifBlank { "dvr_recording" }
        return File(dvrDir, "${safeTitle}_${stamp}.ts")
    }

    private suspend fun registerCompletedRecordingInLibrary(recording: DvrRecording) {
        runCatching {
            val mediaItem = recording.toPlayableMediaItem()
            mediaDao.upsert(MediaItemEntity.fromDomain(mediaItem))
        }
    }
}
