package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaLibraryStats
import com.example.data.model.MediaSortOption
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.UserProfile
import com.example.data.model.WatchStatus
import com.example.emulator.EmulatorSaveStore
import com.example.emulator.RetroArchCoreDialog
import com.example.emulator.RomSystem
import com.example.i18n.AppLanguage
import com.example.ui.components.AddMediaActionSheet
import com.example.ui.components.AddStreamUrlDialog
import com.example.ui.components.HostServerDialog
import com.example.ui.components.InitialLanguageDialog
import com.example.ui.components.MediaDetailDialog
import com.example.ui.components.MediaFilterSortSheet
import com.example.ui.components.OnboardingWalkthroughDialog
import com.example.ui.components.ProfileDialog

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
    userProfile: UserProfile,
    stats: MediaLibraryStats,
    servers: List<HostServerConfig>,
    isSyncing: Boolean,
    sourceFilter: MediaSourceType,
    mediaTypeFilter: MediaType,
    watchStatusFilter: WatchStatus?,
    sortOption: MediaSortOption,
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
            onConnectHost = { viewModel.setShowHostDialog(true) }
        )
    }

    if (showHostDialog) {
        val discoveredHosts by viewModel.discoveredHosts.collectAsState()
        val isDiscoveringHosts by viewModel.isDiscoveringHosts.collectAsState()
        HostServerDialog(
            servers = servers,
            discoveredHosts = discoveredHosts,
            isDiscoveringHosts = isDiscoveringHosts,
            isSyncing = isSyncing,
            onDismiss = { viewModel.setShowHostDialog(false) },
            onDiscoverHosts = { viewModel.discoverWifiHosts() },
            onConnectQuickCode = { code, preferredUrl, onDone ->
                viewModel.connectWithSixDigitCode(code, preferredUrl, onDone)
            },
            onConnectQrPayload = { rawQr, onDone ->
                viewModel.connectFromQrPayload(rawQr, onDone)
            },
            onConnect = { url, pin, onDone ->
                viewModel.connectHostServer(url, pin, onDone)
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

    selectedMediaDetail?.let { item ->
        val enrichingItemId by viewModel.enrichingItemId.collectAsState()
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
            onDeleteItem = { viewModel.deleteMediaItem(item) }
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
            initialProfile = userProfile,
            currentLanguage = appLanguage,
            onLanguageChange = { viewModel.setAppLanguage(it) },
            onSaveProfile = { name, uri, remove -> viewModel.saveProfile(name, uri, remove) },
            onDismiss = { viewModel.completeOnboarding() },
            onFinish = { viewModel.completeOnboarding() }
        )
    }

    if (showProfileDialog) {
        ProfileDialog(
            profile = userProfile,
            stats = stats,
            onOpenHostDialog = { viewModel.setShowHostDialog(true) },
            onSaveProfile = { name, uri, remove -> viewModel.saveProfile(name, uri, remove) },
            onReplayTour = { viewModel.replayOnboarding() },
            onDismiss = { viewModel.setShowProfileDialog(false) }
        )
    }
}
