package com.example.ui.channels

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ChannelGuideSnapshot
import com.example.data.model.DiscoveredTunerDevice
import com.example.data.model.DvrRecording
import com.example.data.model.DvrRecordingStatus
import com.example.data.model.EpgProgram
import com.example.data.model.HostUsbCoaxTunerDevice
import com.example.data.model.IptvChannel
import com.example.data.model.IptvChannelGuideRow
import com.example.data.model.IptvSource
import com.example.data.model.IptvSourceType
import com.example.data.model.VirtualChannel
import com.example.ui.components.tvFocusRing
import com.example.ui.density.LocalScreenDensityInfo
import com.example.ui.theme.LootStreamAuroraBackground
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class TvHubSection(val label: String) {
    ALL_LIVE("All Live"),
    AUTO_TV("Auto TV"),
    IPTV_LIVE("IPTV"),
    DVR("DVR")
}

private enum class TvGuideFilter(val label: String) {
    ALL("All Channels"),
    PINNED("Pinned"),
    AUTO("Auto-Built"),
    CUSTOM("Custom")
}

private enum class DvrFilter(val label: String) {
    ALL("All"),
    RECORDING("Recording"),
    SCHEDULED("Scheduled"),
    COMPLETED("Recorded")
}

private enum class IptvViewMode(val label: String) {
    EPG_GRID("EPG Grid"),
    CARDS("Cards")
}

