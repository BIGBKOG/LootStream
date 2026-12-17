package com.example.player

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionOff
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import com.example.data.model.DvrRecording
import com.example.data.model.HostConnectionHealth
import com.example.data.model.IptvChannel
import com.example.data.model.IptvChannelGuideRow
import com.example.data.model.IptvSourceType
import com.example.data.model.MediaType
import com.example.data.model.PlayerResizeMode
import com.example.data.model.formatPlayerTimestamp
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.i18n.localizedLabel
import com.example.i18n.localizedShortLabel
import com.example.ui.channels.AnimatedDvrRecordingBeacon
import com.example.ui.channels.AnimatedDvrRecordingPill
import com.example.ui.channels.StructuredEpgGridView
import com.example.ui.components.ConnectionQualityPill
import com.example.ui.components.tvFocusRing
import com.example.ui.density.LocalScreenDensityInfo
import com.example.ui.theme.NeonCyan
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun LootStreamPlayerOverlay(
    state: PlaybackUiState,
    player: ExoPlayer,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleResizeMode: () -> Unit,
    onCycleNightMode: () -> Unit = {},
    onCycleTranscodePreset: () -> Unit = {},
    onSwitchToHardwareTranscode: () -> Unit = {},
    onRetry: () -> Unit,
    onToggleSubtitles: () -> Unit = {},
    onOpenCreateSubtitles: () -> Unit = {},
    onChannelUp: () -> Unit = {},
    onChannelDown: () -> Unit = {},
    connectionHealth: HostConnectionHealth? = null,
    onRefreshConnectionHealth: () -> Unit = {},
    canRecordLiveChannel: Boolean = false,
    isRecordingLiveChannel: Boolean = false,
    onToggleRecordLiveChannel: () -> Unit = {},
    iptvGuideRows: List<IptvChannelGuideRow> = emptyList(),
    dvrRecordings: List<DvrRecording> = emptyList(),
    activeIptvChannelId: String? = null,
    onTuneIptvChannel: (IptvChannel, String?) -> Unit = { _, _ -> },
    onToggleIptvFavorite: (IptvChannel) -> Unit = {},
    onRecordIptvNow: (IptvChannel, String?) -> Unit = { _, _ -> },
    onScheduleDvr: (IptvChannel, String, String, Long, Long) -> Unit = { _, _, _, _, _ -> },
    onStopDvr: (String) -> Unit = {},
    onOpenFullTvGuide: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val item = state.currentItem ?: return
    val strings = LocalAppStrings.current
    val language = LocalAppLanguage.current

    val isTelevision = LocalScreenDensityInfo.current.isTelevision
    var controlsVisible by remember { mutableStateOf(true) }
    var isEpgOverlayOpen by remember { mutableStateOf(false) }
    var selectedEpgGroup by remember { mutableStateOf("ALL") }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var pointerActivityTick by remember { mutableStateOf(0L) }
    var isOuterFocused by remember { mutableStateOf(false) }
    val playerFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }

    val showEpgGuideButton = state.isLiveChannel ||
        item.mediaType == MediaType.LIVE_STREAM ||
        iptvGuideRows.isNotEmpty()

    val effectiveEpgRows = remember(iptvGuideRows, item, state.activeChannel, activeIptvChannelId) {
        if (iptvGuideRows.isNotEmpty()) {
            iptvGuideRows
        } else if (item.mediaType == MediaType.LIVE_STREAM || state.isLiveChannel) {
            listOf(
                IptvChannelGuideRow(
                    channel = IptvChannel(
                        id = activeIptvChannelId ?: item.id,
                        sourceId = "player_stream",
                        channelNumber = state.activeChannel?.channelNumber?.toString() ?: "1",
                        name = state.activeChannel?.channelName ?: item.title,
                        streamUrl = item.streamUrl,
                        logoUrl = item.effectiveThumbnail,
                        groupTitle = if (item.streamUrl.contains(".m3u8", ignoreCase = true)) "HLS M3U8" else "Live Stream",
                        isHd = item.codecBadge.contains("HD", ignoreCase = true)
                    )
                )
            )
        } else {
            emptyList()
        }
    }

    val epgGroupChoices = remember(effectiveEpgRows) {
        val groups = effectiveEpgRows.map { it.channel.groupTitle.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        val hasHdhr = effectiveEpgRows.any { it.channel.sourceType == IptvSourceType.HDHOMERUN }
        buildList {
            add("ALL")
            add("FAVORITES")
            if (hasHdhr) add("HDHOMERUN")
            addAll(groups)
        }
    }

    val filteredEpgRows = remember(effectiveEpgRows, selectedEpgGroup) {
        when (selectedEpgGroup) {
            "ALL" -> effectiveEpgRows
            "FAVORITES" -> effectiveEpgRows.filter { it.channel.isFavorite }
            "HDHOMERUN" -> effectiveEpgRows.filter { it.channel.sourceType == IptvSourceType.HDHOMERUN }
            else -> effectiveEpgRows.filter { it.channel.groupTitle.equals(selectedEpgGroup, ignoreCase = true) }
        }
    }

    BackHandler(enabled = true) {
        if (isEpgOverlayOpen) {
            isEpgOverlayOpen = false
        } else {
            onMinimize()
        }
    }

    LaunchedEffect(item.id, isTelevision) {
        runCatching {
            if (isTelevision && controlsVisible) {
                playPauseFocusRequester.requestFocus()
            } else {
                playerFocusRequester.requestFocus()
            }
        }
    }

    LaunchedEffect(controlsVisible, state.isPlaying, isScrubbing, pointerActivityTick, isTelevision, isEpgOverlayOpen) {
        if (controlsVisible && state.isPlaying && !isScrubbing && !isEpgOverlayOpen && item.mediaType != MediaType.AUDIO) {
            delay(if (isTelevision) 5_000L else 3_600L)
            controlsVisible = false
            if (isTelevision) {
                runCatching { playerFocusRequester.requestFocus() }
            }
        }
    }

    val aspectRatioMode = when (state.resizeMode) {
        PlayerResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        PlayerResizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        PlayerResizeMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(playerFocusRequester)
            .onFocusChanged { isOuterFocused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val wasControlsVisible = controlsVisible
                controlsVisible = true
                pointerActivityTick++
                when (keyEvent.key) {
                    Key.Spacebar, Key.K, Key.MediaPlayPause -> {
                        onTogglePlayPause()
                        true
                    }
                    Key.MediaPlay -> {
                        if (!state.isPlaying) onTogglePlayPause()
                        true
                    }
                    Key.MediaPause -> {
                        if (state.isPlaying) onTogglePlayPause()
                        true
                    }
                    Key.MediaRewind, Key.J -> {
                        onSeekBy(-10_000L)
                        true
                    }
                    Key.MediaFastForward, Key.L -> {
                        onSeekBy(30_000L)
                        true
                    }
                    Key.MediaNext, Key.N -> {
                        if (state.hasNext) onSkipNext()
                        true
                    }
                    Key.MediaPrevious, Key.P -> {
                        if (state.hasPrevious || state.positionMs > 5_000L) onSkipPrevious()
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!wasControlsVisible || isOuterFocused) {
                            onTogglePlayPause()
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (!isTelevision || !wasControlsVisible || isOuterFocused) {
                            onSeekBy(-10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionRight -> {
                        if (!isTelevision || !wasControlsVisible || isOuterFocused) {
                            onSeekBy(10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (!wasControlsVisible) {
                            true
                        } else {
                            false
                        }
                    }
                    Key.C -> {
                        if (item.supportsSubtitles && item.hasSubtitles) onToggleSubtitles()
                        true
                    }
                    Key.S -> {
                        onCycleSpeed()
                        true
                    }
                    Key.F -> {
                        if (item.mediaType != MediaType.AUDIO) onCycleResizeMode()
                        true
                    }
                    Key.D -> {
                        onCycleNightMode()
                        true
                    }
                    Key.ChannelUp, Key.PageUp -> {
                        if (state.isLiveChannel) {
                            onChannelUp()
                            true
                        } else false
                    }
                    Key.ChannelDown, Key.PageDown -> {
                        if (state.isLiveChannel) {
                            onChannelDown()
                            true
                        } else false
                    }
                    Key.G -> {
                        if (showEpgGuideButton) {
                            isEpgOverlayOpen = !isEpgOverlayOpen
                            true
                        } else false
                    }
                    Key.Escape -> {
                        if (isEpgOverlayOpen) {
                            isEpgOverlayOpen = false
                        } else {
                            onMinimize()
                        }
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Move || event.type == PointerEventType.Enter) {
                            controlsVisible = true
                            pointerActivityTick++
                        }
                    }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                controlsVisible = !controlsVisible
            }
            .testTag("lootstream_player_overlay")
    ) {
        if (item.mediaType != MediaType.AUDIO) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        this.player = player
                        this.resizeMode = aspectRatioMode
                    }
                },
                update = { view ->
                    if (view.player !== player) {
                        view.player = player
                    }
                    if (view.resizeMode != aspectRatioMode) {
                        view.resizeMode = aspectRatioMode
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceContainerLowest,
                                MaterialTheme.colorScheme.background,
                                Color.Black
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        tonalElevation = 8.dp,
                        modifier = Modifier.size(220.dp)
                    ) {
                        if (item.effectiveThumbnail.isNotBlank()) {
                            AsyncImage(
                                model = item.effectiveThumbnail,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = item.title,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(84.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (state.isBuffering && state.errorMessage == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(52.dp)
            )
        }

        if (state.errorMessage != null) {
            Surface(
                color = Color(0xDD111827),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(20.dp)
                ) {
                    Text(
                        text = state.errorMessage,
                        color = Color(0xFFFCA5A5),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.testTag("player_retry_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.playerErrorRetry, fontWeight = FontWeight.Bold)
                    }
                    if (state.isTranscodeEligible && !state.isTranscoding) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onSwitchToHardwareTranscode,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1F2937),
                                contentColor = Color.White
                            ),
                            modifier = Modifier.testTag("player_fallback_transcode_button")
                        ) {
                            Icon(Icons.Filled.HighQuality, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Try GPU Transcode (720p)", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible || item.mediaType == MediaType.AUDIO || state.errorMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xBF050810),
                                Color(0x22050810),
                                Color(0x22050810),
                                Color(0xD9050810)
                            )
                        )
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // Top Bar
                val minInteraction = remember { MutableInteractionSource() }
                val qualityInteraction = remember { MutableInteractionSource() }
                val speedInteraction = remember { MutableInteractionSource() }
                val nightModeInteraction = remember { MutableInteractionSource() }
                val aspectInteraction = remember { MutableInteractionSource() }
                val ccToggleInteraction = remember { MutableInteractionSource() }
                val ccEditInteraction = remember { MutableInteractionSource() }
                val ccCreateInteraction = remember { MutableInteractionSource() }
                val closeInteraction = remember { MutableInteractionSource() }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                ) {
                    IconButton(
                        onClick = onMinimize,
                        interactionSource = minInteraction,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0x66000000))
                            .tvFocusRing(minInteraction, shape = CircleShape, focusedScale = 1.1f)
                            .testTag("player_minimize_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Minimize player",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        val ch = state.activeChannel
                        if (ch != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFEF4444)
                                ) {
                                    Text(
                                        text = "LIVE • CH ${ch.channelNumber}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = ch.channelName,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isRecordingLiveChannel) {
                                    AnimatedDvrRecordingPill(
                                        label = "REC",
                                        containerColor = Color(0xCCDC2626),
                                        borderColor = Color(0xFFFCA5A5),
                                        beaconColor = Color.White,
                                        testTagName = "player_recording_hud_pill"
                                    )
                                }
                            }
                        } else if (isRecordingLiveChannel) {
                            AnimatedDvrRecordingPill(
                                label = "REC",
                                containerColor = Color(0xCCDC2626),
                                borderColor = Color(0xFFFCA5A5),
                                beaconColor = Color.White,
                                testTagName = "player_recording_hud_pill"
                            )
                        }
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val transcodeLabel = if (state.isTranscoding) {
                            "GPU ${state.transcodeMode.shortLabel} ${state.transcodeQuality.shortLabel}"
                        } else null
                        val drcLabel = if (state.nightMode.isEnabled) {
                            state.nightMode.localizedLabel(language)
                        } else null
                        val metaLine = listOfNotNull(
                            item.subtitle.takeIf { it.isNotBlank() },
                            item.codecBadge.takeIf { it.isNotBlank() },
                            transcodeLabel,
                            drcLabel
                        ).joinToString(" • ")
                        if (metaLine.isNotBlank()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (state.isLiveChannel) {
                        val chDownInteraction = remember { MutableInteractionSource() }
                        val chUpInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x88111827),
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusRing(chDownInteraction, shape = RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = chDownInteraction,
                                    indication = null,
                                    onClick = onChannelDown
                                )
                                .testTag("player_ch_down_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = "Previous channel",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "CH-",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x88111827),
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusRing(chUpInteraction, shape = RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = chUpInteraction,
                                    indication = null,
                                    onClick = onChannelUp
                                )
                                .testTag("player_ch_up_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowUp,
                                    contentDescription = "Next channel",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "CH+",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    if (showEpgGuideButton) {
                        val epgInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isEpgOverlayOpen) NeonCyan.copy(alpha = 0.28f) else Color(0x88111827),
                            border = if (isEpgOverlayOpen) BorderStroke(1.dp, NeonCyan) else null,
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusRing(epgInteraction, shape = RoundedCornerShape(12.dp), focusColor = NeonCyan)
                                .clickable(
                                    interactionSource = epgInteraction,
                                    indication = null,
                                    onClick = { isEpgOverlayOpen = !isEpgOverlayOpen }
                                )
                                .testTag("player_epg_guide_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CalendarViewWeek,
                                    contentDescription = "Open EPG Program Guide",
                                    tint = NeonCyan,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "EPG",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = Color.White
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    if (canRecordLiveChannel) {
                        val recInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isRecordingLiveChannel) Color(0xDDDC2626) else Color(0x88111827),
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusRing(recInteraction, shape = RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = recInteraction,
                                    indication = null,
                                    onClick = onToggleRecordLiveChannel
                                )
                                .testTag("player_dvr_record_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                if (isRecordingLiveChannel) {
                                    AnimatedDvrRecordingBeacon(
                                        dotSize = 7.dp,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.FiberManualRecord,
                                        contentDescription = "Record live channel",
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(
                                    text = if (isRecordingLiveChannel) "STOP REC" else "REC",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = Color.White
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    if (!item.serverId.isNullOrBlank()) {
                        ConnectionQualityPill(
                            health = connectionHealth,
                            onClick = onRefreshConnectionHealth,
                            compactForPlayer = true,
                            testTagName = "player_connection_quality_pill"
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    if (state.isTranscodeEligible) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (state.isTranscoding) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            } else {
                                Color(0x88111827)
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusRing(qualityInteraction, shape = RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = qualityInteraction,
                                    indication = null,
                                    onClick = onCycleTranscodePreset
                                )
                                .testTag("player_quality_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.HighQuality,
                                    contentDescription = "Cycle transcode quality",
                                    tint = if (state.isTranscoding) MaterialTheme.colorScheme.primary else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (state.isTranscoding) {
                                        "GPU ${state.transcodeQuality.shortLabel}"
                                    } else {
                                        "Direct"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x88111827),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusRing(speedInteraction, shape = RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = speedInteraction,
                                indication = null,
                                onClick = onCycleSpeed
                            )
                            .testTag("player_speed_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Speed,
                                contentDescription = strings.playerSpeed,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${state.playbackSpeed}x",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    val drcActive = state.nightMode.isEnabled
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (drcActive) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        } else {
                            Color(0x88111827)
                        },
                        border = if (drcActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)) else null,
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusRing(nightModeInteraction, shape = RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = nightModeInteraction,
                                indication = null,
                                onClick = onCycleNightMode
                            )
                            .testTag("player_night_mode_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = if (drcActive) Icons.Filled.NightsStay else Icons.Filled.GraphicEq,
                                contentDescription = "Toggle Night Mode DRC audio compression",
                                tint = if (drcActive) MaterialTheme.colorScheme.primary else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = state.nightMode.localizedShortLabel(language),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }

                    if (item.mediaType != MediaType.AUDIO) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x88111827),
                            modifier = Modifier
                                .height(48.dp)
                                .tvFocusRing(aspectInteraction, shape = RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = aspectInteraction,
                                    indication = null,
                                    onClick = onCycleResizeMode
                                )
                                .testTag("player_aspect_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AspectRatio,
                                    contentDescription = state.resizeMode.localizedLabel(language),
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = state.resizeMode.localizedLabel(language),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    }

                    if (item.supportsSubtitles) {
                        Spacer(modifier = Modifier.width(8.dp))
                        if (item.hasSubtitles) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (state.subtitlesEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color(0x88111827),
                                modifier = Modifier
                                    .height(48.dp)
                                    .tvFocusRing(ccToggleInteraction, shape = RoundedCornerShape(12.dp))
                                    .clickable(
                                        interactionSource = ccToggleInteraction,
                                        indication = null,
                                        onClick = onToggleSubtitles
                                    )
                                    .testTag("player_toggle_subtitles_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (state.subtitlesEnabled) Icons.Filled.ClosedCaption else Icons.Filled.ClosedCaptionOff,
                                        contentDescription = "Toggle subtitles",
                                        tint = if (state.subtitlesEnabled) MaterialTheme.colorScheme.primary else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (state.subtitlesEnabled) "CC ON" else "CC OFF",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = onOpenCreateSubtitles,
                                interactionSource = ccEditInteraction,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x66000000))
                                    .tvFocusRing(ccEditInteraction, shape = CircleShape, focusedScale = 1.1f)
                                    .testTag("player_edit_subtitles_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = strings.actionManageSubtitles,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0x88111827),
                                modifier = Modifier
                                    .height(48.dp)
                                    .tvFocusRing(ccCreateInteraction, shape = RoundedCornerShape(12.dp))
                                    .clickable(
                                        interactionSource = ccCreateInteraction,
                                        indication = null,
                                        onClick = onOpenCreateSubtitles
                                    )
                                    .testTag("player_create_subtitles_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ClosedCaptionOff,
                                        contentDescription = strings.actionCreateSubtitles,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "+ CC",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = onClose,
                        interactionSource = closeInteraction,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0x66000000))
                            .tvFocusRing(closeInteraction, shape = CircleShape, focusedScale = 1.1f)
                            .testTag("player_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close player",
                            tint = Color.White
                        )
                    }
                }

                // Center Transport Controls
                if (state.errorMessage == null) {
                    val prevInteraction = remember { MutableInteractionSource() }
                    val rewindInteraction = remember { MutableInteractionSource() }
                    val playPauseInteraction = remember { MutableInteractionSource() }
                    val forwardInteraction = remember { MutableInteractionSource() }
                    val nextInteraction = remember { MutableInteractionSource() }

                    LaunchedEffect(controlsVisible, isTelevision) {
                        if (controlsVisible && isTelevision) {
                            delay(60L)
                            runCatching { playPauseFocusRequester.requestFocus() }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        IconButton(
                            onClick = onSkipPrevious,
                            enabled = state.hasPrevious || state.positionMs > 5_000L,
                            interactionSource = prevInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .tvFocusRing(prevInteraction, shape = CircleShape, focusedScale = 1.12f)
                                .testTag("player_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = "Previous",
                                tint = if (state.hasPrevious || state.positionMs > 5_000L) Color.White else Color.White.copy(alpha = 0.38f),
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        IconButton(
                            onClick = { onSeekBy(-10_000L) },
                            interactionSource = rewindInteraction,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .tvFocusRing(rewindInteraction, shape = CircleShape, focusedScale = 1.12f)
                                .testTag("player_rewind_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Replay10,
                                contentDescription = "Rewind 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(72.dp)
                                .focusRequester(playPauseFocusRequester)
                                .tvFocusRing(
                                    interactionSource = playPauseInteraction,
                                    shape = CircleShape,
                                    focusColor = Color.White,
                                    focusedScale = 1.12f,
                                    borderWidth = 3.dp
                                )
                                .clickable(
                                    interactionSource = playPauseInteraction,
                                    indication = null,
                                    onClick = onTogglePlayPause
                                )
                                .testTag("player_play_pause_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = { onSeekBy(30_000L) },
                            interactionSource = forwardInteraction,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .tvFocusRing(forwardInteraction, shape = CircleShape, focusedScale = 1.12f)
                                .testTag("player_forward_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Forward30,
                                contentDescription = "Forward 30 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        IconButton(
                            onClick = onSkipNext,
                            enabled = state.hasNext,
                            interactionSource = nextInteraction,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .tvFocusRing(nextInteraction, shape = CircleShape, focusedScale = 1.12f)
                                .testTag("player_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = strings.playerUpNext,
                                tint = if (state.hasNext) Color.White else Color.White.copy(alpha = 0.38f),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                // Bottom Scrubber & Timestamps
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 960.dp)
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                ) {
                    val displayFraction = if (isScrubbing) scrubFraction else state.progressFraction
                    val displayPositionMs = if (isScrubbing && state.durationMs > 0L) {
                        (scrubFraction * state.durationMs).toLong()
                    } else {
                        state.positionMs
                    }

                    Slider(
                        value = displayFraction,
                        onValueChange = { frac ->
                            isScrubbing = true
                            scrubFraction = frac
                        },
                        onValueChangeFinished = {
                            if (state.durationMs > 0L) {
                                onSeekTo((scrubFraction * state.durationMs).toLong())
                            }
                            isScrubbing = false
                        },
                        enabled = state.durationMs > 0L,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_scrubber")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatPlayerTimestamp(displayPositionMs),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                        if (state.hasNext) {
                            val nextTitle = state.queue[state.currentIndex + 1].title
                            Text(
                                text = "${strings.playerUpNext}: $nextTitle",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                        Text(
                            text = if (state.durationMs > 0L) formatPlayerTimestamp(state.durationMs) else "--:--",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        // In-Player Structured EPG Time-Slot Grid Drawer Overlay
        AnimatedVisibility(
            visible = isEpgOverlayOpen && showEpgGuideButton,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("player_epg_grid_overlay")
            ) {
                val sheetMaxHeight = (maxHeight * 0.68f).coerceIn(300.dp, 540.dp)
                Surface(
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    color = Color(0xF0070B14),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 280.dp, max = sheetMaxHeight)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CalendarViewWeek,
                                    contentDescription = null,
                                    tint = NeonCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = "Program Guide & Time Slots",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${filteredEpgRows.size} ${if (filteredEpgRows.size == 1) "channel" else "channels"} • Tap any slot to watch or schedule DVR",
                                        fontSize = 11.sp,
                                        color = NeonCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        isEpgOverlayOpen = false
                                        onMinimize()
                                        onOpenFullTvGuide()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("player_epg_open_hub_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LiveTv,
                                        contentDescription = null,
                                        tint = NeonCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Full Guide", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }

                                IconButton(
                                    onClick = { isEpgOverlayOpen = false },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x55FFFFFF))
                                        .testTag("player_epg_close_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Close EPG Guide",
                                        tint = Color.White
                                    )
                                }
                            }
                        }

                        if (epgGroupChoices.size > 2) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(epgGroupChoices, key = { "player_epg_grp_$it" }) { grp ->
                                    val label = when (grp) {
                                        "ALL" -> "All (${effectiveEpgRows.size})"
                                        "FAVORITES" -> "Favorites"
                                        "HDHOMERUN" -> "HDHomeRun"
                                        else -> grp
                                    }
                                    FilterChip(
                                        selected = selectedEpgGroup == grp,
                                        onClick = { selectedEpgGroup = grp },
                                        label = {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (selectedEpgGroup == grp) FontWeight.Bold else FontWeight.Medium
                                            )
                                        },
                                        modifier = Modifier.testTag("player_epg_group_${grp.lowercase()}")
                                    )
                                }
                            }
                        }

                        StructuredEpgGridView(
                            rows = filteredEpgRows,
                            dvrRecordings = dvrRecordings,
                            activeChannelId = activeIptvChannelId ?: state.activeChannel?.channelId,
                            onWatchChannel = { ch, liveTitle ->
                                if (ch.hasPlayableStream) {
                                    onTuneIptvChannel(ch, liveTitle)
                                }
                            },
                            onToggleFavorite = onToggleIptvFavorite,
                            onRecordNow = onRecordIptvNow,
                            onStopRecording = onStopDvr,
                            onScheduleSlot = onScheduleDvr,
                            compact = true,
                            onRequestCloseParent = { isEpgOverlayOpen = false },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
            }
        }
    }
}
