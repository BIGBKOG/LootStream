package com.example.data.remote

import android.content.Context
import coil.Coil
import coil.request.ImageRequest
import com.example.data.local.MediaItemDao
import com.example.data.local.MediaServerDao
import com.example.data.model.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class DownloadStateStatus {
    QUEUED,
    DOWNLOADING
}

data class DownloadTaskProgress(
    val itemId: String,
    val title: String,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val fraction: Float = 0f,
    val status: DownloadStateStatus = DownloadStateStatus.QUEUED
) {
    val percent: Int
        get() = (fraction * 100f).toInt().coerceIn(0, 100)
}

data class DownloadCompletionEvent(
    val itemId: String,
    val title: String,
    val success: Boolean,
    val message: String
)

class OfflineDownloadManager(
    private val context: Context,
    private val itemDao: MediaItemDao,
    private val serverDao: MediaServerDao,
    private val subtitleFetcher: suspend (MediaItem) -> String?
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadSemaphore = Semaphore(2)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _activeDownloads = MutableStateFlow<Map<String, DownloadTaskProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, DownloadTaskProgress>> = _activeDownloads.asStateFlow()

    private val _events = MutableSharedFlow<DownloadCompletionEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<DownloadCompletionEvent> = _events.asSharedFlow()

    private fun downloadClient() = ApiClient.getNoCacheOkHttpClient(context)
        .newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun enqueueDownload(item: MediaItem): Boolean {
        if (!item.supportsDownload) return false
        if (item.isDownloadedOffline && File(item.offlineFilePath).exists()) return false
        if (activeJobs.containsKey(item.id)) return false

        _activeDownloads.update { map ->
            map + (
                item.id to DownloadTaskProgress(
                    itemId = item.id,
                    title = item.title,
                    totalBytes = item.fileSizeBytes,
                    status = DownloadStateStatus.QUEUED
                )
            )
        }

        val job = scope.launch {
            var partFile: File? = null
            try {
                downloadSemaphore.withPermit {
                    ensureActive()
                    _activeDownloads.update { map ->
                        val prev = map[item.id] ?: DownloadTaskProgress(item.id, item.title, totalBytes = item.fileSizeBytes)
                        map + (item.id to prev.copy(status = DownloadStateStatus.DOWNLOADING))
                    }

                    val server = item.serverId?.takeIf { it.isNotBlank() }?.let { serverDao.getById(it)?.toDomain() }
                    if (server != null) {
                        ApiClient.registerHostCredentials(server.serverUrl, server.remoteUrl, server.accessToken)
                    }
                    val resolvedStreamUrl = ApiClient.resolveActiveUrl(context, item.streamUrl)
                    val requestBuilder = Request.Builder().url(resolvedStreamUrl).get()
                    if (server != null && server.accessToken.isNotBlank()) {
                        requestBuilder.header("Authorization", "Bearer ${server.accessToken}")
                    }

                    val client = downloadClient()
                    val response = client.newCall(requestBuilder.build()).execute()
                    response.use { res ->
                        if (!res.isSuccessful) {
                            error("HTTP ${res.code} while downloading \"${item.title}\"")
                        }
                        val body = res.body ?: error("Empty download response body")
                        val contentLength = body.contentLength().takeIf { it > 0L } ?: item.fileSizeBytes
                        val ext = resolveExtension(
                            streamUrl = item.streamUrl,
                            contentType = body.contentType()?.toString().orEmpty(),
                            isAudio = item.mediaType == com.example.data.model.MediaType.AUDIO
                        )
                        val dir = offlineDownloadsDir(context)
                        val safeName = safeFileStem(item.id)
                        val tempFile = File(dir, "$safeName.$ext.part")
                        val finalFile = File(dir, "$safeName.$ext")
                        partFile = tempFile
                        if (finalFile.exists()) finalFile.delete()
                        if (tempFile.exists()) tempFile.delete()

                        val buffer = ByteArray(32 * 1024)
                        var downloaded = 0L
                        var lastEmitMs = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(tempFile).use { output ->
                                while (true) {
                                    ensureActive()
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    downloaded += read

                                    val now = System.currentTimeMillis()
                                    if (now - lastEmitMs >= 180L || (contentLength > 0L && downloaded >= contentLength)) {
                                        lastEmitMs = now
                                        val fraction = if (contentLength > 0L) {
                                            (downloaded.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                        } else 0f
                                        _activeDownloads.update { map ->
                                            if (!map.containsKey(item.id)) map
                                            else map + (
                                                item.id to DownloadTaskProgress(
                                                    itemId = item.id,
                                                    title = item.title,
                                                    bytesDownloaded = downloaded,
                                                    totalBytes = contentLength,
                                                    fraction = fraction,
                                                    status = DownloadStateStatus.DOWNLOADING
                                                )
                                            )
                                        }
                                    }
                                }
                                output.flush()
                            }
                        }

                        if (!tempFile.renameTo(finalFile)) {
                            tempFile.copyTo(finalFile, overwrite = true)
                            tempFile.delete()
                        }
                        partFile = null

                        val cachedSubtitlePath = cacheSubtitlesOffline(item)
                        prefetchArtworkOffline(item)

                        val finalSize = finalFile.length().coerceAtLeast(downloaded)
                        itemDao.updateOfflineDownload(
                            id = item.id,
                            offlineFilePath = finalFile.absolutePath,
                            offlineSubtitlePath = cachedSubtitlePath,
                            downloadedBytes = finalSize,
                            downloadedAt = System.currentTimeMillis()
                        )
                    }
                }
                _events.tryEmit(
                    DownloadCompletionEvent(
                        itemId = item.id,
                        title = item.title,
                        success = true,
                        message = "Downloaded \"${item.title}\" for offline playback"
                    )
                )
            } catch (_: CancellationException) {
                runCatching { partFile?.delete() }
            } catch (e: Throwable) {
                runCatching { partFile?.delete() }
                val msg = if (e.isOfflineHostError()) {
                    "Host computer is offline"
                } else {
                    e.message?.ifBlank { null } ?: "Download failed for \"${item.title}\""
                }
                _events.tryEmit(
                    DownloadCompletionEvent(
                        itemId = item.id,
                        title = item.title,
                        success = false,
                        message = msg
                    )
                )
            } finally {
                activeJobs.remove(item.id)
                _activeDownloads.update { it - item.id }
            }
        }

        activeJobs[item.id] = job
        return true
    }

    fun enqueueBatch(items: List<MediaItem>): Int {
        var queued = 0
        for (item in items) {
            if (enqueueDownload(item)) queued++
        }
        return queued
    }

    fun cancelDownload(itemId: String) {
        activeJobs.remove(itemId)?.cancel()
        _activeDownloads.update { it - itemId }
        val dir = offlineDownloadsDir(context)
        val stem = safeFileStem(itemId)
        runCatching {
            dir.listFiles()?.filter { it.name.startsWith(stem) && it.name.endsWith(".part") }?.forEach { it.delete() }
        }
    }

    suspend fun removeDownloadedItem(item: MediaItem) = withContext(Dispatchers.IO) {
        cancelDownload(item.id)
        if (item.offlineFilePath.isNotBlank()) {
            runCatching { File(item.offlineFilePath).delete() }
        }
        if (item.offlineSubtitlePath.isNotBlank()) {
            runCatching { File(item.offlineSubtitlePath).delete() }
        }
        itemDao.updateOfflineDownload(
            id = item.id,
            offlineFilePath = "",
            offlineSubtitlePath = "",
            downloadedBytes = 0L,
            downloadedAt = 0L
        )
    }

    suspend fun removeAllDownloadedItems(): Long = withContext(Dispatchers.IO) {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        _activeDownloads.value = emptyMap()

        var freed = 0L
        runCatching {
            val dir = offlineDownloadsDir(context)
            freed += dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            dir.deleteRecursively()
            dir.mkdirs()
        }
        runCatching {
            val subDir = offlineSubtitlesDir(context)
            subDir.listFiles()?.filter { it.name.endsWith("_offline.vtt") }?.forEach {
                freed += it.length()
                it.delete()
            }
        }
        itemDao.clearAllOfflineDownloads()
        freed
    }

    private suspend fun cacheSubtitlesOffline(item: MediaItem): String {
        if (!item.supportsSubtitles && item.subtitleUrl.isBlank()) return ""
        return runCatching {
            var text = subtitleFetcher(item)
            if (text.isNullOrBlank() && item.subtitleUrl.startsWith("http", ignoreCase = true)) {
                val req = Request.Builder().url(item.subtitleUrl).get().build()
                downloadClient().newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        text = res.body?.string()
                    }
                }
            }
            if (text.isNullOrBlank()) return@runCatching ""
            val subFile = File(offlineSubtitlesDir(context), "${safeFileStem(item.id)}_offline.vtt")
            subFile.writeText(text!!, Charsets.UTF_8)
            subFile.absolutePath
        }.getOrDefault("")
    }

    private fun prefetchArtworkOffline(item: MediaItem) {
        val loader = Coil.imageLoader(context)
        listOf(item.posterUrl, item.backdropUrl)
            .filter { it.startsWith("http", ignoreCase = true) }
            .distinct()
            .forEach { url ->
                runCatching {
                    loader.enqueue(
                        ImageRequest.Builder(context)
                            .data(url)
                            .build()
                    )
                }
            }
    }

    private fun safeFileStem(itemId: String): String =
        itemId.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private fun resolveExtension(streamUrl: String, contentType: String, isAudio: Boolean): String {
        val urlPath = streamUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        val extFromUrl = urlPath.substringAfterLast('.', "")
        if (extFromUrl in setOf("mp4", "mkv", "webm", "mov", "m4v", "avi", "ts", "mp3", "flac", "m4a", "aac", "ogg", "wav")) {
            return extFromUrl
        }
        val lowerCt = contentType.lowercase(Locale.US)
        return when {
            "matroska" in lowerCt -> "mkv"
            "webm" in lowerCt -> "webm"
            "quicktime" in lowerCt -> "mov"
            "mpeg" in lowerCt && isAudio -> "mp3"
            "flac" in lowerCt -> "flac"
            "mp4" in lowerCt && isAudio -> "m4a"
            isAudio -> "mp3"
            else -> "mp4"
        }
    }

    companion object {
        fun offlineDownloadsDir(context: Context): File =
            File(context.filesDir, "offline_downloads").apply { mkdirs() }

        fun offlineSubtitlesDir(context: Context): File =
            File(context.filesDir, "subtitles").apply { mkdirs() }

        fun getOfflineDownloadsSizeBytes(context: Context): Long {
            return runCatching {
                val dir = File(context.filesDir, "offline_downloads")
                val videoBytes = if (dir.exists()) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
                val subDir = File(context.filesDir, "subtitles")
                val subBytes = if (subDir.exists()) {
                    subDir.listFiles()?.filter { it.name.endsWith("_offline.vtt") }?.sumOf { it.length() } ?: 0L
                } else 0L
                videoBytes + subBytes
            }.getOrDefault(0L)
        }
    }
}