@Composable
fun TvGuideScreen(
    snapshots: List<ChannelGuideSnapshot>,
    activeChannelId: String?,
    availableGenres: List<String>,
    embeddedInTv: Boolean = false,
    embeddedInTab: Boolean = false,
    onClose: () -> Unit,
    onSaveChannel: (VirtualChannel) -> Unit,
    onTogglePin: (VirtualChannel) -> Unit,
    onDeleteChannel: (String) -> Unit,
    onTuneChannel: (VirtualChannel) -> Unit,
    onBuildM3uExport: () -> String,
    onBuildXmltvExport: () -> String,
    iptvSources: List<IptvSource> = emptyList(),
    iptvGuideRows: List<IptvChannelGuideRow> = emptyList(),
    dvrRecordings: List<DvrRecording> = emptyList(),
    discoveredTuners: List<DiscoveredTunerDevice> = emptyList(),
    isDiscoveringTuners: Boolean = false,
    isIptvBusy: Boolean = false,
    onScanTuners: () -> Unit = {},
    onProbeManualTuner: (hostOrUrl: String, onDone: (DiscoveredTunerDevice?, String?) -> Unit) -> Unit = { _, cb -> cb(null, null) },
    onAddTunerDevice: (DiscoveredTunerDevice, onDone: (Boolean, String?) -> Unit) -> Unit = { _, cb -> cb(false, null) },
    onImportIptvFile: (Uri) -> Unit = {},
    onImportIptvRemoteUrl: (name: String, m3uUrl: String, xmltvUrl: String, onDone: (Boolean, String?) -> Unit) -> Unit = { _, _, _, cb -> cb(false, null) },
    onRefreshIptvSource: (String) -> Unit = {},
    onDeleteIptvSource: (String) -> Unit = {},
    onTuneIptvChannel: (IptvChannel, String?) -> Unit = { _, _ -> },
    onToggleIptvFavorite: (IptvChannel) -> Unit = {},
    onRecordIptvNow: (IptvChannel, String?) -> Unit = { _, _ -> },
    onScheduleDvr: (IptvChannel, String, String, Long, Long) -> Unit = { _, _, _, _, _ -> },
    onStopDvr: (String) -> Unit = {},
    onCancelDvr: (String) -> Unit = {},
    onDeleteDvr: (String) -> Unit = {},
    onPlayDvr: (DvrRecording) -> Unit = {},
    usbCoaxTuners: List<HostUsbCoaxTunerDevice> = emptyList(),
    isScanningUsbCoax: Boolean = false,
    usbCoaxStatus: String? = null,
    onDetectUsbCoaxTuners: () -> Unit = {},
    onScanUsbCoaxToM3u: (deviceId: String, standard: String, country: String, freqMhz: String, channelName: String, onDone: (Boolean, String?) -> Unit) -> Unit = { _, _, _, _, _, cb -> cb(false, null) },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val densityInfo = LocalScreenDensityInfo.current
    val isEmbedded = embeddedInTv || embeddedInTab
    val bottomClearance = when {
        embeddedInTab && densityInfo.isDesktopMode -> 110.dp
        embeddedInTab -> 140.dp
        else -> 32.dp
    }

    var selectedSection by remember { mutableStateOf(TvHubSection.ALL_LIVE) }
    var selectedAutoFilter by remember { mutableStateOf(TvGuideFilter.ALL) }
    var selectedIptvGroup by remember { mutableStateOf("ALL") }
    var selectedIptvViewMode by remember { mutableStateOf(IptvViewMode.EPG_GRID) }
    var selectedDvrFilter by remember { mutableStateOf(DvrFilter.ALL) }

    var editingChannel by remember { mutableStateOf<VirtualChannel?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var scheduleTarget by remember { mutableStateOf<Pair<IptvChannel, EpgProgram?>?>(null) }

    if (!isEmbedded) {
        BackHandler(enabled = true) {
            onClose()
        }
    }

    val activeDvrCount = remember(dvrRecordings) {
        dvrRecordings.count { it.status == DvrRecordingStatus.RECORDING }
    }

    val filteredAutoSnapshots = remember(snapshots, selectedAutoFilter) {
        when (selectedAutoFilter) {
            TvGuideFilter.ALL -> snapshots
            TvGuideFilter.PINNED -> snapshots.filter { it.channel.isPinned }
            TvGuideFilter.AUTO -> snapshots.filter { it.channel.isAutoGenerated }
            TvGuideFilter.CUSTOM -> snapshots.filter { !it.channel.isAutoGenerated }
        }
    }

    val iptvGroupChoices = remember(iptvGuideRows) {
        val groups = iptvGuideRows.map { it.channel.groupTitle.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        val hasHdhr = iptvGuideRows.any { it.channel.sourceType == IptvSourceType.HDHOMERUN }
        buildList {
            add("ALL")
            add("FAVORITES")
            if (hasHdhr) add("HDHOMERUN")
            addAll(groups)
        }
    }

    val filteredIptvRows = remember(iptvGuideRows, selectedIptvGroup) {
        when (selectedIptvGroup) {
            "ALL" -> iptvGuideRows
            "FAVORITES" -> iptvGuideRows.filter { it.channel.isFavorite }
            "HDHOMERUN" -> iptvGuideRows.filter { it.channel.sourceType == IptvSourceType.HDHOMERUN }
            else -> iptvGuideRows.filter { it.channel.groupTitle.equals(selectedIptvGroup, ignoreCase = true) }
        }
    }

    val filteredDvrRecordings = remember(dvrRecordings, selectedDvrFilter) {
        when (selectedDvrFilter) {
            DvrFilter.ALL -> dvrRecordings
            DvrFilter.RECORDING -> dvrRecordings.filter { it.status == DvrRecordingStatus.RECORDING }
            DvrFilter.SCHEDULED -> dvrRecordings.filter { it.status == DvrRecordingStatus.SCHEDULED }
            DvrFilter.COMPLETED -> dvrRecordings.filter { it.status == DvrRecordingStatus.COMPLETED }
        }
    }

    val nextSuggestedNumber = remember(snapshots) {
        val maxNum = snapshots.maxOfOrNull { it.channel.channelNumber } ?: 100
        (maxNum + 1).coerceAtLeast(101)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (isEmbedded) Modifier else Modifier.background(MaterialTheme.colorScheme.background))
            .testTag("tv_guide_screen")
    ) {
        if (!isEmbedded) {
            LootStreamAuroraBackground(modifier = Modifier.fillMaxSize())
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isEmbedded) Modifier
                    else Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding()
                )
                .padding(horizontal = if (embeddedInTv) 4.dp else densityInfo.adaptiveHorizontalPadding)
        ) {
            // Top Header Chrome
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (!isEmbedded) {
                        val backInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = onClose,
                            interactionSource = backInteraction,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                                .tvFocusRing(backInteraction, shape = CircleShape)
                                .testTag("tv_guide_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.LiveTv,
                            contentDescription = "Live TV & DVR",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    Column {
                        Text(
                            text = "Live TV, IPTV & DVR",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val nowTime = remember(snapshots, iptvGuideRows) {
                            SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                        }
                        Text(
                            text = "${iptvGuideRows.size} IPTV/Tuner • ${snapshots.count { it.nowPlaying != null }} Auto TV • $nowTime",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (activeDvrCount > 0) {
                        AnimatedDvrRecordingPill(
                            label = if (activeDvrCount > 1) "REC ($activeDvrCount)" else "REC",
                            onClick = { selectedSection = TvHubSection.DVR },
                            containerColor = Color(0xCCDC2626),
                            borderColor = Color(0xFFFCA5A5),
                            beaconColor = Color.White,
                            testTagName = "tv_guide_dvr_rec_pill"
                        )
                    }
                    val actionInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            if (selectedSection == TvHubSection.AUTO_TV) {
                                editingChannel = null
                                showCreateDialog = true
                            } else {
                                showSourcesDialog = true
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .tvFocusRing(actionInteraction, shape = RoundedCornerShape(12.dp))
                            .testTag("tv_guide_primary_add_btn")
                    ) {
                        Icon(
                            imageVector = if (selectedSection == TvHubSection.AUTO_TV) Icons.Default.Add else Icons.Default.Router,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (selectedSection == TvHubSection.AUTO_TV) "Channel" else "Add M3U / Tuner",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (!embeddedInTv && snapshots.isNotEmpty() && (selectedSection == TvHubSection.AUTO_TV || selectedSection == TvHubSection.ALL_LIVE)) {
                        Box {
                            IconButton(
                                onClick = { showExportMenu = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tv_guide_export_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Export M3U / XMLTV",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            DropdownMenu(
                                expanded = showExportMenu,
                                onDismissRequest = { showExportMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Share M3U Playlist") },
                                    onClick = {
                                        showExportMenu = false
                                        val m3u = onBuildM3uExport()
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "LootStream AutoTV Channels.m3u")
                                            putExtra(Intent.EXTRA_TEXT, m3u)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(send, "Export M3U Playlist"))
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Share XMLTV EPG Guide") },
                                    onClick = {
                                        showExportMenu = false
                                        val xml = onBuildXmltvExport()
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/xml"
                                            putExtra(Intent.EXTRA_SUBJECT, "LootStream AutoTV Guide.xml")
                                            putExtra(Intent.EXTRA_TEXT, xml)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(send, "Export XMLTV Guide"))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Section Mode Tabs: All Live | Auto TV | IPTV | DVR
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                TvHubSection.entries.forEach { sec ->
                    val selected = selectedSection == sec
                    val badgeCount = when (sec) {
                        TvHubSection.ALL_LIVE -> snapshots.size + iptvGuideRows.size
                        TvHubSection.AUTO_TV -> snapshots.size
                        TvHubSection.IPTV_LIVE -> iptvGuideRows.size
                        TvHubSection.DVR -> dvrRecordings.size
                    }
                    Surface(
                        onClick = { selectedSection = sec },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("tv_hub_tab_${sec.name.lowercase()}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            if (sec == TvHubSection.DVR && activeDvrCount > 0) {
                                AnimatedDvrRecordingBeacon(dotSize = 7.dp)
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = "${sec.label} ($badgeCount)",
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Sub-filter pills per section
            when (selectedSection) {
                TvHubSection.ALL_LIVE -> Unit
                TvHubSection.IPTV_LIVE -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        if (iptvGuideRows.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(2.dp)
                                ) {
                                    IptvViewMode.entries.forEach { mode ->
                                        val isModeSelected = selectedIptvViewMode == mode
                                        Surface(
                                            onClick = { selectedIptvViewMode = mode },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isModeSelected) NeonCyan.copy(alpha = 0.22f) else Color.Transparent,
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("iptv_view_mode_${mode.name.lowercase()}")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (mode == IptvViewMode.EPG_GRID) Icons.Default.CalendarViewWeek else Icons.Default.ViewAgenda,
                                                    contentDescription = mode.label,
                                                    tint = if (isModeSelected) NeonCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = mode.label,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isModeSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                    color = if (isModeSelected) NeonCyan else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (iptvGroupChoices.size > 1) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(iptvGroupChoices, key = { "iptv_grp_$it" }) { grp ->
                                    val label = when (grp) {
                                        "ALL" -> "All (${iptvGuideRows.size})"
                                        "FAVORITES" -> "Favorites"
                                        "HDHOMERUN" -> "HDHomeRun"
                                        else -> grp
                                    }
                                    FilterChip(
                                        selected = selectedIptvGroup == grp,
                                        onClick = { selectedIptvGroup = grp },
                                        label = {
                                            Text(
                                                text = label,
                                                fontSize = 12.sp,
                                                fontWeight = if (selectedIptvGroup == grp) FontWeight.Bold else FontWeight.Medium
                                            )
                                        },
                                        modifier = Modifier.testTag("iptv_group_filter_${grp.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }
                TvHubSection.DVR -> {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        items(DvrFilter.entries, key = { it.name }) { filter ->
                            FilterChip(
                                selected = selectedDvrFilter == filter,
                                onClick = { selectedDvrFilter = filter },
                                label = {
                                    Text(
                                        text = filter.label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selectedDvrFilter == filter) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                modifier = Modifier.testTag("dvr_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }
                TvHubSection.AUTO_TV -> {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        items(TvGuideFilter.entries, key = { it.name }) { filter ->
                            FilterChip(
                                selected = selectedAutoFilter == filter,
                                onClick = { selectedAutoFilter = filter },
                                label = {
                                    Text(
                                        text = filter.label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selectedAutoFilter == filter) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                modifier = Modifier.testTag("tv_guide_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Main Content Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                when (selectedSection) {
                    TvHubSection.ALL_LIVE -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = densityInfo.maxContentWidth)
                                .testTag("live_tv_all_channels_list"),
                            contentPadding = PaddingValues(bottom = bottomClearance),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "all_live_auto_header") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Auto Channels • Movies & Shows (${snapshots.size})",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "24/7 channels generated automatically from your library",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                editingChannel = null
                                                showCreateDialog = true
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("all_live_new_auto_channel_btn")
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Channel", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                        if (snapshots.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = { selectedSection = TvHubSection.AUTO_TV },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("all_live_filter_auto_btn")
                                            ) {
                                                Text("Filter", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }

                            if (snapshots.isEmpty()) {
                                item(key = "all_live_auto_empty") {
                                    Card(
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(18.dp)
                                        ) {
                                            Text(
                                                text = "Auto TV Channels Build From Your Movies & Shows",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Sync a PC host or import local movies and TV shows to spin up 24/7 genre and marathon channels automatically.",
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            } else {
                                items(snapshots, key = { "all_auto_${it.channel.id}" }) { snap ->
                                    TvChannelEpgCard(
                                        snapshot = snap,
                                        isCurrentlyTuned = activeChannelId == snap.channel.id,
                                        onTune = { onTuneChannel(snap.channel) },
                                        onTogglePin = { onTogglePin(snap.channel) },
                                        onEdit = {
                                            editingChannel = snap.channel
                                            showCreateDialog = true
                                        },
                                        onDelete = { onDeleteChannel(snap.channel.id) }
                                    )
                                }
                            }

                            item(key = "all_live_iptv_header") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "IPTV & Tuners (${iptvGuideRows.size})",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                            color = NeonCyan
                                        )
                                        Text(
                                            text = "M3U / M3U8 / XMLTV playlists, HDHomeRun & DVR",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (iptvGuideRows.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = {
                                                    selectedSection = TvHubSection.IPTV_LIVE
                                                    selectedIptvViewMode = IptvViewMode.EPG_GRID
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("all_live_open_epg_grid_btn")
                                            ) {
                                                Icon(Icons.Default.CalendarViewWeek, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("EPG Grid", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { showSourcesDialog = true },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("all_live_sources_btn")
                                        ) {
                                            Icon(Icons.Default.Router, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Sources", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            if (iptvGuideRows.isEmpty()) {
                                item(key = "all_live_iptv_empty") {
                                    IptvEmptyOnboardingCard(
                                        hasAnyChannels = false,
                                        onOpenSourcesAndTuners = { showSourcesDialog = true }
                                    )
                                }
                            } else {
                                items(iptvGuideRows, key = { "all_iptv_${it.channel.id}" }) { row ->
                                    IptvChannelEpgCard(
                                        row = row,
                                        isCurrentlyTuned = activeChannelId == row.channel.id,
                                        onWatch = { onTuneIptvChannel(row.channel, row.nowPlaying?.title) },
                                        onToggleFavorite = { onToggleIptvFavorite(row.channel) },
                                        onRecordNow = { onRecordIptvNow(row.channel, row.nowPlaying?.title) },
                                        onStopRecording = onStopDvr,
                                        onScheduleProgram = { prog ->
                                            scheduleTarget = row.channel to prog
                                        }
                                    )
                                }
                            }
                        }
                    }

                    TvHubSection.IPTV_LIVE -> {
                        if (filteredIptvRows.isEmpty()) {
                            IptvEmptyOnboardingCard(
                                hasAnyChannels = iptvGuideRows.isNotEmpty(),
                                onOpenSourcesAndTuners = { showSourcesDialog = true }
                            )
                        } else if (selectedIptvViewMode == IptvViewMode.EPG_GRID) {
                            StructuredEpgGridView(
                                rows = filteredIptvRows,
                                dvrRecordings = dvrRecordings,
                                activeChannelId = activeChannelId,
                                onWatchChannel = onTuneIptvChannel,
                                onToggleFavorite = onToggleIptvFavorite,
                                onRecordNow = onRecordIptvNow,
                                onStopRecording = onStopDvr,
                                onScheduleSlot = onScheduleDvr,
                                compact = false,
                                bottomPadding = bottomClearance,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = densityInfo.maxContentWidth)
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = densityInfo.maxContentWidth)
                                    .testTag("iptv_channel_list"),
                                contentPadding = PaddingValues(bottom = bottomClearance),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(filteredIptvRows, key = { it.channel.id }) { row ->
                                    IptvChannelEpgCard(
                                        row = row,
                                        isCurrentlyTuned = activeChannelId == row.channel.id,
                                        onWatch = { onTuneIptvChannel(row.channel, row.nowPlaying?.title) },
                                        onToggleFavorite = { onToggleIptvFavorite(row.channel) },
                                        onRecordNow = { onRecordIptvNow(row.channel, row.nowPlaying?.title) },
                                        onStopRecording = onStopDvr,
                                        onScheduleProgram = { prog ->
                                            scheduleTarget = row.channel to prog
                                        }
                                    )
                                }
                            }
                        }
                    }

                    TvHubSection.DVR -> {
                        if (filteredDvrRecordings.isEmpty()) {
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 560.dp)
                                    .padding(top = 24.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FiberManualRecord,
                                        contentDescription = null,
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Text(
                                        text = "No DVR Recordings Yet",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Tap REC or the clock icon on any IPTV, M3U8, or HDHomeRun channel to record live TV or schedule upcoming shows from XMLTV guides.",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { selectedSection = TvHubSection.IPTV_LIVE },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("dvr_browse_iptv_btn")
                                    ) {
                                        Text("Browse Live Channels", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = densityInfo.maxContentWidth)
                                    .testTag("dvr_recordings_list"),
                                contentPadding = PaddingValues(bottom = bottomClearance),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(filteredDvrRecordings, key = { it.id }) { rec ->
                                    DvrRecordingCard(
                                        recording = rec,
                                        onPlay = { onPlayDvr(rec) },
                                        onStop = { onStopDvr(rec.id) },
                                        onCancel = { onCancelDvr(rec.id) },
                                        onDelete = { onDeleteDvr(rec.id) }
                                    )
                                }
                            }
                        }
                    }

                    TvHubSection.AUTO_TV -> {
                        if (filteredAutoSnapshots.isEmpty()) {
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 560.dp)
                                    .padding(top = 24.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LiveTv,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(
                                        text = if (selectedAutoFilter == TvGuideFilter.ALL) {
                                            "Auto TV Channels Build From Your Library"
                                        } else {
                                            "No ${selectedAutoFilter.label} Yet"
                                        },
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Sync a PC host or import local videos and 24/7 genre channels appear here automatically.",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = densityInfo.maxContentWidth)
                                    .testTag("tv_guide_channel_list"),
                                contentPadding = PaddingValues(bottom = bottomClearance),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(filteredAutoSnapshots, key = { it.channel.id }) { snap ->
                                    TvChannelEpgCard(
                                        snapshot = snap,
                                        isCurrentlyTuned = activeChannelId == snap.channel.id,
                                        onTune = { onTuneChannel(snap.channel) },
                                        onTogglePin = { onTogglePin(snap.channel) },
                                        onEdit = {
                                            editingChannel = snap.channel
                                            showCreateDialog = true
                                        },
                                        onDelete = { onDeleteChannel(snap.channel.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSourcesDialog) {
        IptvSourcesAndTunersDialog(
            sources = iptvSources,
            discoveredTuners = discoveredTuners,
            isDiscoveringTuners = isDiscoveringTuners,
            isBusy = isIptvBusy,
            onScanTuners = onScanTuners,
            onProbeManualTuner = onProbeManualTuner,
            onAddTunerDevice = onAddTunerDevice,
            onImportFileUri = onImportIptvFile,
            onImportRemoteUrl = onImportIptvRemoteUrl,
            onRefreshSource = onRefreshIptvSource,
            onDeleteSource = onDeleteIptvSource,
            onDismiss = { showSourcesDialog = false },
            usbCoaxTuners = usbCoaxTuners,
            isScanningUsbCoax = isScanningUsbCoax,
            usbCoaxStatus = usbCoaxStatus,
            onDetectUsbCoaxTuners = onDetectUsbCoaxTuners,
            onScanUsbCoaxToM3u = onScanUsbCoaxToM3u
        )
    }

    scheduleTarget?.let { (ch, prog) ->
        ScheduleDvrDialog(
            channel = ch,
            prefillProgram = prog,
            onDismiss = { scheduleTarget = null },
            onConfirm = { title, subtitle, startMs, endMs ->
                onScheduleDvr(ch, title, subtitle, startMs, endMs)
                scheduleTarget = null
            }
        )
    }

    if (showCreateDialog) {
        CustomChannelEditorDialog(
            initialChannel = editingChannel,
            suggestedChannelNumber = nextSuggestedNumber,
            availableGenres = availableGenres,
            onDismiss = {
                showCreateDialog = false
                editingChannel = null
            },
            onSave = { saved ->
                onSaveChannel(saved)
                showCreateDialog = false
                editingChannel = null
            }
        )
    }
}

@Composable
private fun IptvEmptyOnboardingCard(
    hasAnyChannels: Boolean,
    onOpenSourcesAndTuners: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .padding(top = 20.dp)
            .testTag("iptv_empty_onboarding_card")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(NeonCyan.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Router,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = if (hasAnyChannels) "No Channels in This Filter" else "Add IPTV, M3U8, XML or HDHomeRun",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (hasAnyChannels) {
                    "Switch channel groups above or star channels to see them in Favorites."
                } else {
                    "Import a .m3u / .m3u8 playlist or .xml guide file to add live channels, or auto-discover HDHomeRun network tuners on your Wi-Fi with built-in DVR recording."
                },
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onOpenSourcesAndTuners,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonGreen,
                        contentColor = Color(0xFF04120C)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("iptv_empty_find_hdhr_btn")
                ) {
                    Icon(Icons.Default.Router, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Find HDHomeRun", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenSourcesAndTuners,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("iptv_empty_import_m3u_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Import .M3U / .XML", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}
