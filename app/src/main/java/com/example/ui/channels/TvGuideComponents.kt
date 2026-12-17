package com.example.ui.channels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.model.ChannelGuideSnapshot
import com.example.data.model.ChannelScheduleMode
import com.example.data.model.MediaType
import com.example.data.model.VirtualChannel
import com.example.data.model.formatMediaDuration
import com.example.ui.components.desktopPointerHand
import com.example.ui.components.mediaTypeIcon
import com.example.ui.components.rememberOptimizedImageRequest
import com.example.ui.components.tvFocusRing
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGold
import com.example.ui.theme.NeonGreen
import java.util.UUID

fun parseChannelAccentColor(hex: String, fallback: Color = NeonCyan): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex.ifBlank { "#00E5FF" }))
    }.getOrDefault(fallback)
}

@Composable
fun HomeLiveTvChannelsBanner(
    snapshots: List<ChannelGuideSnapshot>,
    totalLibraryPlayable: Int,
    onOpenTvGuide: () -> Unit,
    onTuneChannel: (VirtualChannel) -> Unit,
    iptvChannelCount: Int = 0,
    activeDvrCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val activeSnapshots = remember(snapshots) {
        snapshots.filter { it.nowPlaying != null }
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_live_tv_channels_banner"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.LiveTv,
                            contentDescription = "Live TV Channels",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Live TV, IPTV & DVR",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val totalLiveCount = activeSnapshots.size + iptvChannelCount
                            if (activeDvrCount > 0) {
                                AnimatedDvrRecordingPill(
                                    label = "REC ($activeDvrCount)",
                                    containerColor = Color(0xFFDC2626),
                                    borderColor = Color(0xFFFCA5A5),
                                    beaconColor = Color.White,
                                    testTagName = "home_banner_dvr_rec_pill"
                                )
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFEF4444)
                                ) {
                                    Text(
                                        text = "$totalLiveCount LIVE",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = when {
                                activeDvrCount > 0 -> "Recording $activeDvrCount live broadcast • Tap TV & DVR to manage"
                                iptvChannelCount > 0 -> "$iptvChannelCount IPTV / HDHomeRun channels + ${activeSnapshots.size} Auto TV stations"
                                activeSnapshots.isNotEmpty() -> "24/7 Auto TV + built-in M3U/XML IPTV, HDHomeRun & DVR"
                                else -> "Import .m3u / .xml channels, find HDHomeRun tuners, or record DVR"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Button(
                    onClick = onOpenTvGuide,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("home_open_tv_guide_btn")
                ) {
                    Text(
                        text = "TV & DVR",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (activeSnapshots.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(activeSnapshots.take(8), key = { "home_ch_${it.channel.id}" }) { snap ->
                        val ch = snap.channel
                        val nowSlot = snap.nowPlaying ?: return@items
                        val accent = parseChannelAccentColor(ch.accentColorHex, MaterialTheme.colorScheme.primary)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .width(220.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .desktopPointerHand()
                                .clickable { onTuneChannel(ch) }
                                .testTag("home_quick_tune_${ch.id}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = accent.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            text = "CH ${ch.channelNumber}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = accent,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = "${formatMediaDuration(nowSlot.remainingMs)} left",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = ch.name,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = nowSlot.item.title,
                                    fontSize = 11.sp,
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { nowSlot.progressFraction },
                                    color = accent,
                                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(CircleShape)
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
fun TvChannelEpgCard(
    snapshot: ChannelGuideSnapshot,
    isCurrentlyTuned: Boolean,
    onTune: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val channel = snapshot.channel
    val nowSlot = snapshot.nowPlaying
    val accent = parseChannelAccentColor(channel.accentColorHex, MaterialTheme.colorScheme.primary)
    val tuneInteraction = remember { MutableInteractionSource() }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tv_channel_card_${channel.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrentlyTuned) {
                accent.copy(alpha = 0.12f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isCurrentlyTuned) 2.dp else 1.dp,
            color = if (isCurrentlyTuned) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Channel Header Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = accent.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = "${channel.channelNumber}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = channel.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (channel.isAutoGenerated) {
                                    NeonGreen.copy(alpha = 0.16f)
                                } else {
                                    NeonGold.copy(alpha = 0.18f)
                                }
                            ) {
                                Text(
                                    text = if (channel.isAutoGenerated) "AUTO" else "CUSTOM",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (channel.isAutoGenerated) NeonGreen else NeonGold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val sub = listOfNotNull(
                            channel.tagline.takeIf { it.isNotBlank() },
                            "${snapshot.totalProgramCount} programs • ${channel.scheduleMode.label}"
                        ).joinToString(" • ")
                        Text(
                            text = sub,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val pinInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = onTogglePin,
                        interactionSource = pinInteraction,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusRing(pinInteraction, shape = CircleShape)
                            .testTag("channel_pin_${channel.id}")
                    ) {
                        Icon(
                            imageVector = if (channel.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = "Pin channel",
                            tint = if (channel.isPinned) NeonGold else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    val editInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = onEdit,
                        interactionSource = editInteraction,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusRing(editInteraction, shape = CircleShape)
                            .testTag("channel_edit_${channel.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit channel",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    val deleteInteraction = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = onDelete,
                        interactionSource = deleteInteraction,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusRing(deleteInteraction, shape = CircleShape)
                            .testTag("channel_delete_${channel.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete channel",
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (nowSlot != null) {
                // Now Playing Block + Tune Button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .width(104.dp)
                            .height(62.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        val thumbModel = rememberOptimizedImageRequest(
                            nowSlot.item.effectiveThumbnail,
                            widthPx = 320,
                            heightPx = 180
                        )
                        if (thumbModel != null) {
                            AsyncImage(
                                model = thumbModel,
                                contentDescription = nowSlot.item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = mediaTypeIcon(nowSlot.item.mediaType),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFFEF4444),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(4.dp)
                        ) {
                            Text(
                                text = "ON AIR",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = nowSlot.item.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val episodeOrYear = listOfNotNull(
                            nowSlot.item.episodeCode,
                            nowSlot.item.subtitle.takeIf { it.isNotBlank() && it != nowSlot.item.episodeCode },
                            nowSlot.formattedTimeRange()
                        ).joinToString(" • ")
                        Text(
                            text = episodeOrYear,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { nowSlot.progressFraction },
                            color = accent,
                            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                    }

                    Button(
                        onClick = onTune,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color(0xFF040812)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusRing(tuneInteraction, shape = RoundedCornerShape(12.dp), focusColor = Color.White)
                            .testTag("channel_tune_${channel.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isCurrentlyTuned) "Tuned" else "Watch",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                // Upcoming Schedule Strip (EPG Grid Preview)
                if (snapshot.upcomingSlots.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        snapshot.upcomingSlots.take(4).forEachIndexed { idx, slot ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                                modifier = Modifier.width(176.dp)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text(
                                        text = if (idx == 0) "NEXT • ${slot.formattedStartTime()}" else slot.formattedStartTime(),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (idx == 0) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = slot.item.title,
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
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No matching items in current library or offline scope",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = onEdit, modifier = Modifier.height(40.dp)) {
                        Text("Edit Filter", fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomChannelEditorDialog(
    initialChannel: VirtualChannel?,
    suggestedChannelNumber: Int,
    availableGenres: List<String>,
    onDismiss: () -> Unit,
    onSave: (VirtualChannel) -> Unit
) {
    val isEditing = initialChannel != null
    var channelNumberText by remember {
        mutableStateOf((initialChannel?.channelNumber ?: suggestedChannelNumber).toString())
    }
    var name by remember { mutableStateOf(initialChannel?.name ?: "") }
    var tagline by remember { mutableStateOf(initialChannel?.tagline ?: "") }
    var scheduleMode by remember {
        mutableStateOf(initialChannel?.scheduleMode ?: ChannelScheduleMode.SHUFFLE)
    }
    var selectedTypes by remember {
        mutableStateOf(initialChannel?.mediaTypesFilter ?: emptySet())
    }
    var genreFilter by remember { mutableStateOf(initialChannel?.genreFilter ?: "") }
    var favoritesOnly by remember { mutableStateOf(initialChannel?.favoritesOnly ?: false) }
    var accentHex by remember { mutableStateOf(initialChannel?.accentColorHex ?: "#00E5FF") }

    val colorChoices = listOf(
        "#00E5FF", "#A855F7", "#22C55E", "#FBBF24", "#EC4899", "#FB923C"
    )
    val typeChoices = listOf(
        MediaType.MOVIE,
        MediaType.SERIES,
        MediaType.VIDEO,
        MediaType.AUDIO,
        MediaType.LIVE_STREAM
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .testTag("custom_channel_editor_dialog")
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
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (isEditing) "Edit TV Channel" else "Create Custom TV Channel",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = channelNumberText,
                        onValueChange = { input ->
                            channelNumberText = input.filter { it.isDigit() }.take(4)
                        },
                        label = { Text("CH #") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .width(96.dp)
                            .testTag("channel_editor_number_input")
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Channel Name") },
                        placeholder = { Text("Late Night Sci-Fi") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("channel_editor_name_input")
                    )
                }

                OutlinedTextField(
                    value = tagline,
                    onValueChange = { tagline = it },
                    label = { Text("Tagline (optional)") },
                    placeholder = { Text("24/7 continuous marathon") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Schedule Mode",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChannelScheduleMode.entries.forEach { mode ->
                        FilterChip(
                            selected = scheduleMode == mode,
                            onClick = { scheduleMode = mode },
                            label = { Text(mode.label, fontSize = 11.sp) }
                        )
                    }
                }

                Text(
                    text = "Include Media Types (blank = all video/audio)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    typeChoices.forEach { type ->
                        val selected = selectedTypes.contains(type)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedTypes = if (selected) selectedTypes - type else selectedTypes + type
                            },
                            label = { Text(type.label, fontSize = 11.sp) }
                        )
                    }
                }

                OutlinedTextField(
                    value = genreFilter,
                    onValueChange = { genreFilter = it },
                    label = { Text("Genre Filter (optional, comma-separated)") },
                    placeholder = { Text("Action, Sci-Fi, Comedy") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (availableGenres.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        availableGenres.take(12).forEach { g ->
                            val isSelected = genreFilter.split(",").any {
                                it.trim().equals(g, ignoreCase = true)
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val tokens = genreFilter.split(",")
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                        .toMutableList()
                                    val existingIdx = tokens.indexOfFirst { it.equals(g, ignoreCase = true) }
                                    if (existingIdx >= 0) {
                                        tokens.removeAt(existingIdx)
                                    } else {
                                        tokens.add(g)
                                    }
                                    genreFilter = tokens.joinToString(", ")
                                },
                                label = { Text(g, fontSize = 10.sp) }
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Favorites Only",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(
                        checked = favoritesOnly,
                        onCheckedChange = { favoritesOnly = it }
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Color",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    colorChoices.forEach { hex ->
                        val c = parseChannelAccentColor(hex)
                        val selected = accentHex.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(c)
                                .clickable { accentHex = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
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
                            val num = channelNumberText.toIntOrNull()?.coerceIn(1, 9999)
                                ?: suggestedChannelNumber
                            val now = System.currentTimeMillis()
                            val result = VirtualChannel(
                                id = initialChannel?.id ?: "custom_${UUID.randomUUID().toString().take(8)}",
                                channelNumber = num,
                                name = name.trim().ifBlank { "Channel $num" },
                                tagline = tagline.trim(),
                                accentColorHex = accentHex,
                                scheduleMode = scheduleMode,
                                mediaTypesFilter = selectedTypes,
                                genreFilter = genreFilter.trim(),
                                favoritesOnly = favoritesOnly,
                                seed = initialChannel?.seed ?: (now and 0xFFFFFL),
                                epochMs = initialChannel?.epochMs ?: VirtualChannel.DEFAULT_BROADCAST_EPOCH_MS,
                                isAutoGenerated = initialChannel?.isAutoGenerated ?: false,
                                autoSlug = initialChannel?.autoSlug ?: "",
                                isPinned = initialChannel?.isPinned ?: false,
                                createdAtMs = initialChannel?.createdAtMs ?: now,
                                updatedAtMs = now
                            )
                            onSave(result)
                        },
                        modifier = Modifier.testTag("channel_editor_save_btn")
                    ) {
                        Text(if (isEditing) "Save Channel" else "Create Channel", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
