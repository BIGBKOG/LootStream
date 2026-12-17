package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.CollectionsFilter
import com.example.data.model.MainTab
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.i18n.localizedLabel
import com.example.ui.LootStreamViewModel
import com.example.ui.SettingsScreen
import com.example.ui.ShowGroupingEngine
import com.example.ui.channels.TvGuideScreen
import com.example.ui.components.ProfileAvatarCircle
import com.example.ui.components.tvFocusRing
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen

@Composable
fun AndroidTvHomeScreen(
    viewModel: LootStreamViewModel,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val language = LocalAppLanguage.current

    val selectedTab by viewModel.selectedTab.collectAsState()
    val allMediaItems by viewModel.allMediaItems.collectAsState()
    val filteredLibraryItems by viewModel.filteredLibraryItems.collectAsState()
    val continueWatchingItems by viewModel.continueWatchingItems.collectAsState()
    val recentlyAddedItems by viewModel.recentlyAddedItems.collectAsState()
    val collectionsItems by viewModel.collectionsItems.collectAsState()
    val mediaTypeFilter by viewModel.mediaTypeFilter.collectAsState()
    val collectionsFilter by viewModel.collectionsFilter.collectAsState()
    val selectedShowKey by viewModel.selectedShowKey.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isSearchVisible by viewModel.isSearchVisible.collectAsState()
    val stats by viewModel.stats.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val activeHostProfile by viewModel.activeHostProfile.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val channelGuideSnapshots by viewModel.channelGuideSnapshots.collectAsState()
    val iptvSources by viewModel.iptvSources.collectAsState()
    val iptvGuideRows by viewModel.iptvGuideRows.collectAsState()
    val dvrRecordings by viewModel.dvrRecordings.collectAsState()
    val activeDvrCount = remember(dvrRecordings) {
        dvrRecordings.count { it.status == com.example.data.model.DvrRecordingStatus.RECORDING }
    }
    val discoveredTuners by viewModel.discoveredTuners.collectAsState()
    val isDiscoveringTuners by viewModel.isDiscoveringTuners.collectAsState()
    val detectedUsbCoaxTuners by viewModel.detectedUsbCoaxTuners.collectAsState()
    val isScanningUsbCoax by viewModel.isScanningUsbCoax.collectAsState()
    val usbCoaxHostStatus by viewModel.usbCoaxHostStatus.collectAsState()
    val isIptvBusy by viewModel.isIptvBusy.collectAsState()
    val availableChannelGenres = remember(allMediaItems) {
        allMediaItems.flatMap { it.genres }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sorted()
    }

    var spotlightItem by remember { mutableStateOf<MediaItem?>(null) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(continueWatchingItems, recentlyAddedItems, allMediaItems) {
        val currentId = spotlightItem?.id
        val stillPresent = currentId != null && allMediaItems.any { it.id == currentId }
        if (!stillPresent) {
            spotlightItem = continueWatchingItems.firstOrNull()
                ?: recentlyAddedItems.firstOrNull()
                ?: allMediaItems.firstOrNull()
        }
    }

    LaunchedEffect(isSearchVisible) {
        if (isSearchVisible) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    BackHandler(
        enabled = isSearchVisible ||
            (selectedTab == MainTab.LIBRARY && selectedShowKey != null) ||
            selectedTab != MainTab.HOME
    ) {
        when {
            isSearchVisible -> viewModel.setSearchVisible(false)
            selectedTab == MainTab.LIBRARY && selectedShowKey != null -> viewModel.selectShowKey(null)
            selectedTab != MainTab.HOME -> viewModel.selectTab(MainTab.HOME)
        }
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp)
            .testTag("android_tv_home_screen"),
        horizontalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // Left 10-foot Leanback Sidebar
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
                .width(248.dp)
                .fillMaxHeight()
                .testTag("tv_nav_rail")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Brand + TV Pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_lootstream_logo),
                            contentDescription = "LootStream",
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Loot",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Stream",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = "ANDROID TV",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeonCyan,
                                letterSpacing = 1.1.sp
                            )
                        }
                    }

                    // Active Profile Card
                    val profileInteraction = remember { MutableInteractionSource() }
                    val profileFocused by profileInteraction.collectIsFocusedAsState()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(
                            width = if (profileFocused) 2.5.dp else 1.dp,
                            color = if (profileFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(
                                interactionSource = profileInteraction,
                                indication = null,
                                onClick = { viewModel.setShowProfileDialog(true) }
                            )
                            .testTag("tv_profile_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            ProfileAvatarCircle(
                                profile = activeHostProfile,
                                size = 34.dp,
                                onClick = { viewModel.setShowProfileDialog(true) }
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeHostProfile?.name ?: "Host Profile",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = activeHostProfile?.maxRating?.label ?: "All Ratings",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )

                    TvSidebarNavItem(
                        label = s.tabHome,
                        icon = Icons.Default.Home,
                        selected = selectedTab == MainTab.HOME,
                        onClick = { viewModel.selectTab(MainTab.HOME) },
                        testTag = "tv_nav_home"
                    )
                    TvSidebarNavItem(
                        label = s.tabLibrary,
                        icon = Icons.Default.VideoLibrary,
                        selected = selectedTab == MainTab.LIBRARY && mediaTypeFilter != MediaType.GAME,
                        badgeCount = stats.totalItems.takeIf { it > 0 },
                        onClick = {
                            if (mediaTypeFilter == MediaType.GAME) {
                                viewModel.setMediaTypeFilter(MediaType.ALL)
                            }
                            viewModel.selectTab(MainTab.LIBRARY)
                        },
                        testTag = "tv_nav_library"
                    )
                    val tvGamesCount = remember(allMediaItems) {
                        allMediaItems.count { it.mediaType == MediaType.GAME || it.isEmulatedGame }
                    }
                    TvSidebarNavItem(
                        label = "Retro Games",
                        icon = Icons.Default.Gamepad,
                        selected = selectedTab == MainTab.LIBRARY && mediaTypeFilter == MediaType.GAME,
                        badgeCount = tvGamesCount.takeIf { it > 0 },
                        onClick = {
                            viewModel.selectShowKey(null)
                            viewModel.setMediaTypeFilter(MediaType.GAME)
                            viewModel.selectTab(MainTab.LIBRARY)
                        },
                        testTag = "tv_nav_games"
                    )
                    TvSidebarNavItem(
                        label = s.tabLiveTv,
                        icon = Icons.Default.LiveTv,
                        selected = selectedTab == MainTab.LIVE_TV,
                        badgeCount = (channelGuideSnapshots.count { it.nowPlaying != null } + iptvGuideRows.size).takeIf { it > 0 },
                        isDvrRecording = activeDvrCount > 0,
                        onClick = { viewModel.selectTab(MainTab.LIVE_TV) },
                        testTag = "tv_nav_live_tv"
                    )
                    if (activeDvrCount > 0) {
                        com.example.ui.channels.AnimatedDvrRecordingPill(
                            label = if (activeDvrCount > 1) "DVR REC ($activeDvrCount)" else "DVR RECORDING",
                            onClick = { viewModel.selectTab(MainTab.LIVE_TV) },
                            containerColor = Color(0xCCDC2626),
                            borderColor = Color(0xFFFCA5A5),
                            beaconColor = Color.White,
                            testTagName = "tv_sidebar_dvr_rec_pill",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    TvSidebarNavItem(
                        label = s.tabVault,
                        icon = Icons.Default.Bookmarks,
                        selected = selectedTab == MainTab.COLLECTIONS,
                        badgeCount = stats.favoritesCount.takeIf { it > 0 },
                        onClick = { viewModel.selectTab(MainTab.COLLECTIONS) },
                        testTag = "tv_nav_collections"
                    )
                    TvSidebarNavItem(
                        label = s.tabSettings,
                        icon = Icons.Default.Settings,
                        selected = selectedTab == MainTab.SETTINGS,
                        onClick = { viewModel.selectTab(MainTab.SETTINGS) },
                        testTag = "tv_nav_settings"
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (playbackState.hasActiveMedia && !playbackState.isPlayerExpanded) {
                        TvActionPillButton(
                            text = "Resume Player",
                            icon = Icons.Default.PlayArrow,
                            primary = true,
                            onClick = { viewModel.playbackController.expandPlayer() },
                            testTag = "tv_resume_player_btn",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    TvSidebarNavItem(
                        label = "Hosts (${stats.connectedServersCount})",
                        icon = Icons.Default.Dns,
                        selected = false,
                        onClick = { viewModel.setShowHostDialog(true) },
                        testTag = "tv_nav_hosts"
                    )
                    TvSidebarNavItem(
                        label = if (isSyncing) s.syncInProgress else s.actionSyncServers,
                        icon = Icons.Default.Sync,
                        selected = false,
                        onClick = { viewModel.syncAllServers() },
                        testTag = "tv_nav_sync"
                    )
                }
            }
        }

        // Main 10-Foot Content Canvas
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(end = 8.dp)
        ) {
            if (errorMessage != null || statusMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (errorMessage != null) Color(0xFF7F1D1D) else NeonGreen.copy(alpha = 0.16f),
                    border = BorderStroke(
                        1.dp,
                        if (errorMessage != null) Color(0xFFEF4444) else NeonGreen.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Text(
                        text = errorMessage ?: statusMessage.orEmpty(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (errorMessage != null) Color.White else NeonGreen,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isSearchVisible && selectedTab != MainTab.SETTINGS) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.updateSearchQuery(it) },
                    placeholder = { Text(s.searchPlaceholder) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) viewModel.updateSearchQuery("")
                                else viewModel.setSearchVisible(false)
                            },
                            modifier = Modifier.testTag("tv_clear_search_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close search")
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .focusRequester(searchFocusRequester)
                        .testTag("tv_search_input")
                )
            }

            when (selectedTab) {
                MainTab.HOME -> TvHomeDashboardContent(
                    spotlightItem = spotlightItem,
                    continueWatching = continueWatchingItems,
                    recentlyAdded = recentlyAddedItems,
                    allItems = allMediaItems,
                    connectedServersCount = stats.connectedServersCount,
                    isSyncing = isSyncing,
                    onFocusItem = { spotlightItem = it },
                    onPlayItem = { item, queue -> viewModel.playMedia(item = item, queue = queue) },
                    onOpenDetails = { viewModel.openMediaDetail(it) },
                    onOpenHosts = { viewModel.setShowHostDialog(true) },
                    onSyncAll = { viewModel.syncAllServers() }
                )

                MainTab.LIBRARY -> TvLibraryGridContent(
                    items = filteredLibraryItems,
                    mediaTypeFilter = mediaTypeFilter,
                    selectedShowKey = selectedShowKey,
                    isSearchVisible = isSearchVisible,
                    onToggleSearch = { viewModel.setSearchVisible(!isSearchVisible) },
                    onOpenFilters = { viewModel.setShowFilterSheet(true) },
                    onSelectMediaType = { viewModel.setMediaTypeFilter(it) },
                    onSelectShowKey = { viewModel.selectShowKey(it) },
                    onOpenDetails = { viewModel.openMediaDetail(it) },
                    onPlayQueue = { item, queue -> viewModel.playMedia(item = item, queue = queue) }
                )

                MainTab.LIVE_TV -> TvGuideScreen(
                    snapshots = channelGuideSnapshots,
                    activeChannelId = playbackState.activeChannel?.channelId,
                    availableGenres = availableChannelGenres,
                    embeddedInTv = true,
                    onClose = { viewModel.selectTab(MainTab.HOME) },
                    onSaveChannel = { viewModel.saveCustomVirtualChannel(it) },
                    onTogglePin = { viewModel.togglePinVirtualChannel(it) },
                    onDeleteChannel = { viewModel.deleteVirtualChannel(it) },
                    onTuneChannel = { viewModel.tuneToChannel(it) },
                    onBuildM3uExport = { viewModel.buildChannelM3uPlaylist() },
                    onBuildXmltvExport = { viewModel.buildChannelXmltvGuide() },
                    iptvSources = iptvSources,
                    iptvGuideRows = iptvGuideRows,
                    dvrRecordings = dvrRecordings,
                    discoveredTuners = discoveredTuners,
                    isDiscoveringTuners = isDiscoveringTuners,
                    isIptvBusy = isIptvBusy,
                    onScanTuners = { viewModel.discoverNetworkTuners() },
                    onProbeManualTuner = { host, cb -> viewModel.probeManualHdHomeRun(host, cb) },
                    onAddTunerDevice = { dev, cb -> viewModel.addHdHomeRunDevice(dev, cb) },
                    onImportIptvFile = { uri -> viewModel.importIptvFile(uri) },
                    onImportIptvRemoteUrl = { name, m3uUrl, xmltvUrl, cb ->
                        viewModel.importIptvRemoteUrl(name, m3uUrl, xmltvUrl, cb)
                    },
                    onRefreshIptvSource = { viewModel.refreshIptvSource(it) },
                    onDeleteIptvSource = { viewModel.deleteIptvSource(it) },
                    onTuneIptvChannel = { ch, nowTitle -> viewModel.tuneToIptvChannel(ch, nowTitle) },
                    onToggleIptvFavorite = { viewModel.toggleIptvChannelFavorite(it) },
                    onRecordIptvNow = { ch, nowTitle -> viewModel.startInstantDvrRecording(ch, nowTitle) },
                    onScheduleDvr = { ch, title, subtitle, startMs, endMs ->
                        viewModel.scheduleDvrRecording(ch, title, subtitle, startMs, endMs)
                    },
                    onStopDvr = { viewModel.stopDvrRecording(it) },
                    onCancelDvr = { viewModel.cancelDvrRecording(it) },
                    onDeleteDvr = { viewModel.deleteDvrRecording(it) },
                    onPlayDvr = { viewModel.playDvrRecording(it) },
                    usbCoaxTuners = detectedUsbCoaxTuners,
                    isScanningUsbCoax = isScanningUsbCoax,
                    usbCoaxStatus = usbCoaxHostStatus,
                    onDetectUsbCoaxTuners = { viewModel.detectHostUsbCoaxTuners() },
                    onScanUsbCoaxToM3u = { devId, std, country, freq, chName, cb ->
                        viewModel.scanHostUsbCoaxToM3u(devId, std, country, freq, chName, cb)
                    },
                    modifier = Modifier.fillMaxSize()
                )

                MainTab.COLLECTIONS -> TvCollectionsGridContent(
                    items = collectionsItems,
                    collectionsFilter = collectionsFilter,
                    onSelectFilter = { viewModel.setCollectionsFilter(it) },
                    onOpenDetails = { viewModel.openMediaDetail(it) }
                )

                MainTab.SETTINGS -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    SettingsScreen(
                        viewModel = viewModel,
                        scrollState = rememberScrollState(),
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 1040.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHomeDashboardContent(
    spotlightItem: MediaItem?,
    continueWatching: List<MediaItem>,
    recentlyAdded: List<MediaItem>,
    allItems: List<MediaItem>,
    connectedServersCount: Int,
    isSyncing: Boolean,
    onFocusItem: (MediaItem) -> Unit,
    onPlayItem: (MediaItem, List<MediaItem>) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onOpenHosts: () -> Unit,
    onSyncAll: () -> Unit
) {
    val s = LocalAppStrings.current
    val movies = remember(allItems) { allItems.filter { it.mediaType == MediaType.MOVIE || it.mediaType == MediaType.VIDEO } }
    val series = remember(allItems) { allItems.filter { it.mediaType == MediaType.SERIES || it.mediaType == MediaType.EPISODE } }
    val audio = remember(allItems) { allItems.filter { it.mediaType == MediaType.AUDIO } }
    val liveStreams = remember(allItems) { allItems.filter { it.mediaType == MediaType.LIVE_STREAM } }
    val games = remember(allItems) { allItems.filter { it.mediaType == MediaType.GAME || it.isEmulatedGame } }
    val favorites = remember(allItems) { allItems.filter { it.isFavorite } }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "tv_hero") {
            TvSpotlightHeroBanner(
                spotlightItem = spotlightItem,
                connectedServersCount = connectedServersCount,
                totalMediaCount = allItems.size,
                isSyncing = isSyncing,
                onPlay = { item -> onPlayItem(item, listOf(item)) },
                onDetails = onOpenDetails,
                onOpenHosts = onOpenHosts,
                onSyncAll = onSyncAll
            )
        }

        if (continueWatching.isNotEmpty()) {
            item(key = "row_continue") {
                TvCarouselSection(
                    title = s.sectionContinueWatching,
                    items = continueWatching,
                    onFocusItem = onFocusItem,
                    onClickItem = onOpenDetails
                )
            }
        }
        if (recentlyAdded.isNotEmpty()) {
            item(key = "row_recent") {
                TvCarouselSection(
                    title = s.sectionRecentlyAdded,
                    items = recentlyAdded,
                    onFocusItem = onFocusItem,
                    onClickItem = onOpenDetails
                )
            }
        }
        if (movies.isNotEmpty()) {
            item(key = "row_movies") {
                TvCarouselSection(
                    title = "Movies & Videos",
                    items = movies,
                    onFocusItem = onFocusItem,
                    onClickItem = onOpenDetails
                )
            }
        }
        if (series.isNotEmpty()) {
            item(key = "row_series") {
                TvCarouselSection(
                    title = "TV Shows & Episodes",
                    items = series,
                    onFocusItem = onFocusItem,
                    onClickItem = onOpenDetails
                )
            }
        }
        if (favorites.isNotEmpty()) {
            item(key = "row_favorites") {
                TvCarouselSection(
                    title = "Favorites",
                    items = favorites,
                    onFocusItem = onFocusItem,
                    onClickItem = onOpenDetails
                )
            }
        }
        if (audio.isNotEmpty()) {
            item(key = "row_audio") {
                TvCarouselSection(
                    title = "Music & Audio",
                    items = audio,
                    onFocusItem = onFocusItem,
                    onClickItem = onOpenDetails
                )
            }
        }
        if (liveStreams.isNotEmpty()) {
            item(key = "row_live") {
                TvCarouselSection(
                    title = "Live Streams",
                    items = liveStreams,
                    onFocusItem = onFocusItem,
                    onClickItem = onOpenDetails
                )
            }
        }
        if (games.isNotEmpty()) {
            item(key = "row_games") {
                TvCarouselSection(
                    title = "Retro Games",
                    items = games,
                    onFocusItem = onFocusItem,
                    onClickItem = onOpenDetails
                )
            }
        }
    }
}

@Composable
private fun TvCarouselSection(
    title: String,
    items: List<MediaItem>,
    onFocusItem: (MediaItem) -> Unit,
    onClickItem: (MediaItem) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        LazyRow(
            contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(items.take(30), key = { it.id }) { item ->
                TvMediaPosterCard(
                    item = item,
                    onFocused = onFocusItem,
                    onClick = onClickItem
                )
            }
        }
    }
}

@Composable
private fun TvLibraryGridContent(
    items: List<MediaItem>,
    mediaTypeFilter: MediaType,
    selectedShowKey: String?,
    isSearchVisible: Boolean,
    onToggleSearch: () -> Unit,
    onOpenFilters: () -> Unit,
    onSelectMediaType: (MediaType) -> Unit,
    onSelectShowKey: (String?) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onPlayQueue: (MediaItem, List<MediaItem>) -> Unit
) {
    val language = LocalAppLanguage.current
    val s = LocalAppStrings.current
    val showGroups = remember(items, mediaTypeFilter) {
        if (mediaTypeFilter == MediaType.SERIES) ShowGroupingEngine.groupTvShows(items) else emptyList()
    }
    val activeShow = remember(showGroups, selectedShowKey) {
        selectedShowKey?.let { key -> showGroups.firstOrNull { it.key == key } }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (activeShow != null) {
                TvActionPillButton(
                    text = activeShow.showName,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    primary = false,
                    onClick = { onSelectShowKey(null) },
                    testTag = "tv_show_back_btn"
                )
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val types = listOf(
                        MediaType.ALL,
                        MediaType.MOVIE,
                        MediaType.SERIES,
                        MediaType.AUDIO,
                        MediaType.LIVE_STREAM,
                        MediaType.GAME
                    )
                    items(types, key = { it.name }) { type ->
                        TvFilterChipPill(
                            label = type.localizedLabel(language),
                            selected = mediaTypeFilter == type,
                            onClick = { onSelectMediaType(type) },
                            testTag = "tv_filter_type_${type.name.lowercase()}"
                        )
                    }
                }
            }

            TvActionPillButton(
                text = if (isSearchVisible) "Hide Search" else "Search",
                icon = Icons.Default.Search,
                primary = false,
                onClick = onToggleSearch,
                testTag = "tv_library_search_btn"
            )
            TvActionPillButton(
                text = s.actionFilter,
                icon = Icons.Default.FilterList,
                primary = false,
                onClick = onOpenFilters,
                testTag = "tv_library_filter_btn"
            )
        }

        if (activeShow != null) {
            val allEpisodes = remember(activeShow) { activeShow.seasons.flatMap { it.episodes } }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 230.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(allEpisodes, key = { it.id }) { ep ->
                    TvMediaPosterCard(
                        item = ep,
                        onClick = { onPlayQueue(ep, allEpisodes) },
                        cardWidth = 240.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else if (mediaTypeFilter == MediaType.SERIES && showGroups.isNotEmpty()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 230.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(showGroups, key = { it.key }) { showGroup ->
                    TvShowFolderCard(
                        showGroup = showGroup,
                        onClick = { onSelectShowKey(showGroup.key) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = s.libraryEmptyTitle,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 230.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items, key = { it.id }) { item ->
                    TvMediaPosterCard(
                        item = item,
                        onClick = onOpenDetails,
                        cardWidth = 240.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun TvCollectionsGridContent(
    items: List<MediaItem>,
    collectionsFilter: CollectionsFilter,
    onSelectFilter: (CollectionsFilter) -> Unit,
    onOpenDetails: (MediaItem) -> Unit
) {
    val language = LocalAppLanguage.current
    val s = LocalAppStrings.current
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(CollectionsFilter.entries, key = { it.name }) { filter ->
                TvFilterChipPill(
                    label = filter.localizedLabel(language),
                    selected = collectionsFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    testTag = "tv_collections_filter_${filter.name.lowercase()}"
                )
            }
        }

        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = s.vaultEmptyTitle,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 230.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items, key = { it.id }) { item ->
                    TvMediaPosterCard(
                        item = item,
                        onClick = onOpenDetails,
                        cardWidth = 240.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
