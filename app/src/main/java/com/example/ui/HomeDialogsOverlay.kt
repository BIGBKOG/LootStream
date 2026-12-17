package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.HostProfile
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaLibraryStats
import com.example.data.model.MediaSortOption
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.WatchStatus
import com.example.emulator.EmulatorSaveStore
import com.example.emulator.RetroArchCoreDialog
import com.example.emulator.RomSystem
import com.example.i18n.AppLanguage
import com.example.ui.components.AddMediaActionSheet
import com.example.ui.components.AddStreamUrlDialog
import com.example.ui.components.ConnectionHealthDialog
import com.example.ui.components.CreateSubtitlesDialog
import com.example.ui.components.HostProfilesDialog
import com.example.ui.components.HostServerDialog
import com.example.ui.components.InitialLanguageDialog
import com.example.ui.components.MediaDetailDialog
import com.example.ui.components.MediaFilterSortSheet
import com.example.ui.components.OnboardingWalkthroughDialog
import com.example.ui.components.WatchStatisticsDialog

@Composable
internal fun HomeDialogsOverlay(
    viewModel: LootStreamViewModel,
    appLanguage: AppLanguage,
    showInitialLanguageDialog: Boolean,
    showOnboardingDialog: Boolean,
    showProfileDialog: Boolean,
    showAddMediaSheet: Boolean,
    showHostDialog: Boolean,
    showStreamUrlDialog: Boolean,
    showFilterSheet: Boolean,
    selectedMediaDetail: MediaItem?,
    hostProfiles: List<HostProfile>,
    activeHostProfile: HostProfile?,
    serverOnlineStatus: Map<String, Boolean>,
    isProfileActionBusy: Boolean,
    profileDialogError: String?,
    stats: MediaLibraryStats,
    servers: List<HostServerConfig>,
    isSyncing: Boolean,
    sourceFilter: MediaSourceType,
    mediaTypeFilter: MediaType,
    watchStatusFilter: WatchStatus?,
    sortOption: MediaSortOption,
    renderMediaDetailModal: Boolean = true,
    onPickGalleryVideos: () -> Unit,
    onImportDocumentFiles: () -> Unit
) {
    if (showFilterSheet) {
        MediaFilterSortSheet(
            sourceFilter = sourceFilter,
            mediaTypeFilter = mediaTypeFilter,
            watchStatusFilter = watchStatusFilter,
            sortOption = sortOption,
            onSelectSource = { viewModel.setSourceFilter(it) },
            onSelectMediaType = { viewModel.setMediaTypeFilter(it) },
            onSelectWatchStatus = { viewModel.setWatchStatusFilter(it) },
            onSelectSort = { viewModel.setSortOption(it) },
            onReset = { viewModel.resetLibraryFilters() },
            onDismiss = { viewModel.setShowFilterSheet(false) }
        )
    }

    if (showAddMediaSheet) {
        AddMediaActionSheet(
            onDismiss = { viewModel.setShowAddMediaSheet(false) },
            onPickGalleryVideos = onPickGalleryVideos,
            onImportDocumentFiles = onImportDocumentFiles,
            onAddStreamUrl = { viewModel.setShowStreamUrlDialog(true) },
            onConnectHost = { viewModel.setShowHostDialog(true) },
            onOpenIptvDvr = { viewModel.setShowTvGuideScreen(true) }
        )
    }

    if (showHostDialog) {
        val discoveredHosts by viewModel.discoveredHosts.collectAsState()
        val isDiscoveringHosts by viewModel.isDiscoveringHosts.collectAsState()
        val tailscaleRemoteEnabled by viewModel.isTailscaleRemoteEnabled.collectAsState()
        val savedRemoteTailscaleUrl by viewModel.remoteTailscaleUrl.collectAsState()
        val hostTranscodeCaps by viewModel.hostTranscodeCapabilities.collectAsState()
        val serverConnectionHealth by viewModel.serverConnectionHealth.collectAsState()
        val unifiedLibraryResult by viewModel.unifiedLibraryResult.collectAsState()
        val unifyMultiHostLibrary by viewModel.unifyMultiHostLibrary.collectAsState()
        val dedupeUnifiedTitles by viewModel.dedupeUnifiedTitles.collectAsState()
        HostServerDialog(
            servers = servers,
            serverOnlineStatus = serverOnlineStatus,
            serverConnectionHealth = serverConnectionHealth,
            hostTranscodeCapabilities = hostTranscodeCaps,
            discoveredHosts = discoveredHosts,
            isDiscoveringHosts = isDiscoveringHosts,
            isSyncing = isSyncing,
            initialTailscaleEnabled = tailscaleRemoteEnabled,
            initialRemoteUrl = savedRemoteTailscaleUrl,
            unifiedHostCount = unifiedLibraryResult.combinedHostCount,
            unifyMultiHostLibrary = unifyMultiHostLibrary,
            dedupeUnifiedTitles = dedupeUnifiedTitles,
            onToggleUnifyMultiHost = { viewModel.setUnifyMultiHostLibrary(it) },
            onToggleDedupeUnified = { viewModel.setDedupeUnifiedTitles(it) },
            onTailscaleToggleChanged = { viewModel.setTailscaleRemoteEnabled(it) },
            onRemoteUrlChanged = { viewModel.setRemoteTailscaleUrl(it) },
            onDismiss = { viewModel.setShowHostDialog(false) },
            onDiscoverHosts = { viewModel.discoverWifiHosts() },
            onProbeServersStatus = { viewModel.probeServersStatus() },
            onRunSpeedTest = { serverId -> viewModel.runConnectionSpeedTest(serverId, includeSpeedTest = true) },
            onConnectQuickCode = { code, preferredUrl, remoteUrl, onDone ->
                viewModel.connectWithSixDigitCode(code, preferredUrl, remoteUrl, onDone)
            },
            onConnectQrPayload = { rawQr, onDone ->
                viewModel.connectFromQrPayload(rawQr, onDone)
            },
            onConnect = { url, remoteUrl, pin, onDone ->
                viewModel.connectHostServer(url, pin, remoteUrl, onDone)
            },
            onSyncServer = { viewModel.syncServer(it) },
            onRemoveServer = { viewModel.removeServer(it) }
        )
    }

    if (showStreamUrlDialog) {
        AddStreamUrlDialog(
            onDismiss = { viewModel.setShowStreamUrlDialog(false) },
            onAddStream = { title, streamUrl, mediaType, posterUrl ->
                viewModel.addDirectStreamUrl(
                    title = title,
                    streamUrl = streamUrl,
                    mediaType = mediaType,
                    posterUrl = posterUrl,
                    onSuccess = { viewModel.setShowStreamUrlDialog(false) }
                )
            }
        )
    }

    if (renderMediaDetailModal) {
        val unifiedSourcesByItemId by viewModel.unifiedSourcesByItemId.collectAsState()
        selectedMediaDetail?.let { item ->
        val enrichingItemId by viewModel.enrichingItemId.collectAsState()
        val activeDownloads by viewModel.activeDownloads.collectAsState()
        MediaDetailDialog(
            item = item,
            isRefreshingMetadata = enrichingItemId == item.id,
            onRefreshMetadata = { viewModel.refreshItemMetadata(item) },
            onBrowseSeasons = {
                viewModel.dismissMediaDetail()
                viewModel.openShowSeasons(item)
            },
            onDismiss = { viewModel.dismissMediaDetail() },
            onPlayClick = { fromBeginning ->
                viewModel.dismissMediaDetail()
                viewModel.playMedia(item = item, startFromBeginning = fromBeginning)
            },
            onOpenRetroArch = {
                viewModel.dismissMediaDetail()
                viewModel.openRetroArchCoreLoader(item)
            },
            onToggleFavorite = { viewModel.toggleFavorite(item) },
            onToggleWatchlist = { viewModel.toggleWatchlist(item) },
            onUpdateWatchStatus = { status -> viewModel.updateWatchStatus(item, status) },
            onDeleteItem = { viewModel.deleteMediaItem(item) },
            onOpenCreateSubtitles = { viewModel.openCreateSubtitles(item) },
            downloadProgress = activeDownloads[item.id],
            onDownloadOffline = { viewModel.downloadMediaItem(item) },
            onCancelDownload = { viewModel.cancelMediaDownload(item.id) },
            onRemoveOfflineDownload = { viewModel.removeOfflineDownload(item) },
            unifiedSources = unifiedSourcesByItemId[item.id].orEmpty(),
            onPlayUnifiedSource = { source ->
                viewModel.dismissMediaDetail()
                viewModel.playFromUnifiedSource(source)
            }
        )
        }
    }

    val subtitleDialogItem by viewModel.subtitleDialogItem.collectAsState()
    subtitleDialogItem?.let { subItem ->
        val initialPos by viewModel.subtitleDialogInitialPosMs.collectAsState()
        val draftScript by viewModel.subtitleDraftText.collectAsState()
        val isSubBusy by viewModel.isSubtitleBusy.collectAsState()
        val subStatus by viewModel.subtitleDialogStatus.collectAsState()
        val subError by viewModel.subtitleDialogError.collectAsState()
        CreateSubtitlesDialog(
            item = subItem,
            draftScript = draftScript,
            isBusy = isSubBusy,
            statusMessage = subStatus,
            errorMessage = subError,
            initialPositionMs = initialPos,
            onDraftChange = { viewModel.updateSubtitleDraft(it) },
            onAutoGenerate = { viewModel.autoGenerateSubtitlesForDialog() },
            onSave = { viewModel.saveSubtitlesFromDialog(it) },
            onDelete = { viewModel.deleteSubtitlesFromDialog() },
            onDismiss = { viewModel.dismissCreateSubtitles() }
        )
    }

    val showRetroArchDialog by viewModel.showRetroArchDialog.collectAsState()
    val retroArchTarget by viewModel.retroArchDialogTarget.collectAsState()
    val retroArchConfig by viewModel.retroArchConfig.collectAsState()
    if (showRetroArchDialog) {
        val context = LocalContext.current
        val targetItem = retroArchTarget
        var cheats by remember(targetItem?.id) {
            mutableStateOf(
                if (targetItem != null) EmulatorSaveStore.loadCheats(context, targetItem.id) else emptyList()
            )
        }
        val occupiedSlots = remember(targetItem?.id) {
            if (targetItem != null) {
                EmulatorSaveStore.getOccupiedSlots(
                    context,
                    targetItem.id,
                    RomSystem.fromString(targetItem.detectedRomSystem)
                )
            } else {
                emptySet()
            }
        }
        RetroArchCoreDialog(
            targetItem = targetItem,
            config = retroArchConfig,
            cheats = cheats,
            occupiedSlots = occupiedSlots,
            onUpdateEngineMode = { viewModel.setEmulatorEngineMode(it) },
            onUpdateNesCore = { viewModel.setEmulatorNesCore(it) },
            onUpdateSnesCore = { viewModel.setEmulatorSnesCore(it) },
            onUpdateShader = { viewModel.setEmulatorShader(it) },
            onUpdateFastForwardRatio = { viewModel.setEmulatorFastForwardRatio(it) },
            onUpdateRewind = { viewModel.setEmulatorRewindEnabled(it) },
            onUpdateSaveSlot = { viewModel.setEmulatorSaveSlot(it) },
            onUpdateCheats = { updated ->
                cheats = updated
                if (targetItem != null) {
                    EmulatorSaveStore.saveCheats(context, targetItem.id, updated)
                }
            },
            onLaunchGame = { game ->
                viewModel.playGameWithEngine(game, retroArchConfig.engineMode)
            },
            onDismiss = { viewModel.dismissRetroArchCoreLoader() }
        )
    }

    if (showInitialLanguageDialog) {
        InitialLanguageDialog(
            initialLanguage = appLanguage,
            onSelectLanguagePreview = { viewModel.setAppLanguage(it) },
            onConfirmLanguage = { viewModel.completeInitialLanguageSelection(it) }
        )
    } else if (showOnboardingDialog) {
        OnboardingWalkthroughDialog(
            currentLanguage = appLanguage,
            onLanguageChange = { viewModel.setAppLanguage(it) },
            onDismiss = { viewModel.completeOnboarding() },
            onFinish = { viewModel.completeOnboarding() }
        )
    }

    if (showProfileDialog) {
        HostProfilesDialog(
            profiles = hostProfiles,
            activeProfile = activeHostProfile,
            servers = servers,
            serverOnlineStatus = serverOnlineStatus,
            stats = stats,
            isBusy = isProfileActionBusy,
            errorMessage = profileDialogError,
            onSelectProfile = { viewModel.selectHostProfile(it) },
            onCreateProfile = { serverId, name, maxRating ->
                viewModel.createHostProfile(serverId, name, maxRating)
            },
            onUpdateProfileRating = { profile, maxRating ->
                viewModel.updateHostProfile(profile = profile, maxRating = maxRating)
            },
            onLimitToPg13 = { viewModel.limitProfileToPg13(it) },
            onDeleteProfile = { viewModel.deleteHostProfile(it) },
            onOpenHostDialog = { viewModel.setShowHostDialog(true) },
            onOpenWatchStats = { viewModel.setShowWatchStatisticsDialog(true) },
            onReplayTour = { viewModel.replayOnboarding() },
            onClearError = { viewModel.clearProfileDialogError() },
            onDismiss = { viewModel.setShowProfileDialog(false) }
        )
    }

    val showWatchStatsDialog by viewModel.showWatchStatisticsDialog.collectAsState()
    if (showWatchStatsDialog) {
        val watchStatsSnapshot by viewModel.watchStatisticsSnapshot.collectAsState()
        val selectedStatsProfileKey by viewModel.statsSelectedProfileKey.collectAsState()
        WatchStatisticsDialog(
            snapshot = watchStatsSnapshot,
            profiles = hostProfiles,
            selectedProfileKey = selectedStatsProfileKey,
            onSelectProfileKey = { viewModel.setStatsSelectedProfileKey(it) },
            onDismiss = { viewModel.setShowWatchStatisticsDialog(false) }
        )
    }

    val showConnectionHealthDialog by viewModel.showConnectionHealthDialog.collectAsState()
    if (showConnectionHealthDialog) {
        val healthByServer by viewModel.serverConnectionHealth.collectAsState()
        val isRunningSpeedTest by viewModel.isRunningSpeedTest.collectAsState()
        ConnectionHealthDialog(
            servers = servers,
            healthByServer = healthByServer,
            isRunningSpeedTest = isRunningSpeedTest,
            onRunSpeedTestAll = { viewModel.runConnectionSpeedTest(includeSpeedTest = true) },
            onRunSpeedTestServer = { serverId ->
                viewModel.runConnectionSpeedTest(serverId = serverId, includeSpeedTest = true)
            },
            onOpenHostServers = { viewModel.setShowHostDialog(true) },
            onDismiss = { viewModel.setShowConnectionHealthDialog(false) }
        )
    }
}
