package com.example.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.model.AudioNightModeLevel
import com.example.data.model.LiveChannelPlaybackInfo
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.PlayerResizeMode
import com.example.data.model.TranscodeCodec
import com.example.data.model.TranscodeMode
import com.example.data.model.TranscodeQuality
import com.example.data.remote.ApiClient
import com.example.data.repository.MediaRepository
import com.example.preferences.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val currentItem: MediaItem? = null,
    val queue: List<MediaItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val resizeMode: PlayerResizeMode = PlayerResizeMode.FIT,
    val isPlayerExpanded: Boolean = false,
    val subtitlesEnabled: Boolean = true,
    val activeChannel: LiveChannelPlaybackInfo? = null,
    val transcodeMode: TranscodeMode = TranscodeMode.DIRECT,
    val transcodeQuality: TranscodeQuality = TranscodeQuality.ORIGINAL,
    val transcodeCodec: TranscodeCodec = TranscodeCodec.H264,
    val isTranscoding: Boolean = false,
    val nightMode: AudioNightModeLevel = AudioNightModeLevel.OFF,
    val errorMessage: String? = null
) {
    val hasActiveMedia: Boolean get() = currentItem != null
    val isLiveChannel: Boolean get() = activeChannel != null
    val hasNext: Boolean get() = currentIndex in 0 until (queue.size - 1)
    val hasPrevious: Boolean get() = currentIndex > 0
    val hasSubtitles: Boolean get() = currentItem?.hasSubtitles == true
    val isTranscodeEligible: Boolean
        get() = currentItem?.let {
            it.sourceType == MediaSourceType.PC_HOST &&
                !it.isDownloadedOffline &&
                it.mediaType != MediaType.AUDIO &&
                !it.isEmulatedGame
        } == true
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

class MediaPlaybackController(
    private val context: Context,
    private val repository: MediaRepository,
    private val preferences: AppPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(
        PlaybackUiState(
            playbackSpeed = preferences.defaultPlaybackSpeed,
            resizeMode = preferences.playerResizeMode,
            transcodeMode = preferences.transcodeMode,
            transcodeQuality = preferences.transcodeQuality,
            transcodeCodec = preferences.transcodeCodec,
            nightMode = preferences.audioNightMode
        )
    )
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    @OptIn(UnstableApi::class)
    private val drcAudioProcessor = DrcAudioProcessor(preferences.audioNightMode)

    private val httpDataSourceFactory = OkHttpStreamDataSource.Factory(context.applicationContext)
    private val customStreamHeaders = java.util.concurrent.ConcurrentHashMap<String, Map<String, String>>()

    fun registerStreamHeaders(url: String, userAgent: String, referer: String) {
        val headers = HashMap<String, String>()
        if (userAgent.isNotBlank()) headers["User-Agent"] = userAgent
        if (referer.isNotBlank()) headers["Referer"] = referer
        if (headers.isNotEmpty()) {
            customStreamHeaders[url] = headers
        }
    }

    private val resolvingDataSourceFactory = ResolvingDataSource.Factory(
        DefaultDataSource.Factory(context.applicationContext, httpDataSourceFactory),
        object : ResolvingDataSource.Resolver {
            override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                val uriString = dataSpec.uri.toString()
                if (!uriString.startsWith("http://", ignoreCase = true) &&
                    !uriString.startsWith("https://", ignoreCase = true)
                ) {
                    return dataSpec
                }
                val resolvedUrl = ApiClient.resolveActiveUrl(context.applicationContext, uriString)
                val token = ApiClient.getTokenForUrl(context.applicationContext, resolvedUrl)
                    ?: ApiClient.getTokenForUrl(context.applicationContext, uriString)
                    ?: preferences.pairingToken.takeIf { it.isNotBlank() && resolvedUrl.contains("/api/") }
                val mergedHeaders = HashMap(dataSpec.httpRequestHeaders)
                customStreamHeaders[uriString]?.forEach { (k, v) ->
                    if (!mergedHeaders.containsKey(k)) mergedHeaders[k] = v
                }
                if (!token.isNullOrBlank() && !mergedHeaders.containsKey("Authorization") && resolvedUrl.contains("/api/")) {
                    mergedHeaders["Authorization"] = "Bearer $token"
                }
                return dataSpec.buildUpon()
                    .setUri(Uri.parse(resolvedUrl))
                    .setHttpRequestHeaders(mergedHeaders)
                    .build()
            }
        }
    )

    @OptIn(UnstableApi::class)
    private val renderersFactory = object : DefaultRenderersFactory(context.applicationContext) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            return DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(drcAudioProcessor))
                .build()
        }
    }

    @OptIn(UnstableApi::class)
    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext, renderersFactory)
        .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingDataSourceFactory))
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private var tickerJob: Job? = null
    private var lastPersistedAtMs: Long = 0L
    private var activeSessionId: String = ""
    private var lastWatchSampleAtMs: Long = 0L
    private var transcodeBaseOffsetMs: Long = 0L
    private var isTranscodeActiveForCurrentItem: Boolean = false

    private fun effectivePlayerPositionMs(): Long {
        val raw = player.currentPosition.coerceAtLeast(0L)
        if (!isTranscodeActiveForCurrentItem) return raw
        val total = transcodeBaseOffsetMs + raw
        val knownDur = _uiState.value.durationMs
        return if (knownDur > 0L) total.coerceAtMost(knownDur) else total
    }

    private fun consumeWatchDeltaMs(): Long {
        val now = System.currentTimeMillis()
        val prev = lastWatchSampleAtMs
        lastWatchSampleAtMs = now
        if (prev <= 0L) return 0L
        return (now - prev).coerceIn(0L, 30_000L)
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                lastWatchSampleAtMs = System.currentTimeMillis()
                startTicker()
            } else {
                stopTicker()
                persistCurrentProgress(force = true, collectWatchDelta = true)
                lastWatchSampleAtMs = 0L
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
            _uiState.update {
                it.copy(
                    isBuffering = buffering,
                    durationMs = dur,
                    positionMs = effectivePlayerPositionMs()
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                onMediaEnded()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = error.localizedMessage ?: "Playback failed (${error.errorCodeName})"
                )
            }
        }
    }

    init {
        player.addListener(playerListener)
        player.playbackParameters = PlaybackParameters(preferences.defaultPlaybackSpeed)
    }

    private fun hasLocalOfflineFile(item: MediaItem): Boolean =
        item.offlineFilePath
            .takeIf { it.isNotBlank() }
            ?.let { java.io.File(it) }
            ?.let { it.exists() && it.length() > 0L } == true

    private fun shouldTranscodeItem(
        item: MediaItem,
        mode: TranscodeMode = preferences.transcodeMode,
        quality: TranscodeQuality = preferences.transcodeQuality
    ): Boolean {
        if (item.sourceType != MediaSourceType.PC_HOST) return false
        if (item.isDownloadedOffline || hasLocalOfflineFile(item)) return false
        if (item.mediaType == MediaType.AUDIO || item.isEmulatedGame) return false
        return mode != TranscodeMode.DIRECT || quality != TranscodeQuality.ORIGINAL
    }

    private fun buildStreamUriWithTranscode(
        rawStreamUrl: String,
        useTranscode: Boolean,
        startOffsetMs: Long,
        mode: TranscodeMode,
        quality: TranscodeQuality,
        codec: TranscodeCodec
    ): Uri {
        val baseUri = Uri.parse(rawStreamUrl)
        if (!useTranscode) return baseUri
        val effectiveMode = if (mode == TranscodeMode.DIRECT) TranscodeMode.AUTO_HW else mode
        val builder = baseUri.buildUpon()
            .appendQueryParameter("transcode", "1")
            .appendQueryParameter("mode", effectiveMode.apiValue)
            .appendQueryParameter("codec", codec.apiValue)
            .appendQueryParameter("bitrate", quality.bitrate)
            .appendQueryParameter("fmt", "mp4")
        if (quality.maxHeight > 0) {
            builder.appendQueryParameter("maxHeight", quality.maxHeight.toString())
        }
        if (startOffsetMs > 500L) {
            builder.appendQueryParameter(
                "start",
                String.format(java.util.Locale.US, "%.2f", startOffsetMs / 1000.0)
            )
        }
        return builder.build()
    }

    private fun buildExoMediaItem(
        item: MediaItem,
        useTranscode: Boolean = false,
        startOffsetMs: Long = 0L,
        mode: TranscodeMode = preferences.transcodeMode,
        quality: TranscodeQuality = preferences.transcodeQuality,
        codec: TranscodeCodec = preferences.transcodeCodec
    ): ExoMediaItem {
        val offlineVideoFile = item.offlineFilePath
            .takeIf { it.isNotBlank() }
            ?.let { java.io.File(it) }
            ?.takeIf { it.exists() && it.length() > 0L }
        val mediaUri = if (offlineVideoFile != null) {
            Uri.fromFile(offlineVideoFile)
        } else {
            buildStreamUriWithTranscode(
                rawStreamUrl = item.streamUrl,
                useTranscode = useTranscode,
                startOffsetMs = startOffsetMs,
                mode = mode,
                quality = quality,
                codec = codec
            )
        }

        val builder = ExoMediaItem.Builder()
            .setUri(mediaUri)
            .setMediaId(item.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setSubtitle(item.subtitle)
                    .build()
            )
        if (useTranscode && offlineVideoFile == null) {
            builder.setMimeType(MimeTypes.VIDEO_MP4)
        } else if (offlineVideoFile == null) {
            val rawLower = mediaUri.toString().substringBefore('?').lowercase(java.util.Locale.US)
            when {
                rawLower.endsWith(".m3u8") || mediaUri.toString().contains("m3u8", ignoreCase = true) -> {
                    builder.setMimeType(MimeTypes.APPLICATION_M3U8)
                }
                rawLower.endsWith(".mpd") -> {
                    builder.setMimeType(MimeTypes.APPLICATION_MPD)
                }
            }
        }
        val offlineSubFile = item.offlineSubtitlePath
            .takeIf { it.isNotBlank() }
            ?.let { java.io.File(it) }
            ?.takeIf { it.exists() && it.length() > 0L }
        val subUri = when {
            offlineSubFile != null && (offlineVideoFile != null || item.subtitleUrl.isBlank()) ->
                Uri.fromFile(offlineSubFile)
            item.subtitleUrl.isNotBlank() -> Uri.parse(item.subtitleUrl.trim())
            offlineSubFile != null -> Uri.fromFile(offlineSubFile)
            else -> null
        }
        if (subUri != null) {
            val rawUrl = subUri.toString()
            val mime = if (rawUrl.substringBefore('?').endsWith(".srt", ignoreCase = true)) {
                MimeTypes.APPLICATION_SUBRIP
            } else {
                MimeTypes.TEXT_VTT
            }
            val subConfig = ExoMediaItem.SubtitleConfiguration.Builder(subUri)
                .setMimeType(mime)
                .setLanguage("en")
                .setLabel("Subtitles")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(subConfig))
        }
        return builder.build()
    }

    private fun applySubtitleSelection(enabled: Boolean) {
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
            .setPreferredTextLanguage(if (enabled) "en" else null)
            .build()
    }

    fun playMedia(
        item: MediaItem,
        queue: List<MediaItem> = listOf(item),
        startFromBeginning: Boolean = false,
        expandPlayer: Boolean = true,
        overrideStartPositionMs: Long? = null,
        liveChannel: LiveChannelPlaybackInfo? = null
    ) {
        persistCurrentProgress(force = true, collectWatchDelta = player.isPlaying)
        activeSessionId = java.util.UUID.randomUUID().toString().replace("-", "").take(12)
        lastWatchSampleAtMs = 0L

        val effectiveQueue = if (queue.any { it.id == item.id }) queue else listOf(item) + queue
        val targetIndex = effectiveQueue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        val startPosition = when {
            item.mediaType == MediaType.LIVE_STREAM && overrideStartPositionMs == null -> 0L
            overrideStartPositionMs != null -> overrideStartPositionMs.coerceAtLeast(0L)
            startFromBeginning -> 0L
            else -> item.playbackPositionMs.coerceAtLeast(0L)
        }
        val mode = preferences.transcodeMode
        val quality = preferences.transcodeQuality
        val codec = preferences.transcodeCodec
        val useTranscode = shouldTranscodeItem(item, mode, quality)
        isTranscodeActiveForCurrentItem = useTranscode
        transcodeBaseOffsetMs = if (useTranscode) startPosition else 0L

        val exoMediaItem = buildExoMediaItem(
            item = item,
            useTranscode = useTranscode,
            startOffsetMs = startPosition,
            mode = mode,
            quality = quality,
            codec = codec
        )
        val ccOn = item.hasSubtitles

        _uiState.update {
            it.copy(
                currentItem = item,
                queue = effectiveQueue,
                currentIndex = targetIndex,
                isBuffering = true,
                positionMs = startPosition,
                durationMs = item.durationMs,
                playbackSpeed = preferences.defaultPlaybackSpeed,
                resizeMode = preferences.playerResizeMode,
                isPlayerExpanded = expandPlayer,
                subtitlesEnabled = ccOn,
                activeChannel = liveChannel,
                transcodeMode = mode,
                transcodeQuality = quality,
                transcodeCodec = codec,
                isTranscoding = useTranscode,
                errorMessage = null
            )
        }

        applySubtitleSelection(ccOn)
        player.setMediaItem(exoMediaItem, if (useTranscode) 0L else startPosition)
        player.playbackParameters = PlaybackParameters(_uiState.value.playbackSpeed)
        player.prepare()
        player.play()

        scope.launch {
            repository.updatePlaybackProgress(
                itemId = item.id,
                positionMs = startPosition,
                durationMs = item.durationMs,
                incrementPlayCount = true,
                watchedDeltaMs = 0L,
                sessionKey = activeSessionId
            )
        }
    }

    fun toggleSubtitles() {
        val current = _uiState.value
        if (!current.hasSubtitles) return
        val next = !current.subtitlesEnabled
        applySubtitleSelection(next)
        _uiState.update { it.copy(subtitlesEnabled = next) }
    }

    fun updateActiveItemSubtitles(updatedItem: MediaItem) {
        val state = _uiState.value
        val updatedQueue = state.queue.map { if (it.id == updatedItem.id) updatedItem else it }
        if (state.currentItem?.id != updatedItem.id) {
            if (updatedQueue != state.queue) {
                _uiState.update { it.copy(queue = updatedQueue) }
            }
            return
        }
        val curPos = effectivePlayerPositionMs()
        val wasPlaying = player.isPlaying
        val ccOn = updatedItem.hasSubtitles
        val useTranscode = shouldTranscodeItem(updatedItem)
        isTranscodeActiveForCurrentItem = useTranscode
        transcodeBaseOffsetMs = if (useTranscode) curPos else 0L
        _uiState.update {
            it.copy(
                currentItem = updatedItem,
                queue = updatedQueue,
                subtitlesEnabled = ccOn,
                isTranscoding = useTranscode,
                positionMs = curPos
            )
        }
        applySubtitleSelection(ccOn)
        player.setMediaItem(
            buildExoMediaItem(updatedItem, useTranscode = useTranscode, startOffsetMs = curPos),
            if (useTranscode) 0L else curPos
        )
        player.prepare()
        if (wasPlaying) {
            player.play()
        }
    }

    fun retryCurrent() {
        val state = _uiState.value
        val item = state.currentItem ?: return
        val resumePos = state.positionMs
        playMedia(
            item = item.copy(playbackPositionMs = resumePos),
            queue = state.queue,
            startFromBeginning = false,
            expandPlayer = state.isPlayerExpanded,
            overrideStartPositionMs = resumePos,
            liveChannel = state.activeChannel
        )
    }

    fun reloadWithTranscodeSettings(
        mode: TranscodeMode = preferences.transcodeMode,
        quality: TranscodeQuality = preferences.transcodeQuality,
        codec: TranscodeCodec = preferences.transcodeCodec
    ) {
        val state = _uiState.value
        val item = state.currentItem
        _uiState.update {
            it.copy(
                transcodeMode = mode,
                transcodeQuality = quality,
                transcodeCodec = codec
            )
        }
        if (item == null || item.mediaType == MediaType.AUDIO || item.sourceType != MediaSourceType.PC_HOST) {
            return
        }
        val curPos = effectivePlayerPositionMs()
        val wasPlaying = player.isPlaying || state.isBuffering || state.errorMessage != null
        val useTranscode = shouldTranscodeItem(item, mode, quality)
        isTranscodeActiveForCurrentItem = useTranscode
        transcodeBaseOffsetMs = if (useTranscode) curPos else 0L
        _uiState.update {
            it.copy(
                isBuffering = true,
                isTranscoding = useTranscode,
                positionMs = curPos,
                errorMessage = null
            )
        }
        player.setMediaItem(
            buildExoMediaItem(
                item = item,
                useTranscode = useTranscode,
                startOffsetMs = curPos,
                mode = mode,
                quality = quality,
                codec = codec
            ),
            if (useTranscode) 0L else curPos
        )
        player.playbackParameters = PlaybackParameters(_uiState.value.playbackSpeed)
        player.prepare()
        if (wasPlaying) {
            player.play()
        }
    }

    fun cycleTranscodePreset(): Pair<TranscodeMode, TranscodeQuality> {
        val presets = listOf(
            TranscodeMode.DIRECT to TranscodeQuality.ORIGINAL,
            TranscodeMode.AUTO_HW to TranscodeQuality.P1080_8M,
            TranscodeMode.AUTO_HW to TranscodeQuality.P720_4M,
            TranscodeMode.AUTO_HW to TranscodeQuality.P480_1_5M
        )
        val curMode = _uiState.value.transcodeMode
        val curQuality = _uiState.value.transcodeQuality
        val idx = when {
            curMode == TranscodeMode.DIRECT && curQuality == TranscodeQuality.ORIGINAL -> 0
            curQuality == TranscodeQuality.P1080_8M || curQuality == TranscodeQuality.ORIGINAL -> 1
            curQuality == TranscodeQuality.P720_4M -> 2
            else -> 3
        }
        val (nextMode, nextQuality) = presets[(idx + 1) % presets.size]
        preferences.transcodeMode = nextMode
        preferences.transcodeQuality = nextQuality
        reloadWithTranscodeSettings(nextMode, nextQuality, preferences.transcodeCodec)
        return nextMode to nextQuality
    }

    fun togglePlayPause() {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                seekTo(0L)
            }
            player.play()
        }
    }

    fun pauseIfPlaying() {
        if (player.isPlaying) {
            player.pause()
        }
    }

    fun seekTo(positionMs: Long) {
        val dur = _uiState.value.durationMs.takeIf { it > 0L }
        val clamped = if (dur != null) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        if (isTranscodeActiveForCurrentItem) {
            val item = _uiState.value.currentItem ?: return
            val wasPlaying = player.isPlaying || player.playbackState != Player.STATE_ENDED
            transcodeBaseOffsetMs = clamped
            _uiState.update { it.copy(positionMs = clamped, isBuffering = true, errorMessage = null) }
            player.setMediaItem(buildExoMediaItem(item, useTranscode = true, startOffsetMs = clamped), 0L)
            player.playbackParameters = PlaybackParameters(_uiState.value.playbackSpeed)
            player.prepare()
            if (wasPlaying) {
                player.play()
            }
            persistCurrentProgress(force = true, collectWatchDelta = wasPlaying)
            return
        }
        player.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
        persistCurrentProgress(force = true, collectWatchDelta = player.isPlaying)
    }

    fun seekBy(deltaMs: Long) {
        val dur = _uiState.value.durationMs.takeIf { it > 0L }
            ?: player.duration.takeIf { it > 0L && it != C.TIME_UNSET }
            ?: Long.MAX_VALUE
        val target = (effectivePlayerPositionMs() + deltaMs).coerceIn(0L, dur)
        seekTo(target)
    }

    fun skipNext() {
        val state = _uiState.value
        val nextIdx = state.currentIndex + 1
        if (nextIdx in state.queue.indices) {
            playMedia(
                item = state.queue[nextIdx],
                queue = state.queue,
                startFromBeginning = state.isLiveChannel,
                expandPlayer = state.isPlayerExpanded,
                overrideStartPositionMs = if (state.isLiveChannel) 0L else null,
                liveChannel = state.activeChannel
            )
        }
    }

    fun skipPrevious() {
        val state = _uiState.value
        if (effectivePlayerPositionMs() > 5_000L) {
            seekTo(0L)
            return
        }
        val prevIdx = state.currentIndex - 1
        if (prevIdx in state.queue.indices) {
            playMedia(
                item = state.queue[prevIdx],
                queue = state.queue,
                startFromBeginning = state.isLiveChannel,
                expandPlayer = state.isPlayerExpanded,
                overrideStartPositionMs = if (state.isLiveChannel) 0L else null,
                liveChannel = state.activeChannel
            )
        } else {
            seekTo(0L)
        }
    }

    fun cyclePlaybackSpeed() {
        val speeds = listOf(1.0f, 1.25f, 1.5f, 2.0f, 0.75f)
        val cur = _uiState.value.playbackSpeed
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - cur) < 0.05f }
        val next = speeds[(idx + 1) % speeds.size]
        setPlaybackSpeed(next)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.5f)
        player.playbackParameters = PlaybackParameters(clamped)
        preferences.defaultPlaybackSpeed = clamped
        _uiState.update { it.copy(playbackSpeed = clamped) }
    }

    fun cycleResizeMode() {
        val modes = PlayerResizeMode.entries
        val next = modes[(_uiState.value.resizeMode.ordinal + 1) % modes.size]
        preferences.playerResizeMode = next
        _uiState.update { it.copy(resizeMode = next) }
    }

    @OptIn(UnstableApi::class)
    fun setNightMode(level: AudioNightModeLevel) {
        drcAudioProcessor.level = level
        preferences.audioNightMode = level
        _uiState.update { it.copy(nightMode = level) }
    }

    fun cycleNightMode(): AudioNightModeLevel {
        val levels = AudioNightModeLevel.entries
        val next = levels[(_uiState.value.nightMode.ordinal + 1) % levels.size]
        setNightMode(next)
        return next
    }

    fun expandPlayer() {
        if (_uiState.value.currentItem != null) {
            _uiState.update { it.copy(isPlayerExpanded = true) }
        }
    }

    fun minimizePlayer() {
        _uiState.update { it.copy(isPlayerExpanded = false) }
    }

    fun stopAndClose() {
        persistCurrentProgress(force = true, collectWatchDelta = player.isPlaying)
        lastWatchSampleAtMs = 0L
        transcodeBaseOffsetMs = 0L
        isTranscodeActiveForCurrentItem = false
        stopTicker()
        player.stop()
        player.clearMediaItems()
        _uiState.update {
            it.copy(
                currentItem = null,
                queue = emptyList(),
                currentIndex = -1,
                isPlaying = false,
                isBuffering = false,
                positionMs = 0L,
                durationMs = 0L,
                isPlayerExpanded = false,
                activeChannel = null,
                isTranscoding = false,
                errorMessage = null
            )
        }
    }

    private fun onMediaEnded() {
        val state = _uiState.value
        val finishedItem = state.currentItem
        val finalDeltaMs = consumeWatchDeltaMs()
        lastWatchSampleAtMs = 0L
        if (finishedItem != null) {
            val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: finishedItem.durationMs
            val sessionKey = activeSessionId
            scope.launch {
                repository.updatePlaybackProgress(
                    itemId = finishedItem.id,
                    positionMs = dur,
                    durationMs = dur,
                    incrementPlayCount = false,
                    watchedDeltaMs = finalDeltaMs,
                    sessionKey = sessionKey
                )
            }
        }
        if (preferences.autoPlayNext && state.hasNext) {
            skipNext()
        } else {
            _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                val pos = effectivePlayerPositionMs()
                val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
                _uiState.update {
                    it.copy(
                        positionMs = pos,
                        durationMs = dur
                    )
                }
                val now = System.currentTimeMillis()
                if (now - lastPersistedAtMs >= 5_000L) {
                    persistCurrentProgress(force = false, collectWatchDelta = true)
                }
                delay(500L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun persistCurrentProgress(force: Boolean, collectWatchDelta: Boolean = false) {
        val item = _uiState.value.currentItem ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastPersistedAtMs < 4_500L) return
        lastPersistedAtMs = now
        val deltaMs = if (collectWatchDelta) consumeWatchDeltaMs() else 0L
        val pos = effectivePlayerPositionMs()
        val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: item.durationMs
        if (pos <= 0L && dur <= 0L && deltaMs <= 0L) return
        val sessionKey = activeSessionId
        scope.launch {
            repository.updatePlaybackProgress(
                itemId = item.id,
                positionMs = pos,
                durationMs = dur,
                incrementPlayCount = false,
                watchedDeltaMs = deltaMs,
                sessionKey = sessionKey
            )
        }
    }

    fun release() {
        persistCurrentProgress(force = true, collectWatchDelta = player.isPlaying)
        lastWatchSampleAtMs = 0L
        stopTicker()
        player.removeListener(playerListener)
        player.release()
        scope.cancel()
    }
}
