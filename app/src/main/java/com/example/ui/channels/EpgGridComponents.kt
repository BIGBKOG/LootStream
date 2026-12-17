package com.example.ui.channels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.model.DvrRecording
import com.example.data.model.DvrRecordingStatus
import com.example.data.model.EpgProgram
import com.example.data.model.IptvChannel
import com.example.data.model.IptvChannelGuideRow
import com.example.data.model.IptvSourceType
import com.example.ui.components.desktopPointerHand
import com.example.ui.components.rememberOptimizedImageRequest
import com.example.ui.components.tvFocusRing
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGold
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPurple
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val SLOT_DURATION_MS = 30L * 60_000L
private const val EPG_WINDOW_SLOTS = 16 // 8 hours per window page
private const val EPG_WINDOW_MS = EPG_WINDOW_SLOTS * SLOT_DURATION_MS
private const val DP_PER_MINUTE = 4.6f

data class EpgGridSegment(
    val key: String,
    val channel: IptvChannel,
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val subtitle: String = "",
    val category: String = "",
    val description: String = "",
    val program: EpgProgram? = null,
    val isLiveNow: Boolean = false,
    val isPlaceholder: Boolean = false
) {
    val durationMinutes: Float
        get() = ((endMs - startMs).coerceAtLeast(60_000L) / 60_000f)

    fun formattedRange(): String {
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        return "${fmt.format(Date(startMs))} – ${fmt.format(Date(endMs))}"
    }
}

private fun floorToHalfHourMs(timeMs: Long): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = timeMs
        val minute = get(Calendar.MINUTE)
        set(Calendar.MINUTE, if (minute < 30) 0 else 30)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

private fun buildEpgTrackSegments(
    row: IptvChannelGuideRow,
    windowStartMs: Long,
    windowEndMs: Long,
    nowMs: Long
): List<EpgGridSegment> {
    val channel = row.channel
    val knownPrograms = (listOfNotNull(row.nowPlaying) + row.upcomingPrograms)
        .distinctBy { it.id }
        .filter { it.endTimeMs > windowStartMs && it.startTimeMs < windowEndMs }
        .sortedBy { it.startTimeMs }

    val result = mutableListOf<EpgGridSegment>()

    if (knownPrograms.isEmpty()) {
        // Structured 30-minute time-slot blocks for M3U8 / HDHomeRun channels without XMLTV
        var slotStart = windowStartMs
        var idx = 0
        while (slotStart < windowEndMs) {
            val slotEnd = minOf(slotStart + SLOT_DURATION_MS, windowEndMs)
            val isLive = nowMs in slotStart until slotEnd
            result.add(
                EpgGridSegment(
                    key = "${channel.id}_slot_${slotStart}_$idx",
                    channel = channel,
                    startMs = slotStart,
                    endMs = slotEnd,
                    title = if (isLive) {
                        channel.groupTitle.ifBlank { "Live Stream" }
                    } else {
                        "Broadcast Slot"
                    },
                    subtitle = if (isLive) {
                        "On Air • Watch or Record"
                    } else {
                        "Tap to Schedule DVR"
                    },
                    category = if (channel.sourceType == IptvSourceType.HDHOMERUN) "Tuner" else "Live TV",
                    description = "No XMLTV program data linked for this time slot. You can watch ${channel.name} live now or schedule a DVR timer for this block.",
                    program = null,
                    isLiveNow = isLive,
                    isPlaceholder = true
                )
            )
            slotStart = slotEnd
            idx++
        }
        return result
    }

    var cursor = windowStartMs
    knownPrograms.forEachIndexed { idx, prog ->
        val segStart = maxOf(prog.startTimeMs, cursor)
        val segEnd = minOf(prog.endTimeMs, windowEndMs)
        if (segStart > cursor) {
            // Fill gap before next program with structured 30-min intervals
            var gapCursor = cursor
            var gapIdx = 0
            while (gapCursor < segStart) {
                val gapEnd = minOf(gapCursor + SLOT_DURATION_MS, segStart)
                val isGapLive = nowMs in gapCursor until gapEnd
                result.add(
                    EpgGridSegment(
                        key = "${channel.id}_gap_${idx}_${gapCursor}_$gapIdx",
                        channel = channel,
                        startMs = gapCursor,
                        endMs = gapEnd,
                        title = if (isGapLive) "Live Broadcast" else "Scheduled Programming",
                        subtitle = if (isGapLive) "On Air Now" else "Tap to Schedule DVR",
                        program = null,
                        isLiveNow = isGapLive,
                        isPlaceholder = true
                    )
                )
                gapCursor = gapEnd
                gapIdx++
            }
        }
        if (segEnd > segStart) {
            val isLive = nowMs in prog.startTimeMs until prog.endTimeMs
            result.add(
                EpgGridSegment(
                    key = "${channel.id}_prog_${prog.id}_$segStart",
                    channel = channel,
                    startMs = segStart,
                    endMs = segEnd,
                    title = prog.title,
                    subtitle = prog.subtitle,
                    category = prog.category,
                    description = prog.description,
                    program = prog,
                    isLiveNow = isLive,
                    isPlaceholder = false
                )
            )
            cursor = segEnd
        }
    }

    // Trailing slots after last program
    var tailIdx = 0
    while (cursor < windowEndMs) {
        val tailEnd = minOf(cursor + SLOT_DURATION_MS, windowEndMs)
        val isTailLive = nowMs in cursor until tailEnd
        result.add(
            EpgGridSegment(
                key = "${channel.id}_tail_${cursor}_$tailIdx",
                channel = channel,
                startMs = cursor,
                endMs = tailEnd,
                title = if (isTailLive) "Live Broadcast" else "Broadcast Slot",
                subtitle = if (isTailLive) "On Air Now" else "Tap to Schedule DVR",
                program = null,
                isLiveNow = isTailLive,
                isPlaceholder = true
            )
        )
        cursor = tailEnd
        tailIdx++
    }

    return result
}

