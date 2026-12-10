package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.remote.GitHubUpdateChecker
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.data.model.MainTab
import com.example.data.model.MediaSortOption
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.i18n.LocalAppStrings
import com.example.emulator.GameEmulatorOverlay
import com.example.player.LootStreamPlayerOverlay
import com.example.player.MiniPlayerBar
import com.example.ui.channels.TvGuideScreen
import com.example.ui.components.DesktopNavigationRail
import com.example.ui.components.ExpressiveFloatingNavBar
import com.example.ui.components.MediaDetailInspectorPanel
import com.example.ui.density.LocalScreenDensityInfo
import com.example.ui.home.HomeTabContent
import com.example.ui.theme.ExpressiveMotion
import com.example.ui.theme.LootStreamAuroraBackground
import com.example.ui.theme.rememberCollapsibleHeaderNestedScrollConnection
import com.example.ui.theme.rememberCollapsibleHeaderState
import com.example.ui.tv.AndroidTvHomeScreen
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.absoluteValue

@Composable
fun HomeScreen(viewModel: LootStreamViewModel) {
    val context = LocalContext.current
    val screenDensityInfo = LocalScreenDensityInfo.current
    val s = LocalAppStrings.current

    val selectedTab by viewModel.selectedTab.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isSearchVisible by viewModel.isSearchVisible.collectAsState()
    val sourceFilter by viewModel.sourceFilter.collectAsState()
    val mediaTypeFilter by viewModel.mediaTypeFilter.collectAsState()
    val selectedShowKey by viewModel.selectedShowKey.collectAsState()
    val watchStatusFilter by viewModel.watchStatusFilter.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()
    val collectionsFilter by viewModel.collectionsFilter.collectAsState()

    val filteredLibraryItems by viewModel.filteredLibraryItems.collectAsState()
    val continueWatchingItems by viewModel.continueWatchingItems.collectAsState()
    val upNextQueueItems by viewModel.upNextQueueItems.collectAsState()
    val recentlyWatchedItems by viewModel.recentlyWatchedItems.collectAsState()
    val collectionsItems by viewModel.collectionsItems.collectAsState()

    val servers by viewModel.servers.collectAsState()
    val stats by viewModel.stats.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()
    val activeEmulatorItem by viewModel.activeEmulatorItem.collectAsState()
    val activeEmulatorEngineOverride by viewModel.activeEmulatorEngineOverride.collectAsState()
    val retroArchConfig by viewModel.retroArchConfig.collectAsState()

    val isSyncing by viewModel.isSyncing.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()

    val selectedMediaDetail by viewModel.selectedMediaDetail.collectAsState()
    val showAddMediaSheet by viewModel.showAddMediaSheet.collectAsState()
    val showHostDialog by viewModel.showHostDialog.collectAsState()
    val showStreamUrlDialog by viewModel.showStreamUrlDialog.collectAsState()
    val showFilterSheet by viewModel.showFilterSheet.collectAsState()
    val showProfileDialog by viewModel.showProfileDialog.collectAsState()
    val showInitialLanguageDialog by viewModel.showInitialLanguageDialog.collectAsState()
    val showOnboardingDialog by viewModel.showOnboardingDialog.collectAsState()

    val cardDensity by viewModel.cardDensity.collectAsState()
    val showDurationBadge by viewModel.showDurationBadge.collectAsState()
    val showResumeBar by viewModel.showResumeBar.collectAsState()
    val isAnimationsEnabled by viewModel.isAnimationsEnabled.collectAsState()
    val isLowEndOptimization by viewModel.isLowEndOptimization.collectAsState()
    val hostProfiles by viewModel.hostProfiles.collectAsState()
    val activeHostProfile by viewModel.activeHostProfile.collectAsState()
    val serverOnlineStatus by viewModel.serverOnlineStatus.collectAsState()
    val isProfileActionBusy by viewModel.isProfileActionBusy.collectAsState()
    val profileDialogError by viewModel.profileDialogError.collectAsState()
    val appLanguage by viewModel.appLanguage.collectAsState()
    val appUpdateState by viewModel.appUpdateState.collectAsState()
    val dismissedUpdateVersion by viewModel.dismissedUpdateVersion.collectAsState()
    val isOfflineModeEnabled by viewModel.isOfflineModeEnabled.collectAsState()
    val activeDownloads by viewModel.activeDownloads.collectAsState()
    val channelGuideSnapshots by viewModel.channelGuideSnapshots.collectAsState()
    val showTvGuideScreen by viewModel.showTvGuideScreen.collectAsState()
    val allMediaItems by viewModel.allMediaItems.collectAsState()
    val availableChannelGenres = remember(allMediaItems) {
        allMediaItems.flatMap { it.genres }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sorted()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPendingInstallPermission(autoLaunchIfGranted = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importLocalMedia(uris)
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            viewModel.importLocalMedia(uris)
        }
    }

    val launchGalleryPicker: () -> Unit = {
        videoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    val launchDocumentPicker: () -> Unit = {
        documentPickerLauncher.launch(arrayOf("*/*"))
    }

    val activeFilterCount = remember(sourceFilter, mediaTypeFilter, watchStatusFilter, sortOption) {
        var count = 0
        if (sourceFilter != MediaSourceType.ALL) count++
        if (mediaTypeFilter != MediaType.ALL) count++
        if (watchStatusFilter != null) count++
        if (sortOption != MediaSortOption.RECENTLY_PLAYED) count++
        count
    }

    val reducedMotion = !isAnimationsEnabled || isLowEndOptimization
    val borderBeamAngle = rememberAnimatedBeamAngle(enabled = !reducedMotion)

    val tabs = remember { MainTab.entries }
    val pagerState = rememberPagerState(
        initialPage = tabs.indexOf(selectedTab).coerceAtLeast(0),
        pageCount = { tabs.size }
    )

    LaunchedEffect(pagerState.currentPage) {
        val tab = tabs[pagerState.currentPage]
        if (tab != selectedTab) viewModel.selectTab(tab)
    }
    LaunchedEffect(selectedTab) {
        val targetIndex = tabs.indexOf(selectedTab)
        if (targetIndex >= 0 && targetIndex != pagerState.currentPage) {
            if (reducedMotion || abs(targetIndex - pagerState.currentPage) > 1) {
                pagerState.scrollToPage(targetIndex)
            } else {
                pagerState.animateScrollToPage(targetIndex)
            }
        }
    }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(3500L)
            viewModel.dismissStatusMessage()
        }
    }

    LaunchedEffect(errorMessage) {
        if (errorMessage != null) {
            delay(4500L)
            viewModel.dismissErrorMessage()
        }
    }

    val homeListState = rememberLazyListState()
    val libraryListState = rememberLazyListState()
    val upNextListState = rememberLazyListState()
    val collectionsListState = rememberLazyListState()
    val libraryGridState = rememberLazyGridState()
    val collectionsGridState = rememberLazyGridState()
    val settingsScrollState = rememberScrollState()

    val collapsibleHeaderState = rememberCollapsibleHeaderState(reducedMotion = reducedMotion)
    val currentTab = tabs[pagerState.currentPage]
    val canCollapseCurrentTab = when (currentTab) {
        MainTab.HOME -> homeListState.canScrollForward || homeListState.canScrollBackward
        MainTab.LIBRARY -> if (screenDensityInfo.gridColumns > 1) {
            libraryGridState.canScrollForward || libraryGridState.canScrollBackward
        } else {
            libraryListState.canScrollForward || libraryListState.canScrollBackward
        }
        MainTab.UP_NEXT -> upNextListState.canScrollForward || upNextListState.canScrollBackward
        MainTab.COLLECTIONS -> if (screenDensityInfo.gridColumns > 1) {
            collectionsGridState.canScrollForward || collectionsGridState.canScrollBackward
        } else {
            collectionsListState.canScrollForward || collectionsListState.canScrollBackward
        }
        MainTab.SETTINGS -> settingsScrollState.maxValue > 0
    }

    LaunchedEffect(currentTab, isSearchVisible) { collapsibleHeaderState.expandAnimated() }
    LaunchedEffect(canCollapseCurrentTab) {
        if (!canCollapseCurrentTab) collapsibleHeaderState.expandAnimated()
    }

    val collapsibleTopBarConnection = rememberCollapsibleHeaderNestedScrollConnection(
        state = collapsibleHeaderState,
        canCollapseProvider = { !isSearchVisible && canCollapseCurrentTab }
    )

    val isTelevisionMode = screenDensityInfo.isTelevision
    val isDesktopMode = screenDensityInfo.isDesktopMode
    val useDockedInspector = screenDensityInfo.widthDp >= 1000 && !isTelevisionMode
    var isDesktopRailExpanded by rememberSaveable { mutableStateOf(screenDensityInfo.widthDp >= 1100) }
    val searchFocusRequester = remember { FocusRequester() }
    val subtitleDialogItem by viewModel.subtitleDialogItem.collectAsState()
    val showRetroArchDialog by viewModel.showRetroArchDialog.collectAsState()
    val showWatchStatisticsDialog by viewModel.showWatchStatisticsDialog.collectAsState()

    val isAnyModalOpen = showInitialLanguageDialog ||
        showOnboardingDialog ||
        showProfileDialog ||
        showAddMediaSheet ||
        showHostDialog ||
        showStreamUrlDialog ||
        showFilterSheet ||
        subtitleDialogItem != null ||
        showRetroArchDialog ||
        showWatchStatisticsDialog ||
        (!useDockedInspector && selectedMediaDetail != null)

    LaunchedEffect(isSearchVisible) {
        if (isSearchVisible) {
            delay(60L)
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    BackHandler(
        enabled = !playbackState.isPlayerExpanded && activeEmulatorItem == null &&
            (isSearchVisible ||
                (useDockedInspector && selectedMediaDetail != null) ||
                (selectedTab == MainTab.LIBRARY && selectedShowKey != null) ||
                selectedTab != MainTab.HOME)
    ) {
        when {
            isSearchVisible -> viewModel.setSearchVisible(false)
            useDockedInspector && selectedMediaDetail != null -> viewModel.dismissMediaDetail()
            selectedTab == MainTab.LIBRARY && selectedShowKey != null -> viewModel.selectShowKey(null)
            selectedTab != MainTab.HOME -> viewModel.selectTab(MainTab.HOME)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (playbackState.isPlayerExpanded || activeEmulatorItem != null) return@onPreviewKeyEvent false

                val hasCommandModifier = keyEvent.isCtrlPressed || keyEvent.isMetaPressed
                if (hasCommandModifier && keyEvent.key == Key.F) {
                    if (!isAnyModalOpen) {
                        viewModel.selectTab(MainTab.LIBRARY)
                        viewModel.setSearchVisible(true)
                        return@onPreviewKeyEvent true
                    }
                }

                when (keyEvent.key) {
                    Key.Escape -> {
                        when {
                            showFilterSheet -> { viewModel.setShowFilterSheet(false); true }
                            showAddMediaSheet -> { viewModel.setShowAddMediaSheet(false); true }
                            showStreamUrlDialog -> { viewModel.setShowStreamUrlDialog(false); true }
                            showHostDialog -> { viewModel.setShowHostDialog(false); true }
                            showProfileDialog -> { viewModel.setShowProfileDialog(false); true }
                            showTvGuideScreen -> { viewModel.setShowTvGuideScreen(false); true }
                            selectedMediaDetail != null -> { viewModel.dismissMediaDetail(); true }
                            isSearchVisible -> { viewModel.setSearchVisible(false); true }
                            currentTab == MainTab.LIBRARY && selectedShowKey != null -> { viewModel.selectShowKey(null); true }
                            else -> false
                        }
                    }
                    Key.F5 -> {
                        viewModel.syncAllServers()
                        true
                    }
                    Key.Slash -> {
                        if (!isSearchVisible && !isAnyModalOpen) {
                            viewModel.selectTab(MainTab.LIBRARY)
                            viewModel.setSearchVisible(true)
                            true
                        } else false
                    }
                    Key.R -> {
                        if ((!isSearchVisible || hasCommandModifier) && !isAnyModalOpen) {
                            viewModel.syncAllServers()
                            true
                        } else false
                    }
                    Key.Spacebar -> {
                        if (playbackState.hasActiveMedia && !isSearchVisible && !isAnyModalOpen && currentTab != MainTab.SETTINGS) {
                            viewModel.playbackController.togglePlayPause()
                            true
                        } else false
                    }
                    Key.One, Key.Two, Key.Three, Key.Four, Key.Five -> {
                        if ((!isSearchVisible || hasCommandModifier) && !isAnyModalOpen) {
                            val tab = when (keyEvent.key) {
                                Key.One -> MainTab.HOME
                                Key.Two -> MainTab.LIBRARY
                                Key.Three -> MainTab.UP_NEXT
                                Key.Four -> MainTab.COLLECTIONS
                                Key.Five -> MainTab.SETTINGS
                                else -> currentTab
                            }
                            viewModel.selectTab(tab)
                            true
                        } else false
                    }
                    else -> false
                }
            }
    ) {
        LootStreamAuroraBackground(modifier = Modifier.fillMaxSize())
        if (isTelevisionMode) {
            AndroidTvHomeScreen(
                viewModel = viewModel,
                modifier = Modifier.fillMaxSize()
            )
        } else {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            bottomBar = {
                if (isDesktopMode) {
                    if (playbackState.hasActiveMedia && !playbackState.isPlayerExpanded) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MiniPlayerBar(
                                state = playbackState,
                                onExpand = { viewModel.playbackController.expandPlayer() },
                                onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
                                onSkipNext = { viewModel.playbackController.skipNext() },
                                onClose = { viewModel.playbackController.stopAndClose() },
                                modifier = Modifier.widthIn(max = 680.dp)
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.45f),
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.78f)
                                    )
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedVisibility(
                            visible = playbackState.hasActiveMedia && !playbackState.isPlayerExpanded,
                            enter = ExpressiveMotion.expressiveExpandEnter(reducedMotion),
                            exit = ExpressiveMotion.expressiveCollapseExit(reducedMotion)
                        ) {
                            MiniPlayerBar(
                                state = playbackState,
                                onExpand = { viewModel.playbackController.expandPlayer() },
                                onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
                                onSkipNext = { viewModel.playbackController.skipNext() },
                                onClose = { viewModel.playbackController.stopAndClose() }
                            )
                        }

                        ExpressiveFloatingNavBar(
                            selectedTab = currentTab,
                            onTabSelected = { viewModel.selectTab(it) },
                            vaultCount = stats.favoritesCount,
                            upNextCount = stats.continueWatchingCount,
                            isLowEndOptimization = isLowEndOptimization
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize()) {
                if (isDesktopMode) {
                    DesktopNavigationRail(
                        selectedTab = currentTab,
                        isExpanded = isDesktopRailExpanded,
                        onToggleExpanded = { isDesktopRailExpanded = !isDesktopRailExpanded },
                        onTabSelected = {
                            viewModel.setShowTvGuideScreen(false)
                            viewModel.selectTab(it)
                        },
                        activeHostProfile = activeHostProfile,
                        connectedServersCount = stats.connectedServersCount,
                        isSyncing = isSyncing,
                        vaultCount = stats.favoritesCount,
                        upNextCount = stats.continueWatchingCount,
                        onOpenProfile = { viewModel.setShowProfileDialog(true) },
                        onOpenHosts = { viewModel.setShowHostDialog(true) },
                        onSyncAll = { viewModel.syncAllServers() },
                        tvChannelCount = channelGuideSnapshots.count { it.nowPlaying != null },
                        isTvGuideOpen = showTvGuideScreen,
                        onOpenTvGuide = { viewModel.setShowTvGuideScreen(true) }
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(top = innerPadding.calculateTopPadding())
                        .nestedScroll(collapsibleTopBarConnection)
                ) {
                    HomeTopBarChrome(
                        currentTab = currentTab,
                        activeHostProfile = activeHostProfile,
                        reducedMotion = reducedMotion,
                        collapsibleHeaderState = collapsibleHeaderState,
                        isSearchExpanded = isSearchVisible,
                        searchQuery = searchQuery,
                        activeFilterCount = activeFilterCount,
                        connectedServersCount = stats.connectedServersCount,
                        isSyncing = isSyncing,
                        isLowEndOptimization = isLowEndOptimization,
                        statusMessage = statusMessage,
                        errorMessage = errorMessage,
                        appUpdateState = appUpdateState,
                        dismissedUpdateVersion = dismissedUpdateVersion,
                        onOpenProfile = { viewModel.setShowProfileDialog(true) },
                        onToggleSearch = {
                            if (currentTab == MainTab.SETTINGS || currentTab == MainTab.HOME) {
                                viewModel.selectTab(MainTab.LIBRARY)
                                viewModel.setSearchVisible(true)
                            } else {
                                viewModel.setSearchVisible(!isSearchVisible)
                            }
                        },
                        onFilterClick = {
                            if (currentTab == MainTab.SETTINGS || currentTab == MainTab.HOME) {
                                viewModel.selectTab(MainTab.LIBRARY)
                            }
                            viewModel.setShowFilterSheet(true)
                        },
                        onAddMediaClick = { viewModel.setShowAddMediaSheet(true) },
                        onDismissStatusBanner = { viewModel.dismissStatusMessage() },
                        onDismissErrorBanner = { viewModel.dismissErrorMessage() },
                        onDownloadAndInstallUpdate = { release -> viewModel.downloadAndInstallUpdate(release) },
                        onInstallReadyApk = { viewModel.launchPendingApkInstall() },
                        onOpenUnknownSourcesSettings = {
                            runCatching {
                                context.startActivity(GitHubUpdateChecker.createUnknownSourcesSettingsIntent(context))
                            }
                        },
                        onOpenUpdateRelease = { release ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.releaseUrl)))
                            }
                        },
                        onDismissUpdateBanner = { tag -> viewModel.dismissAvailableUpdate(tag) },
                        isOfflineModeEnabled = isOfflineModeEnabled,
                        downloadedCount = stats.downloadedCount,
                        onToggleOfflineMode = { viewModel.setOfflineModeEnabled(!isOfflineModeEnabled) }
                    )

                    AnimatedVisibility(
                        visible = isSearchVisible && currentTab != MainTab.SETTINGS,
                        enter = ExpressiveMotion.expressiveExpandEnter(reducedMotion),
                        exit = ExpressiveMotion.expressiveCollapseExit(reducedMotion)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = screenDensityInfo.adaptiveHorizontalPadding, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { viewModel.updateSearchQuery(it) },
                                placeholder = {
                                    Text(
                                        s.searchPlaceholder,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = screenDensityInfo.maxContentWidth)
                                    .focusRequester(searchFocusRequester)
                                    .testTag("search_text_input"),
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                                ),
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { viewModel.updateSearchQuery("") },
                                            modifier = Modifier.testTag("clear_search_button")
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Clear search",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }

                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = if (isLowEndOptimization) 0 else 1,
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .testTag("main_horizontal_pager")
                ) { page ->
                    val pageModifier = if (!reducedMotion) {
                        val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                            .absoluteValue
                            .coerceIn(0f, 1f)
                        if (pageOffset > 0.001f) {
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val pageScale = lerp(1f, 0.95f, pageOffset)
                                    scaleX = pageScale
                                    scaleY = pageScale
                                    alpha = lerp(1f, 0.72f, pageOffset)
                                    translationY = lerp(0f, 14f, pageOffset)
                                }
                        } else {
                            Modifier.fillMaxSize()
                        }
                    } else {
                        Modifier.fillMaxSize()
                    }

                    Box(modifier = pageModifier) {
                        when (tabs[page]) {
                            MainTab.HOME -> HomeTabContent(
                                continueWatchingItems = continueWatchingItems,
                                servers = servers,
                                serverOnlineStatus = serverOnlineStatus,
                                stats = stats,
                                isSyncing = isSyncing,
                                listState = homeListState,
                                onRefresh = { viewModel.syncAllServers() },
                                onItemClick = { viewModel.openMediaDetail(it) },
                                onPlayClick = { item, queue ->
                                    viewModel.playMedia(item = item, queue = queue)
                                },
                                onOpenLibrary = { viewModel.selectTab(MainTab.LIBRARY) },
                                onOpenHostDialog = { viewModel.setShowHostDialog(true) },
                                onImportLocalMedia = { viewModel.setShowAddMediaSheet(true) },
                                onOpenStreamUrlDialog = { viewModel.setShowStreamUrlDialog(true) },
                                onSyncAllServers = { viewModel.syncAllServers() },
                                channelGuideSnapshots = channelGuideSnapshots,
                                onOpenTvGuide = { viewModel.setShowTvGuideScreen(true) },
                                onTuneChannel = { viewModel.tuneToChannel(it) }
                            )

                            MainTab.LIBRARY -> MediaLibraryTabContent(
                                items = filteredLibraryItems,
                                sourceFilter = sourceFilter,
                                mediaTypeFilter = mediaTypeFilter,
                                selectedShowKey = selectedShowKey,
                                watchStatusFilter = watchStatusFilter,
                                sortOption = sortOption,
                                cardDensity = cardDensity,
                                showDurationBadge = showDurationBadge,
                                showResumeBar = showResumeBar,
                                isSyncing = isSyncing,
                                isAnimationsEnabled = isAnimationsEnabled,
                                isLowEndOptimization = isLowEndOptimization,
                                beamAngle = borderBeamAngle,
                                screenDensityInfo = screenDensityInfo,
                                listState = libraryListState,
                                gridState = libraryGridState,
                                onRefresh = { viewModel.syncAllServers() },
                                onSelectSource = { viewModel.setSourceFilter(it) },
                                onSelectMediaType = { viewModel.setMediaTypeFilter(it) },
                                onSelectShowKey = { viewModel.selectShowKey(it) },
                                onOpenFilterSheet = { viewModel.setShowFilterSheet(true) },
                                onResetFilters = { viewModel.resetLibraryFilters() },
                                onOpenAddMedia = { viewModel.setShowAddMediaSheet(true) },
                                onOpenHostDialog = { viewModel.setShowHostDialog(true) },
                                onImportLocalMedia = launchDocumentPicker,
                                onItemClick = { viewModel.openMediaDetail(it) },
                                onPlayClick = { item ->
                                    viewModel.playMedia(item = item, queue = filteredLibraryItems)
                                },
                                onPlayQueue = { item, queue ->
                                    viewModel.playMedia(item = item, queue = queue)
                                },
                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                onToggleWatchlist = { viewModel.toggleWatchlist(it) },
                                retroArchConfig = retroArchConfig,
                                onSelectEngineMode = { viewModel.setEmulatorEngineMode(it) },
                                onOpenRetroArchLoader = { viewModel.openRetroArchCoreLoader(it) },
                                onCreateSubtitles = { viewModel.openCreateSubtitles(it) },
                                activeDownloads = activeDownloads,
                                isOfflineModeEnabled = isOfflineModeEnabled,
                                onToggleOfflineMode = { viewModel.setOfflineModeEnabled(!isOfflineModeEnabled) },
                                onDownloadItem = { viewModel.downloadMediaItem(it) },
                                onDownloadSeason = { viewModel.downloadMediaItems(it, "episodes") },
                                onCancelDownload = { viewModel.cancelMediaDownload(it.id) },
                                onRemoveDownload = { viewModel.removeOfflineDownload(it) }
                            )

                            MainTab.UP_NEXT -> UpNextTimelineTabContent(
                                continueWatchingItems = continueWatchingItems,
                                queueItems = upNextQueueItems,
                                recentlyWatchedItems = recentlyWatchedItems,
                                cardDensity = cardDensity,
                                showDurationBadge = showDurationBadge,
                                showResumeBar = showResumeBar,
                                isSyncing = isSyncing,
                                isAnimationsEnabled = isAnimationsEnabled,
                                isLowEndOptimization = isLowEndOptimization,
                                beamAngle = borderBeamAngle,
                                listState = upNextListState,
                                onRefresh = { viewModel.syncAllServers() },
                                onItemClick = { viewModel.openMediaDetail(it) },
                                onPlayClick = { item, queue ->
                                    viewModel.playMedia(item = item, queue = queue)
                                },
                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                onToggleWatchlist = { viewModel.toggleWatchlist(it) },
                                activeDownloads = activeDownloads,
                                onDownloadItem = { viewModel.downloadMediaItem(it) },
                                onCancelDownload = { viewModel.cancelMediaDownload(it.id) },
                                onRemoveDownload = { viewModel.removeOfflineDownload(it) }
                            )

                            MainTab.COLLECTIONS -> CollectionsTabContent(
                                items = collectionsItems,
                                stats = stats,
                                collectionsFilter = collectionsFilter,
                                cardDensity = cardDensity,
                                showDurationBadge = showDurationBadge,
                                showResumeBar = showResumeBar,
                                isAnimationsEnabled = isAnimationsEnabled,
                                isLowEndOptimization = isLowEndOptimization,
                                beamAngle = borderBeamAngle,
                                screenDensityInfo = screenDensityInfo,
                                listState = collectionsListState,
                                gridState = collectionsGridState,
                                onSelectFilter = { viewModel.setCollectionsFilter(it) },
                                onItemClick = { viewModel.openMediaDetail(it) },
                                onPlayClick = { item ->
                                    viewModel.playMedia(item = item, queue = collectionsItems)
                                },
                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                onToggleWatchlist = { viewModel.toggleWatchlist(it) },
                                activeDownloads = activeDownloads,
                                onDownloadItem = { viewModel.downloadMediaItem(it) },
                                onCancelDownload = { viewModel.cancelMediaDownload(it.id) },
                                onRemoveDownload = { viewModel.removeOfflineDownload(it) },
                                onOpenWatchStats = { viewModel.setShowWatchStatisticsDialog(true) }
                            )

                            MainTab.SETTINGS -> SettingsScreen(
                                viewModel = viewModel,
                                scrollState = settingsScrollState,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
                }

                AnimatedVisibility(
                    visible = useDockedInspector && selectedMediaDetail != null && currentTab != MainTab.SETTINGS,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    val inspected = selectedMediaDetail
                    if (inspected != null) {
                        val enrichingItemId by viewModel.enrichingItemId.collectAsState()
                        Box(
                            modifier = Modifier
                                .width(396.dp)
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .padding(top = 10.dp, end = 16.dp, bottom = 18.dp)
                        ) {
                            MediaDetailInspectorPanel(
                                item = inspected,
                                isRefreshingMetadata = enrichingItemId == inspected.id,
                                onRefreshMetadata = { viewModel.refreshItemMetadata(inspected) },
                                onBrowseSeasons = {
                                    viewModel.dismissMediaDetail()
                                    viewModel.openShowSeasons(inspected)
                                },
                                onDismiss = { viewModel.dismissMediaDetail() },
                                onPlayClick = { fromBeginning ->
                                    viewModel.dismissMediaDetail()
                                    viewModel.playMedia(item = inspected, startFromBeginning = fromBeginning)
                                },
                                onOpenRetroArch = {
                                    viewModel.dismissMediaDetail()
                                    viewModel.openRetroArchCoreLoader(inspected)
                                },
                                onToggleFavorite = { viewModel.toggleFavorite(inspected) },
                                onToggleWatchlist = { viewModel.toggleWatchlist(inspected) },
                                onUpdateWatchStatus = { status -> viewModel.updateWatchStatus(inspected, status) },
                                onDeleteItem = { viewModel.deleteMediaItem(inspected) },
                                onOpenCreateSubtitles = { viewModel.openCreateSubtitles(inspected) },
                                downloadProgress = activeDownloads[inspected.id],
                                onDownloadOffline = { viewModel.downloadMediaItem(inspected) },
                                onCancelDownload = { viewModel.cancelMediaDownload(inspected.id) },
                                onRemoveOfflineDownload = { viewModel.removeOfflineDownload(inspected) },
                                isDockedSidePane = true,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
        }

        AnimatedVisibility(
            visible = !isTelevisionMode && showTvGuideScreen,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 }
        ) {
            TvGuideScreen(
                snapshots = channelGuideSnapshots,
                activeChannelId = playbackState.activeChannel?.channelId,
                availableGenres = availableChannelGenres,
                embeddedInTv = false,
                onClose = { viewModel.setShowTvGuideScreen(false) },
                onSaveChannel = { viewModel.saveCustomVirtualChannel(it) },
                onTogglePin = { viewModel.togglePinVirtualChannel(it) },
                onDeleteChannel = { viewModel.deleteVirtualChannel(it) },
                onTuneChannel = { viewModel.tuneToChannel(it) },
                onBuildM3uExport = { viewModel.buildChannelM3uPlaylist() },
                onBuildXmltvExport = { viewModel.buildChannelXmltvGuide() }
            )
        }

        HomeDialogsOverlay(
            viewModel = viewModel,
            appLanguage = appLanguage,
            showInitialLanguageDialog = showInitialLanguageDialog,
            showOnboardingDialog = showOnboardingDialog,
            showProfileDialog = showProfileDialog,
            showAddMediaSheet = showAddMediaSheet,
            showHostDialog = showHostDialog,
            showStreamUrlDialog = showStreamUrlDialog,
            showFilterSheet = showFilterSheet,
            selectedMediaDetail = selectedMediaDetail,
            hostProfiles = hostProfiles,
            activeHostProfile = activeHostProfile,
            serverOnlineStatus = serverOnlineStatus,
            isProfileActionBusy = isProfileActionBusy,
            profileDialogError = profileDialogError,
            stats = stats,
            servers = servers,
            isSyncing = isSyncing,
            sourceFilter = sourceFilter,
            mediaTypeFilter = mediaTypeFilter,
            watchStatusFilter = watchStatusFilter,
            sortOption = sortOption,
            renderMediaDetailModal = !(useDockedInspector && currentTab != MainTab.SETTINGS),
            onPickGalleryVideos = launchGalleryPicker,
            onImportDocumentFiles = launchDocumentPicker
        )

        AnimatedVisibility(
            visible = playbackState.isPlayerExpanded && playbackState.hasActiveMedia,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            LootStreamPlayerOverlay(
                state = playbackState,
                player = viewModel.playbackController.player,
                onMinimize = { viewModel.playbackController.minimizePlayer() },
                onClose = { viewModel.playbackController.stopAndClose() },
                onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
                onSeekTo = { viewModel.playbackController.seekTo(it) },
                onSeekBy = { viewModel.playbackController.seekBy(it) },
                onSkipNext = { viewModel.playbackController.skipNext() },
                onSkipPrevious = { viewModel.playbackController.skipPrevious() },
                onCycleSpeed = { viewModel.playbackController.cyclePlaybackSpeed() },
                onCycleResizeMode = { viewModel.playbackController.cycleResizeMode() },
                onCycleTranscodePreset = { viewModel.cyclePlayerTranscodePreset() },
                onSwitchToHardwareTranscode = { viewModel.fallbackToHardwareTranscode() },
                onRetry = { viewModel.playbackController.retryCurrent() },
                onToggleSubtitles = { viewModel.playbackController.toggleSubtitles() },
                onOpenCreateSubtitles = {
                    playbackState.currentItem?.let { current ->
                        viewModel.openCreateSubtitles(current, playbackState.positionMs)
                    }
                },
                onChannelUp = { viewModel.surfChannel(1) },
                onChannelDown = { viewModel.surfChannel(-1) }
            )
        }

        AnimatedVisibility(
            visible = activeEmulatorItem != null,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            val gameItem = activeEmulatorItem
            if (gameItem != null) {
                val hostServer = servers.firstOrNull { it.id == gameItem.serverId }
                GameEmulatorOverlay(
                    item = gameItem,
                    server = hostServer,
                    preferences = viewModel.preferences,
                    initialEngineOverride = activeEmulatorEngineOverride,
                    onClose = { viewModel.closeEmulator() }
                )
            }
        }
    }
}
