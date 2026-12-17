package com.example.ui.channels

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.example.ui.components.rememberOptimizedImageRequest
import com.example.ui.components.tvFocusRing
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGold
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPurple
import com.example.util.LocalLowEndOptimization

@Composable
fun AnimatedDvrRecordingBeacon(
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp,
    color: Color = Color(0xFFEF4444)
) {
    val lowEnd = LocalLowEndOptimization.current
    val haloSize = dotSize * 1.9f

    if (lowEnd) {
        Box(
            modifier = modifier.size(haloSize),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(color)
            )
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "dvr_rec_beacon")
    val coreScale by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dvr_rec_core_scale"
    )
    val ringScale by transition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dvr_rec_ring_scale"
    )
    val ringAlpha by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dvr_rec_ring_alpha"
    )

    Box(
        modifier = modifier.size(haloSize),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer {
                    scaleX = ringScale
                    scaleY = ringScale
                    alpha = ringAlpha
                }
                .border(width = 1.5.dp, color = color, shape = CircleShape)
        )
        Box(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer {
                    scaleX = coreScale
                    scaleY = coreScale
                }
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
fun AnimatedDvrRecordingPill(
    label: String = "REC",
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xCC991B1B),
    borderColor: Color = Color(0xFFEF4444),
    beaconColor: Color = Color(0xFFFCA5A5),
    textColor: Color = Color.White,
    testTagName: String = "dvr_recording_pill"
) {
    val content: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            AnimatedDvrRecordingBeacon(
                dotSize = 7.dp,
                color = beaconColor
            )
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = textColor,
                maxLines = 1
            )
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(999.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor.copy(alpha = 0.85f)),
            modifier = modifier
                .minimumInteractiveComponentSize()
                .testTag(testTagName)
        ) {
            content()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor.copy(alpha = 0.85f)),
            modifier = modifier.testTag(testTagName)
        ) {
            content()
        }
    }
}