@Composable
fun StructuredEpgGridView(
    rows: List<IptvChannelGuideRow>,
    dvrRecordings: List<DvrRecording>,
    activeChannelId: String?,
    onWatchChannel: (IptvChannel, String?) -> Unit,
    onToggleFavorite: (IptvChannel) -> Unit,
    onRecordNow: (IptvChannel, String?) -> Unit,
    onStopRecording: (String) -> Unit,
    onScheduleSlot: (IptvChannel, String, String, Long, Long) -> Unit,
    compact: Boolean = false,
    bottomPadding: Dp = 16.dp,
    onRequestCloseParent: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // Offset in 2-hour increments (max +40h ahead, min -2h)
    var windowOffsetHours by remember { mutableIntStateOf(0) }
    val baseHalfHourMs = remember(nowMs / 60_000L) { floorToHalfHourMs(nowMs) }
    val windowStartMs = remember(baseHalfHourMs, windowOffsetHours) {
        baseHalfHourMs + windowOffsetHours * 3600_000L
    }
    val windowEndMs = windowStartMs + EPG_WINDOW_MS

    val sharedHorizontalScroll = rememberScrollState()
    var inspectedSegment by remember { mutableStateOf<EpgGridSegment?>(null) }

    val timeSlotStarts = remember(windowStartMs) {
        List(EPG_WINDOW_SLOTS) { idx -> windowStartMs + idx * SLOT_DURATION_MS }
    }
    val slotWidthDp = (30f * DP_PER_MINUTE).dp
    val totalTimelineWidthDp = slotWidthDp * EPG_WINDOW_SLOTS
    val nowOffsetMinutes = ((nowMs - windowStartMs).toFloat() / 60_000f)
    val showNowLine = nowMs in windowStartMs..windowEndMs
    val nowOffsetDp = (nowOffsetMinutes.coerceAtLeast(0f) * DP_PER_MINUTE).dp

    val scheduledOrActiveDvrByChannel = remember(dvrRecordings) {
        dvrRecordings
            .filter {
                it.status == DvrRecordingStatus.RECORDING || it.status == DvrRecordingStatus.SCHEDULED
            }
            .groupBy { it.channelId }
    }

    val dayFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("structured_epg_grid")
    ) {
        val channelColWidth: Dp = when {
            maxWidth >= 840.dp -> 156.dp
            compact -> 114.dp
            else -> 124.dp
        }
        val rowHeight: Dp = if (compact) 64.dp else 74.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Time-Window Navigation Toolbar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = NeonCyan.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "${dayFmt.format(Date(windowStartMs))} • ${timeFmt.format(Date(windowStartMs))} – ${timeFmt.format(Date(windowEndMs))}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeonCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = { windowOffsetHours = (windowOffsetHours - 2).coerceAtLeast(-2) },
                        enabled = windowOffsetHours > -2,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .testTag("epg_grid_prev_window_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Earlier time slots",
                            tint = if (windowOffsetHours > -2) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }

                    Surface(
                        onClick = {
                            windowOffsetHours = 0
                            coroutineScope.launch { sharedHorizontalScroll.animateScrollTo(0) }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (windowOffsetHours == 0) NeonCyan.copy(alpha = 0.22f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        border = BorderStroke(
                            1.dp,
                            if (windowOffsetHours == 0) NeonCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("epg_grid_now_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Today,
                                contentDescription = "Jump to current time",
                                tint = NeonCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "NOW",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (windowOffsetHours == 0) NeonCyan else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    IconButton(
                        onClick = { windowOffsetHours = (windowOffsetHours + 2).coerceAtMost(40) },
                        enabled = windowOffsetHours < 40,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .testTag("epg_grid_next_window_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Upcoming time slots",
                            tint = if (windowOffsetHours < 40) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                }
            }

            // Main Grid Frame (Sticky Header + Vertical Channel Rows)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Sticky Time-Slot Ruler Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                    ) {
                        // Top-left corner cell
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .width(channelColWidth)
                                .fillMaxHeight()
                                .padding(horizontal = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFEF4444))
                                )
                                Text(
                                    text = timeFmt.format(Date(nowMs)),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }

                        // Vertical separator between channel column & time ruler
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        )

                        // Synchronized Horizontal Time Slot Headers
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .horizontalScroll(sharedHorizontalScroll)
                        ) {
                            Row(modifier = Modifier.width(totalTimelineWidthDp)) {
                                timeSlotStarts.forEachIndexed { idx, slotMs ->
                                    val isCurrentSlot = nowMs in slotMs until (slotMs + SLOT_DURATION_MS)
                                    Box(
                                        contentAlignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .width(slotWidthDp)
                                            .fillMaxHeight()
                                            .background(
                                                if (isCurrentSlot) NeonCyan.copy(alpha = 0.14f)
                                                else Color.Transparent
                                            )
                                    ) {
                                        // Left slot grid divider
                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .fillMaxHeight()
                                                .align(Alignment.CenterStart)
                                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            modifier = Modifier.padding(horizontal = 10.dp)
                                        ) {
                                            Text(
                                                text = timeFmt.format(Date(slotMs)),
                                                fontSize = 11.sp,
                                                fontWeight = if (isCurrentSlot || idx % 2 == 0) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                color = if (isCurrentSlot) NeonCyan else MaterialTheme.colorScheme.onSurface
                                            )
                                            if (isCurrentSlot) {
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = Color(0xFFEF4444)
                                                ) {
                                                    Text(
                                                        text = "LIVE",
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Black,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (showNowLine) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = nowOffsetDp)
                                        .width(2.dp)
                                        .fillMaxHeight()
                                        .background(Color(0xFFEF4444))
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))

                    // Vertical Channel Rows
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = bottomPadding),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("epg_grid_rows_list")
                    ) {
                        items(rows, key = { "epg_row_${it.channel.id}" }) { row ->
                            val ch = row.channel
                            val isTuned = ch.id == activeChannelId
                            val isHdhr = ch.sourceType == IptvSourceType.HDHOMERUN
                            val accent = if (isHdhr) NeonGreen else NeonCyan
                            val channelDvrs = scheduledOrActiveDvrByChannel[ch.id].orEmpty()
                            val segments = remember(row, windowStartMs, windowEndMs, nowMs / 30_000L) {
                                buildEpgTrackSegments(
                                    row = row,
                                    windowStartMs = windowStartMs,
                                    windowEndMs = windowEndMs,
                                    nowMs = nowMs
                                )
                            }

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(rowHeight)
                                ) {
                                    // Pinned Channel Column Cell
                                    EpgChannelHeaderCell(
                                        channel = ch,
                                        isTuned = isTuned,
                                        isRecording = row.activeRecording != null,
                                        accent = accent,
                                        width = channelColWidth,
                                        onClick = {
                                            onWatchChannel(ch, row.nowPlaying?.title)
                                            onRequestCloseParent?.invoke()
                                        }
                                    )

                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                    )

                                    // Synchronized Horizontal Timeline Cells
                                    EpgChannelTimelineTrack(
                                        segments = segments,
                                        channelDvrs = channelDvrs,
                                        accent = accent,
                                        totalWidth = totalTimelineWidthDp,
                                        sharedScroll = sharedHorizontalScroll,
                                        showNowLine = showNowLine,
                                        nowOffsetDp = nowOffsetDp,
                                        nowMs = nowMs,
                                        onSelectSegment = { seg -> inspectedSegment = seg },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }

                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    inspectedSegment?.let { seg ->
        val matchingRow = rows.firstOrNull { it.channel.id == seg.channel.id }
        val activeRec = matchingRow?.activeRecording
        EpgProgramDetailDialog(
            segment = seg,
            activeRecording = activeRec,
            onDismiss = { inspectedSegment = null },
            onWatchNow = {
                val ch = seg.channel
                val liveTitle = matchingRow?.nowPlaying?.title ?: seg.title
                onWatchChannel(ch, liveTitle)
                inspectedSegment = null
                onRequestCloseParent?.invoke()
            },
            onRecordNow = {
                onRecordNow(seg.channel, seg.title)
                inspectedSegment = null
            },
            onStopRecording = { recId ->
                onStopRecording(recId)
                inspectedSegment = null
            },
            onScheduleSlot = {
                onScheduleSlot(
                    seg.channel,
                    seg.title,
                    seg.subtitle,
                    seg.startMs,
                    seg.endMs
                )
                inspectedSegment = null
            },
            onToggleFavorite = { onToggleFavorite(seg.channel) }
        )
    }
}

@Composable
private fun EpgChannelHeaderCell(
    channel: IptvChannel,
    isTuned: Boolean,
    isRecording: Boolean,
    accent: Color,
    width: Dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(
                if (isTuned) accent.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
            )
            .tvFocusRing(interaction, shape = RoundedCornerShape(4.dp), focusColor = accent)
            .desktopPointerHand()
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("epg_channel_cell_${channel.id}")
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            val logoReq = rememberOptimizedImageRequest(channel.logoUrl, widthPx = 96, heightPx = 96)
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                )
            } else {
                Icon(
                    imageVector = if (channel.sourceType == IptvSourceType.HDHOMERUN) Icons.Default.Router else Icons.Default.LiveTv,
                    contentDescription = channel.name,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = channel.displayNumber,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = accent,
                    maxLines = 1
                )
                if (isRecording) {
                    AnimatedDvrRecordingBeacon(dotSize = 6.dp)
                }
                if (isTuned) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = accent
                    ) {
                        Text(
                            text = "ON",
                            fontSize = 7.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF040812),
                            modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = channel.name,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                lineHeight = 13.sp,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EpgChannelTimelineTrack(
    segments: List<EpgGridSegment>,
    channelDvrs: List<DvrRecording>,
    accent: Color,
    totalWidth: Dp,
    sharedScroll: ScrollState,
    showNowLine: Boolean,
    nowOffsetDp: Dp,
    nowMs: Long,
    onSelectSegment: (EpgGridSegment) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .horizontalScroll(sharedScroll)
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = totalWidth)
                .fillMaxHeight()
        ) {
            segments.forEach { seg ->
                val segWidth = (seg.durationMinutes * DP_PER_MINUTE).dp.coerceAtLeast(20.dp)
                val matchingDvr = channelDvrs.firstOrNull { dvr ->
                    dvr.endTimeMs > seg.startMs && dvr.startTimeMs < seg.endMs
                }
                EpgProgramSlotCell(
                    segment = seg,
                    dvrRecording = matchingDvr,
                    accent = accent,
                    nowMs = nowMs,
                    onClick = { onSelectSegment(seg) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .width(segWidth)
                        .fillMaxHeight()
                )
            }
        }

        if (showNowLine) {
            Box(
                modifier = Modifier
                    .offset(x = nowOffsetDp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(Color(0xFFEF4444).copy(alpha = 0.85f))
            )
        }
    }
}

@Composable
private fun EpgProgramSlotCell(
    segment: EpgGridSegment,
    dvrRecording: DvrRecording?,
    accent: Color,
    nowMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val bgColor = when {
        segment.isLiveNow -> accent.copy(alpha = 0.14f)
        !segment.isPlaceholder -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f)
    }
    val borderColor = when {
        dvrRecording?.status == DvrRecordingStatus.RECORDING -> Color(0xFFEF4444)
        segment.isLiveNow -> accent.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    }

    Box(
        modifier = modifier
            .padding(horizontal = 2.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .tvFocusRing(interaction, shape = RoundedCornerShape(10.dp), focusColor = accent)
            .desktopPointerHand()
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .testTag("epg_slot_cell_${segment.key}")
    ) {
        Surface(
            color = Color.Transparent,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(if (segment.isLiveNow) 1.5.dp else 1.dp, borderColor),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = segment.title,
                        fontSize = 11.sp,
                        fontWeight = if (segment.isLiveNow || !segment.isPlaceholder) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (segment.isPlaceholder && !segment.isLiveNow) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (dvrRecording != null) {
                        val isActivelyRecording = dvrRecording.status == DvrRecordingStatus.RECORDING
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (isActivelyRecording) Color(0xFFEF4444) else NeonGold
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                if (isActivelyRecording) {
                                    AnimatedDvrRecordingBeacon(
                                        dotSize = 4.dp,
                                        color = Color.White
                                    )
                                }
                                Text(
                                    text = if (isActivelyRecording) "REC" else "DVR",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isActivelyRecording) Color.White else Color(0xFF040812)
                                )
                            }
                        }
                    }
                }

                val subLabel = buildString {
                    append(segment.formattedRange())
                    val extra = segment.subtitle.takeIf { it.isNotBlank() }
                        ?: segment.category.takeIf { it.isNotBlank() }
                    if (extra != null) {
                        append(" • ")
                        append(extra)
                    }
                }
                Text(
                    text = subLabel,
                    fontSize = 9.sp,
                    color = if (segment.isLiveNow) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (segment.isLiveNow) {
                    val progFraction = segment.program?.progressFraction(nowMs)
                        ?: (((nowMs - segment.startMs).toFloat() / (segment.endMs - segment.startMs).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f))
                    LinearProgressIndicator(
                        progress = { progFraction },
                        color = accent,
                        trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun EpgProgramDetailDialog(
    segment: EpgGridSegment,
    activeRecording: DvrRecording?,
    onDismiss: () -> Unit,
    onWatchNow: () -> Unit,
    onRecordNow: () -> Unit,
    onStopRecording: (String) -> Unit,
    onScheduleSlot: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val ch = segment.channel
    val isHdhr = ch.sourceType == IptvSourceType.HDHOMERUN
    val accent = if (isHdhr) NeonGreen else NeonCyan

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 500.dp)
                .testTag("epg_program_detail_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accent.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = "CH ${ch.displayNumber}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = ch.name,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = if (ch.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = "Favorite channel",
                                tint = if (ch.isFavorite) NeonGold else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("epg_detail_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close program details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (segment.isLiveNow) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFFEF4444)
                            ) {
                                Text(
                                    text = "ON AIR NOW",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (segment.category.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = NeonPurple.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = segment.category,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonPurple,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = segment.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (segment.subtitle.isNotBlank()) {
                        Text(
                            text = segment.subtitle,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = accent
                        )
                    }

                    Text(
                        text = "${segment.formattedRange()} • ${segment.durationMinutes.toInt()} min",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (segment.description.isNotBlank()) {
                    Text(
                        text = segment.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onWatchNow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color(0xFF040812)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("epg_detail_watch_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Watch Live", fontWeight = FontWeight.ExtraBold)
                    }

                    if (activeRecording != null) {
                        Button(
                            onClick = { onStopRecording(activeRecording.id) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFDC2626),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("epg_detail_stop_rec_btn")
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop REC", fontWeight = FontWeight.Bold)
                        }
                    } else if (segment.isLiveNow) {
                        OutlinedButton(
                            onClick = onRecordNow,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.7f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("epg_detail_record_now_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.FiberManualRecord,
                                contentDescription = "Record now",
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Record", fontWeight = FontWeight.Bold, color = Color(0xFFFCA5A5))
                        }
                    }
                }

                if (!segment.isLiveNow) {
                    OutlinedButton(
                        onClick = onScheduleSlot,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonGold.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("epg_detail_schedule_dvr_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Schedule DVR for time slot",
                            tint = NeonGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Schedule DVR for ${segment.formattedRange()}",
                            fontWeight = FontWeight.Bold,
                            color = NeonGold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