@Composable
fun IptvChannelEpgCard(
    row: IptvChannelGuideRow,
    isCurrentlyTuned: Boolean,
    onWatch: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRecordNow: () -> Unit,
    onStopRecording: (String) -> Unit,
    onScheduleProgram: (EpgProgram?) -> Unit,
    modifier: Modifier = Modifier
) {
    val ch = row.channel
    val nowProg = row.nowPlaying
    val activeRec = row.activeRecording
    val isHdhr = ch.sourceType == IptvSourceType.HDHOMERUN
    val accent = if (isHdhr) NeonGreen else NeonCyan
    val watchInteraction = remember { MutableInteractionSource() }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("iptv_channel_card_${ch.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrentlyTuned) accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (activeRec != null || isCurrentlyTuned) 1.5.dp else 1.dp,
            color = when {
                activeRec != null -> Color(0xFFEF4444)
                isCurrentlyTuned -> accent
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Channel Logo / Number Tile
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val logoReq = rememberOptimizedImageRequest(ch.logoUrl, widthPx = 128, heightPx = 128)
                    if (logoReq != null) {
                        AsyncImage(
                            model = logoReq,
                            contentDescription = ch.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(6.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isHdhr) Icons.Default.Router else Icons.Default.LiveTv,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accent.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = ch.displayNumber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = ch.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (ch.isHd) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = NeonPurple.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = "HD",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeonPurple,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Text(
                            text = "${ch.groupTitle} • ${if (isHdhr) "HDHomeRun" else if (ch.streamUrl.contains("m3u8", true)) "HLS" else "IPTV"}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (activeRec != null) {
                            AnimatedDvrRecordingPill(
                                label = "REC ${activeRec.formattedSize}",
                                containerColor = Color(0xFFDC2626),
                                borderColor = Color(0xFFFCA5A5),
                                beaconColor = Color.White,
                                testTagName = "iptv_channel_rec_pill_${ch.id}"
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("iptv_fav_${ch.id}")
                ) {
                    Icon(
                        imageVector = if (ch.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = "Favorite channel",
                        tint = if (ch.isFavorite) NeonGold else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Now Playing EPG Guide Info
            if (nowProg != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = nowProg.title,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = nowProg.formattedTimeRange(),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { nowProg.progressFraction() },
                        color = accent,
                        trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                    )
                }
            }

            // Action Row: Watch, Record Now / Stop, Schedule Timer
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onWatch,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color(0xFF040812)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .tvFocusRing(watchInteraction, shape = RoundedCornerShape(12.dp), focusColor = Color.White)
                        .testTag("iptv_watch_${ch.id}")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isCurrentlyTuned) "Tuned" else "Watch Live",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (activeRec != null) {
                    Button(
                        onClick = { onStopRecording(activeRec.id) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFDC2626),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("iptv_stop_rec_${ch.id}")
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stop", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    OutlinedButton(
                        onClick = onRecordNow,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.65f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("iptv_rec_now_${ch.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.FiberManualRecord,
                            contentDescription = "Record channel now",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("REC", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFCA5A5))
                    }
                }

                IconButton(
                    onClick = { onScheduleProgram(null) },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .testTag("iptv_schedule_${ch.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = "Schedule DVR recording",
                        tint = NeonGold,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Upcoming XMLTV EPG strip (tap any upcoming show to schedule DVR)
            if (row.upcomingPrograms.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.upcomingPrograms.take(4).forEachIndexed { idx, prog ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .width(184.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onScheduleProgram(prog) }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                Text(
                                    text = if (idx == 0) "NEXT • ${prog.formattedStartTime()} • Tap to DVR" else "${prog.formattedStartTime()} • DVR",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (idx == 0) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    text = prog.title,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DvrRecordingCard(
    recording: DvrRecording,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = when (recording.status) {
        DvrRecordingStatus.RECORDING -> Color(0xFFEF4444)
        DvrRecordingStatus.SCHEDULED -> NeonGold
        DvrRecordingStatus.COMPLETED -> NeonGreen
        DvrRecordingStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
        DvrRecordingStatus.FAILED -> Color(0xFFF97316)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dvr_recording_card_${recording.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (recording.status == DvrRecordingStatus.RECORDING) {
                    AnimatedDvrRecordingPill(
                        label = recording.status.label.uppercase(),
                        containerColor = statusColor.copy(alpha = 0.22f),
                        borderColor = statusColor,
                        beaconColor = statusColor,
                        textColor = Color(0xFFFCA5A5),
                        testTagName = "dvr_card_rec_pill_${recording.id}"
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = statusColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = recording.status.label.uppercase(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = if (recording.bytesRecorded > 0L) {
                        "${recording.formattedSize} • ${recording.scheduledDurationMinutes}m"
                    } else {
                        "${recording.scheduledDurationMinutes} min timer"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = recording.programTitle,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            val chLine = listOfNotNull(
                recording.channelNumber.takeIf { it.isNotBlank() }?.let { "CH $it" },
                recording.channelName.takeIf { it.isNotBlank() },
                recording.formattedScheduleRange()
            ).joinToString(" • ")
            Text(
                text = chLine,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (recording.errorMessage.isNotBlank()) {
                Text(
                    text = recording.errorMessage,
                    fontSize = 11.sp,
                    color = Color(0xFFFCA5A5)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                when (recording.status) {
                    DvrRecordingStatus.RECORDING -> {
                        Button(
                            onClick = onStop,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("dvr_stop_btn_${recording.id}")
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop & Save Recording", fontWeight = FontWeight.Bold)
                        }
                    }
                    DvrRecordingStatus.SCHEDULED -> {
                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("dvr_cancel_btn_${recording.id}")
                        ) {
                            Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cancel Schedule", fontWeight = FontWeight.Bold)
                        }
                    }
                    DvrRecordingStatus.COMPLETED -> {
                        Button(
                            onClick = onPlay,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonGreen,
                                contentColor = Color(0xFF04120C)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("dvr_play_btn_${recording.id}")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play Recording", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    else -> {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("dvr_delete_btn_${recording.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete DVR recording",
                        tint = Color(0xFFFCA5A5)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleDvrDialog(
    channel: IptvChannel,
    prefillProgram: EpgProgram?,
    onDismiss: () -> Unit,
    onConfirm: (title: String, subtitle: String, startTimeMs: Long, endTimeMs: Long) -> Unit
) {
    val now = remember { System.currentTimeMillis() }
    var titleInput by remember(prefillProgram) {
        mutableStateOf(prefillProgram?.title ?: "${channel.name} Recording")
    }
    var startDelayMinutes by remember(prefillProgram) {
        mutableIntStateOf(
            if (prefillProgram != null && prefillProgram.startTimeMs > now) {
                ((prefillProgram.startTimeMs - now) / 60_000L).toInt().coerceAtLeast(0)
            } else 0
        )
    }
    var durationMinutes by remember(prefillProgram) {
        mutableIntStateOf(
            if (prefillProgram != null && prefillProgram.durationMs >= 60_000L) {
                (prefillProgram.durationMs / 60_000L).toInt().coerceIn(5, 360)
            } else 60
        )
    }

    val delayPresets = listOf(0 to "Now", 15 to "+15m", 30 to "+30m", 60 to "+1h", 120 to "+2h")
    val durationPresets = listOf(15, 30, 60, 90, 120, 180)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .testTag("schedule_dvr_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FiberManualRecord,
                        contentDescription = null,
                        tint = Color(0xFFEF4444)
                    )
                    Column {
                        Text(
                            text = "Schedule DVR Recording",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "CH ${channel.displayNumber} • ${channel.name}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text("Recording Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("schedule_dvr_title_input")
                )

                if (prefillProgram != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = NeonCyan.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "EPG Slot: ${prefillProgram.formattedTimeRange()}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeonCyan,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else {
                    Text(
                        text = "Start Recording",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        delayPresets.forEach { (mins, label) ->
                            FilterChip(
                                selected = startDelayMinutes == mins,
                                onClick = { startDelayMinutes = mins },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }

                    Text(
                        text = "Duration",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        durationPresets.forEach { mins ->
                            FilterChip(
                                selected = durationMinutes == mins,
                                onClick = { durationMinutes = mins },
                                label = { Text(if (mins >= 60 && mins % 60 == 0) "${mins / 60}h" else "${mins}m", fontSize = 11.sp) }
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val startMs = prefillProgram?.startTimeMs
                                ?: (System.currentTimeMillis() + startDelayMinutes * 60_000L)
                            val endMs = prefillProgram?.endTimeMs
                                ?: (startMs + durationMinutes * 60_000L)
                            onConfirm(
                                titleInput.trim().ifBlank { "${channel.name} Recording" },
                                prefillProgram?.subtitle.orEmpty(),
                                startMs,
                                endMs
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("schedule_dvr_confirm_btn")
                    ) {
                        Text(
                            text = if (prefillProgram == null && startDelayMinutes == 0) "Start Recording" else "Schedule DVR",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
