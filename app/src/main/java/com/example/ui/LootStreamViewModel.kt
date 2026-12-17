package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.LootDropApplication
import com.example.channels.AutoChannelEngine
import com.example.data.local.AppDatabase
import com.example.data.model.AudioNightModeLevel
import com.example.data.model.ChannelGuideSnapshot
import com.example.data.model.CollectionsFilter
import com.example.data.model.ContentRatingLimit
import com.example.data.model.DiscoveredTunerDevice
import com.example.data.model.DvrRecording
import com.example.data.model.DvrRecordingStatus
import com.example.data.model.EpgProgram
import com.example.data.model.HostConnectionHealth
import com.example.data.model.HostProfile
import com.example.data.model.HostServerConfig
import com.example.data.model.HostTranscodeCapabilities
import com.example.data.model.HostUsbCoaxDetectResult
import com.example.data.model.HostUsbCoaxTunerDevice
import com.example.data.model.IptvChannel
import com.example.data.model.IptvChannelGuideRow
import com.example.data.model.IptvSource
import com.example.data.model.IptvSourceType
import com.example.data.model.LiveChannelPlaybackInfo
import com.example.data.model.MainTab
import com.example.data.model.MediaItem
import com.example.data.model.MediaLibraryStats
import com.example.data.model.MediaSortOption
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.PlayerResizeMode
import com.example.data.model.TranscodeCodec
import com.example.data.model.TranscodeMode
import com.example.data.model.TranscodeQuality
import com.example.data.model.VirtualChannel
import com.example.data.model.WatchSession
import com.example.data.model.WatchStatus
import com.example.data.stats.WatchStatisticsAggregator
import com.example.data.stats.WatchStatisticsSnapshot
import com.example.data.remote.ApiClient
import com.example.data.remote.DiscoveredHost
import com.example.data.remote.DownloadTaskProgress
import com.example.data.remote.GitHubAppUpdateInfo
import com.example.data.remote.GitHubUpdateChecker
import com.example.data.remote.LootStreamHostClient
import com.example.data.remote.isOfflineHostError
import com.example.data.repository.IptvRepository
import com.example.data.repository.MediaRepository
import com.example.i18n.AppLanguage
import com.example.i18n.AppStrings
import com.example.i18n.LocaleSyncHelper
import com.example.i18n.StringsEn
import com.example.i18n.StringsEs
import com.example.i18n.StringsFr
import com.example.emulator.EmulationEngineMode
import com.example.emulator.LibretroCore
import com.example.emulator.RetroArchConfig
import com.example.emulator.RetroArchShader
import com.example.emulator.RomSystem
import com.example.player.MediaPlaybackController
import com.example.player.PlaybackUiState
import com.example.preferences.AccentTheme
import com.example.preferences.AppPreferences
import com.example.preferences.BackgroundTheme
import com.example.preferences.CardDensity
import com.example.preferences.DpiScaleMode
import com.example.preferences.TargetFrameRate
import com.example.preferences.ThemeMode
import com.example.util.CustomFontHelper
import com.example.util.MediaBackupManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MediaStorageMetrics(
    val diskCacheBytes: Long = 0L,
    val httpCacheBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val offlineDownloadsBytes: Long = 0L
) {
    val totalBytes: Long get() = diskCacheBytes + httpCacheBytes + databaseBytes + offlineDownloadsBytes
    val formattedTotal: String get() = formatBytes(totalBytes)
    val formattedImageCache: String get() = formatBytes(diskCacheBytes)
    val formattedHttpCache: String get() = formatBytes(httpCacheBytes)
    val formattedDatabase: String get() = formatBytes(databaseBytes)
    val formattedOfflineDownloads: String get() = formatBytes(offlineDownloadsBytes)

    private fun formatBytes(bytes: Long): String {
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(java.util.Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(java.util.Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(java.util.Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }
}

sealed class AppUpdateUiState {
    data object Idle : AppUpdateUiState()
    data object Checking : AppUpdateUiState()
    data class UpToDate(val currentVersion: String, val checkedAtMs: Long) : AppUpdateUiState()
    data class UpdateAvailable(val release: GitHubAppUpdateInfo) : AppUpdateUiState()
    data class Downloading(
        val release: GitHubAppUpdateInfo,
        val progressPercent: Int,
        val downloadedMb: Float,
        val totalMb: Float
    ) : AppUpdateUiState()
    data class ReadyToInstall(
        val release: GitHubAppUpdateInfo,
        val apkFilePath: String,
        val needsInstallPermission: Boolean
    ) : AppUpdateUiState()
    data class Error(val message: String, val release: GitHubAppUpdateInfo? = null) : AppUpdateUiState()
}

class LootStreamViewModel(application: Application) : AndroidViewModel(application) {

    val preferences = AppPreferences(application)
    val repository = MediaRepository(application)
    val iptvRepository = IptvRepository(application)
    val playbackController = MediaPlaybackController(application, repository, preferences)

    val playbackState: StateFlow<PlaybackUiState> = playbackController.uiState

    val allMediaItems: StateFlow<List<MediaItem>> = repository.observeMediaItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val servers: StateFlow<List<HostServerConfig>> = repository.observeServers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val serverOnlineStatus: StateFlow<Map<String, Boolean>> = repository.serverOnlineStatus
    val serverConnectionHealth: StateFlow<Map<String, HostConnectionHealth>> = repository.serverConnectionHealth
    val hostTranscodeCapabilities: StateFlow<Map<String, HostTranscodeCapabilities>> = repository.hostTranscodeCapabilities

    private val _isTailscaleRemoteEnabled = MutableStateFlow(preferences.isTailscaleRemoteEnabled)
    val isTailscaleRemoteEnabled: StateFlow<Boolean> = _isTailscaleRemoteEnabled.asStateFlow()

    private val _remoteTailscaleUrl = MutableStateFlow(preferences.remoteTailscaleUrl)
    val remoteTailscaleUrl: StateFlow<String> = _remoteTailscaleUrl.asStateFlow()

    val hostProfiles: StateFlow<List<HostProfile>> = repository.observeHostProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _activeHostProfileKey = MutableStateFlow(preferences.activeHostProfileKey)

    val activeHostProfile: StateFlow<HostProfile?> = combine(
        hostProfiles,
        _activeHostProfileKey
    ) { profiles, key ->
        profiles.firstOrNull { it.compositeKey == key }
            ?: profiles.firstOrNull { it.isActiveOnHost }
            ?: profiles.firstOrNull { it.isDefault }
            ?: profiles.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    val primaryConnectionHealth: StateFlow<HostConnectionHealth?> = combine(
        serverConnectionHealth,
        servers,
        playbackState,
        activeHostProfile
    ) { healthMap, srvList, playback, profile ->
        if (srvList.isEmpty()) return@combine null
        val playingServerId = playback.currentItem?.serverId
        val preferredServerId = when {
            !playingServerId.isNullOrBlank() -> playingServerId
            profile != null -> profile.serverId
            else -> srvList.firstOrNull()?.id
        }
        val targetServer = srvList.firstOrNull { it.id == preferredServerId } ?: srvList.firstOrNull()
        targetServer?.let { srv ->
            healthMap[srv.id] ?: HostConnectionHealth(
                serverId = srv.id,
                serverName = srv.name,
                activeUrl = LootStreamHostClient.getActiveBaseUrl(srv),
                routeType = LootStreamHostClient.classifyConnectionRoute(LootStreamHostClient.getActiveBaseUrl(srv))
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    private val _unifyMultiHostLibrary = MutableStateFlow(preferences.unifyMultiHostLibrary)
    val unifyMultiHostLibrary: StateFlow<Boolean> = _unifyMultiHostLibrary.asStateFlow()

    private val _dedupeUnifiedTitles = MutableStateFlow(preferences.dedupeUnifiedTitles)
    val dedupeUnifiedTitles: StateFlow<Boolean> = _dedupeUnifiedTitles.asStateFlow()

    val unifiedLibraryResult: StateFlow<UnifiedLibraryResult> = combine(
        allMediaItems,
        servers,
        serverOnlineStatus,
        _unifyMultiHostLibrary,
        _dedupeUnifiedTitles
    ) { items, srvList, onlineMap, unifyEnabled, dedupeEnabled ->
        UnifiedLibraryEngine.unify(
            items = items,
            servers = srvList,
            serverOnlineStatus = onlineMap,
            unifyEnabled = unifyEnabled,
            dedupeDuplicates = dedupeEnabled
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), UnifiedLibraryResult())

    val unifiedSourcesByItemId: StateFlow<Map<String, List<UnifiedMediaSource>>> = unifiedLibraryResult
        .map { it.sourcesByItemId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyMap())

    val activeRatingLimit: StateFlow<ContentRatingLimit> = activeHostProfile
        .map { it?.maxRating ?: ContentRatingLimit.NC_17 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), ContentRatingLimit.NC_17)

    private val ratingScopedMediaItems: StateFlow<List<MediaItem>> = combine(
        unifiedLibraryResult,
        activeRatingLimit
    ) { unified, maxRating ->
        val items = unified.items
        if (maxRating == ContentRatingLimit.NC_17) {
            items
        } else {
            items.filter { ContentRatingLimit.isAllowed(it.contentRating, maxRating) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val stats: StateFlow<MediaLibraryStats> = combine(ratingScopedMediaItems, servers) { items, srvList ->
        repository.computeStats(items, srvList)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), MediaLibraryStats())

    val watchSessions: StateFlow<List<WatchSession>> = repository.observeWatchSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val virtualChannels: StateFlow<List<VirtualChannel>> = repository.observeVirtualChannels()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val iptvSources: StateFlow<List<IptvSource>> = iptvRepository.observeSources()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val iptvChannels: StateFlow<List<IptvChannel>> = iptvRepository.observeChannels()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val iptvEpgPrograms: StateFlow<List<EpgProgram>> = iptvRepository.observeEpgPrograms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val dvrRecordings: StateFlow<List<DvrRecording>> = iptvRepository.observeDvrRecordings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _discoveredTuners = MutableStateFlow<List<DiscoveredTunerDevice>>(emptyList())
    val discoveredTuners: StateFlow<List<DiscoveredTunerDevice>> = _discoveredTuners.asStateFlow()

    private val _detectedUsbCoaxTuners = MutableStateFlow<List<HostUsbCoaxTunerDevice>>(emptyList())
    val detectedUsbCoaxTuners: StateFlow<List<HostUsbCoaxTunerDevice>> = _detectedUsbCoaxTuners.asStateFlow()

    private val _isScanningUsbCoax = MutableStateFlow(false)
    val isScanningUsbCoax: StateFlow<Boolean> = _isScanningUsbCoax.asStateFlow()

    private val _usbCoaxHostStatus = MutableStateFlow<String?>(null)
    val usbCoaxHostStatus: StateFlow<String?> = _usbCoaxHostStatus.asStateFlow()

    private val _isDiscoveringTuners = MutableStateFlow(false)
    val isDiscoveringTuners: StateFlow<Boolean> = _isDiscoveringTuners.asStateFlow()

    private val _isIptvBusy = MutableStateFlow(false)
    val isIptvBusy: StateFlow<Boolean> = _isIptvBusy.asStateFlow()

    private val _activeLiveIptvChannel = MutableStateFlow<IptvChannel?>(null)
    val activeLiveIptvChannel: StateFlow<IptvChannel?> = _activeLiveIptvChannel.asStateFlow()

    private val _epgClockMs = MutableStateFlow(System.currentTimeMillis())

    val iptvGuideRows: StateFlow<List<IptvChannelGuideRow>> = combine(
        iptvChannels,
        iptvEpgPrograms,
        dvrRecordings,
        _epgClockMs
    ) { channels, programs, recordings, nowMs ->
        val programsByTvgId = programs.groupBy { it.channelTvgId.trim().lowercase(java.util.Locale.US) }
        val activeRecByChannel = recordings
            .filter { it.status == DvrRecordingStatus.RECORDING }
            .associateBy { it.channelId }

        channels.map { ch ->
            val keys = listOf(ch.tvgId, ch.tvgName, ch.name, ch.channelNumber)
                .map { it.trim().lowercase(java.util.Locale.US) }
                .filter { it.isNotEmpty() }
                .distinct()
            val matched = keys.firstNotNullOfOrNull { k -> programsByTvgId[k] }
                ?.sortedBy { it.startTimeMs }
                .orEmpty()
            val horizonEndMs = nowMs + 48L * 3600L * 1000L
            val nowProg = matched.firstOrNull { nowMs in it.startTimeMs..it.endTimeMs }
            val upcoming = matched
                .filter { it.startTimeMs > nowMs && it.startTimeMs <= horizonEndMs && it.id != nowProg?.id }
                .take(48)
            IptvChannelGuideRow(
                channel = ch,
                nowPlaying = nowProg,
                upcomingPrograms = upcoming,
                activeRecording = activeRecByChannel[ch.id]
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _showTvGuideScreen = MutableStateFlow(false)
    val showTvGuideScreen: StateFlow<Boolean> = _showTvGuideScreen.asStateFlow()

    private val _statsSelectedProfileKey = MutableStateFlow(WatchStatisticsAggregator.ALL_PROFILES_KEY)
    val statsSelectedProfileKey: StateFlow<String> = _statsSelectedProfileKey.asStateFlow()

    val watchStatisticsSnapshot: StateFlow<WatchStatisticsSnapshot> = combine(
        hostProfiles,
        watchSessions,
        allMediaItems,
        _statsSelectedProfileKey
    ) { profiles, sessions, items, selKey ->
        WatchStatisticsAggregator.aggregate(
            profiles = profiles,
            sessions = sessions,
            libraryItems = items,
            selectedProfileKey = selKey
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        WatchStatisticsAggregator.aggregate(emptyList(), emptyList(), emptyList())
    )

    // Navigation & Filtering
    private val _selectedTab = MutableStateFlow(preferences.defaultTab)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSearchVisible = MutableStateFlow(false)
    val isSearchVisible: StateFlow<Boolean> = _isSearchVisible.asStateFlow()

    private val _sourceFilter = MutableStateFlow(preferences.defaultSourceFilter)
    val sourceFilter: StateFlow<MediaSourceType> = _sourceFilter.asStateFlow()

    private val _mediaTypeFilter = MutableStateFlow(MediaType.ALL)
    val mediaTypeFilter: StateFlow<MediaType> = _mediaTypeFilter.asStateFlow()

    private val _selectedShowKey = MutableStateFlow<String?>(null)
    val selectedShowKey: StateFlow<String?> = _selectedShowKey.asStateFlow()

    private val _watchStatusFilter = MutableStateFlow<WatchStatus?>(null)
    val watchStatusFilter: StateFlow<WatchStatus?> = _watchStatusFilter.asStateFlow()

    private val _sortOption = MutableStateFlow(MediaSortOption.RECENTLY_PLAYED)
    val sortOption: StateFlow<MediaSortOption> = _sortOption.asStateFlow()

    private val _collectionsFilter = MutableStateFlow(preferences.collectionsFilter)
    val collectionsFilter: StateFlow<CollectionsFilter> = _collectionsFilter.asStateFlow()

    private val _isOfflineModeEnabled = MutableStateFlow(preferences.isOfflineModeEnabled)
    val isOfflineModeEnabled: StateFlow<Boolean> = _isOfflineModeEnabled.asStateFlow()

    val channelGuideSnapshots: StateFlow<List<ChannelGuideSnapshot>> = combine(
        virtualChannels,
        ratingScopedMediaItems,
        _isOfflineModeEnabled,
        _epgClockMs
    ) { channels, items, offlineOnly, nowMs ->
        val scoped = if (offlineOnly) items.filter { it.isAvailableOffline } else items
        channels.map { ch ->
            AutoChannelEngine.computeGuideSnapshot(
                channel = ch,
                libraryItems = scoped,
                nowMs = nowMs,
                lookaheadCount = 5
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val activeDownloads: StateFlow<Map<String, DownloadTaskProgress>> = repository.activeDownloads

    val offlineLibraryItems: StateFlow<List<MediaItem>> = ratingScopedMediaItems.combine(_isOfflineModeEnabled) { items, _ ->
        items.filter { it.isAvailableOffline }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val filteredLibraryItems: StateFlow<List<MediaItem>> = combine(
        ratingScopedMediaItems,
        _searchQuery,
        _sourceFilter,
        _mediaTypeFilter,
        _watchStatusFilter
    ) { items, query, src, type, status ->
        FilterParams(items, query, src, type, status)
    }.combine(_sortOption) { params, sort ->
        params to sort
    }.combine(_isOfflineModeEnabled) { (params, sort), offlineOnly ->
        MediaFilterEngine.filterAndSort(
            items = params.items,
            searchQuery = params.query,
            sourceFilter = params.source,
            mediaTypeFilter = params.type,
            watchStatusFilter = params.status,
            sortOption = sort,
            offlineModeOnly = offlineOnly
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private data class FilterParams(
        val items: List<MediaItem>,
        val query: String,
        val source: MediaSourceType,
        val type: MediaType,
        val status: WatchStatus?
    )

    val continueWatchingItems: StateFlow<List<MediaItem>> = combine(
        ratingScopedMediaItems,
        _isOfflineModeEnabled
    ) { items, offlineOnly ->
        items.filter {
            (!offlineOnly || it.isAvailableOffline) &&
                (it.isResumeAvailable || it.watchStatus == WatchStatus.IN_PROGRESS)
        }.sortedByDescending { it.lastPlayedAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val recentlyAddedItems: StateFlow<List<MediaItem>> = combine(
        ratingScopedMediaItems,
        _isOfflineModeEnabled
    ) { items, offlineOnly ->
        items.filter { !offlineOnly || it.isAvailableOffline }
            .sortedByDescending { it.addedAt }
            .take(20)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val upNextQueueItems: StateFlow<List<MediaItem>> = combine(
        ratingScopedMediaItems,
        _searchQuery,
        _isOfflineModeEnabled
    ) { items, query, offlineOnly ->
        val q = query.trim().lowercase()
        items.filter {
            (!offlineOnly || it.isAvailableOffline) &&
                (it.isWatchlist && it.watchStatus != WatchStatus.WATCHED) &&
                (q.isEmpty() || it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q))
        }.sortedByDescending { it.addedAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val recentlyWatchedItems: StateFlow<List<MediaItem>> = combine(
        ratingScopedMediaItems,
        _searchQuery,
        _isOfflineModeEnabled
    ) { items, query, offlineOnly ->
        val q = query.trim().lowercase()
        items.filter {
            (!offlineOnly || it.isAvailableOffline) &&
                it.watchStatus == WatchStatus.WATCHED &&
                (q.isEmpty() || it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q))
        }.sortedByDescending { it.lastPlayedAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val collectionsItems: StateFlow<List<MediaItem>> = combine(
        ratingScopedMediaItems,
        _collectionsFilter,
        _searchQuery,
        _isOfflineModeEnabled
    ) { items, filter, query, offlineOnly ->
        val scoped = if (offlineOnly) items.filter { it.isAvailableOffline } else items
        MediaFilterEngine.filterCollections(scoped, filter, query)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    // Status & Dialogs
    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _isEnrichingMetadata = MutableStateFlow(false)
    val isEnrichingMetadata: StateFlow<Boolean> = _isEnrichingMetadata.asStateFlow()

    private val _enrichingItemId = MutableStateFlow<String?>(null)
    val enrichingItemId: StateFlow<String?> = _enrichingItemId.asStateFlow()

    private val _discoveredHosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val discoveredHosts: StateFlow<List<DiscoveredHost>> = _discoveredHosts.asStateFlow()

    private val _isDiscoveringHosts = MutableStateFlow(false)
    val isDiscoveringHosts: StateFlow<Boolean> = _isDiscoveringHosts.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _selectedMediaDetail = MutableStateFlow<MediaItem?>(null)
    val selectedMediaDetail: StateFlow<MediaItem?> = _selectedMediaDetail.asStateFlow()

    private val _subtitleDialogItem = MutableStateFlow<MediaItem?>(null)
    val subtitleDialogItem: StateFlow<MediaItem?> = _subtitleDialogItem.asStateFlow()

    private val _subtitleDialogInitialPosMs = MutableStateFlow(0L)
    val subtitleDialogInitialPosMs: StateFlow<Long> = _subtitleDialogInitialPosMs.asStateFlow()

    private val _subtitleDraftText = MutableStateFlow("WEBVTT\n\n")
    val subtitleDraftText: StateFlow<String> = _subtitleDraftText.asStateFlow()

    private val _isSubtitleBusy = MutableStateFlow(false)
    val isSubtitleBusy: StateFlow<Boolean> = _isSubtitleBusy.asStateFlow()

    private val _subtitleDialogStatus = MutableStateFlow<String?>(null)
    val subtitleDialogStatus: StateFlow<String?> = _subtitleDialogStatus.asStateFlow()

    private val _subtitleDialogError = MutableStateFlow<String?>(null)
    val subtitleDialogError: StateFlow<String?> = _subtitleDialogError.asStateFlow()

    private val _activeEmulatorItem = MutableStateFlow<MediaItem?>(null)
    val activeEmulatorItem: StateFlow<MediaItem?> = _activeEmulatorItem.asStateFlow()

    private val _activeEmulatorEngineOverride = MutableStateFlow<EmulationEngineMode?>(null)
    val activeEmulatorEngineOverride: StateFlow<EmulationEngineMode?> = _activeEmulatorEngineOverride.asStateFlow()

    private val _showRetroArchDialog = MutableStateFlow(false)
    val showRetroArchDialog: StateFlow<Boolean> = _showRetroArchDialog.asStateFlow()

    private val _retroArchDialogTarget = MutableStateFlow<MediaItem?>(null)
    val retroArchDialogTarget: StateFlow<MediaItem?> = _retroArchDialogTarget.asStateFlow()

    private fun readRetroArchConfigFromPrefs(): RetroArchConfig {
        return RetroArchConfig(
            engineMode = EmulationEngineMode.fromId(preferences.emulatorEngineMode),
            nesCore = LibretroCore.fromId(preferences.emulatorNesCore, RomSystem.NES),
            snesCore = LibretroCore.fromId(preferences.emulatorSnesCore, RomSystem.SNES),
            shader = RetroArchShader.fromId(preferences.emulatorShader),
            fastForwardRatio = preferences.emulatorFastForwardRatio,
            rewindEnabled = preferences.emulatorRewindEnabled,
            saveSlot = preferences.emulatorSaveSlot
        )
    }

    private val _retroArchConfig = MutableStateFlow(readRetroArchConfigFromPrefs())
    val retroArchConfig: StateFlow<RetroArchConfig> = _retroArchConfig.asStateFlow()

    private val _showAddMediaSheet = MutableStateFlow(false)
    val showAddMediaSheet: StateFlow<Boolean> = _showAddMediaSheet.asStateFlow()

    private val _showHostDialog = MutableStateFlow(false)
    val showHostDialog: StateFlow<Boolean> = _showHostDialog.asStateFlow()

    private val _showStreamUrlDialog = MutableStateFlow(false)
    val showStreamUrlDialog: StateFlow<Boolean> = _showStreamUrlDialog.asStateFlow()

    private val _showFilterSheet = MutableStateFlow(false)
    val showFilterSheet: StateFlow<Boolean> = _showFilterSheet.asStateFlow()

    private val _showProfileDialog = MutableStateFlow(false)
    val showProfileDialog: StateFlow<Boolean> = _showProfileDialog.asStateFlow()

    private val _showWatchStatisticsDialog = MutableStateFlow(false)
    val showWatchStatisticsDialog: StateFlow<Boolean> = _showWatchStatisticsDialog.asStateFlow()

    private val _showConnectionHealthDialog = MutableStateFlow(false)
    val showConnectionHealthDialog: StateFlow<Boolean> = _showConnectionHealthDialog.asStateFlow()

    private val _isRunningSpeedTest = MutableStateFlow(false)
    val isRunningSpeedTest: StateFlow<Boolean> = _isRunningSpeedTest.asStateFlow()

    private val _showInitialLanguageDialog = MutableStateFlow(!preferences.hasSelectedInitialLanguage)
    val showInitialLanguageDialog: StateFlow<Boolean> = _showInitialLanguageDialog.asStateFlow()

    private val _showOnboardingDialog = MutableStateFlow(preferences.hasSelectedInitialLanguage && !preferences.hasSeenOnboarding)
    val showOnboardingDialog: StateFlow<Boolean> = _showOnboardingDialog.asStateFlow()

    // Reactive Preferences
    private val _themeMode = MutableStateFlow(preferences.themeMode)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _accentTheme = MutableStateFlow(preferences.accentTheme)
    val accentTheme: StateFlow<AccentTheme> = _accentTheme.asStateFlow()

    private val _darkBackgroundTheme = MutableStateFlow(preferences.darkBackgroundTheme)
    val darkBackgroundTheme: StateFlow<BackgroundTheme> = _darkBackgroundTheme.asStateFlow()

    private val _lightBackgroundTheme = MutableStateFlow(preferences.lightBackgroundTheme)
    val lightBackgroundTheme: StateFlow<BackgroundTheme> = _lightBackgroundTheme.asStateFlow()

    private val _cardDensity = MutableStateFlow(preferences.cardDensity)
    val cardDensity: StateFlow<CardDensity> = _cardDensity.asStateFlow()

    private val _defaultTab = MutableStateFlow(preferences.defaultTab)
    val defaultTab: StateFlow<MainTab> = _defaultTab.asStateFlow()

    private val _defaultSourceFilter = MutableStateFlow(preferences.defaultSourceFilter)
    val defaultSourceFilter: StateFlow<MediaSourceType> = _defaultSourceFilter.asStateFlow()

    private val _defaultPlaybackSpeed = MutableStateFlow(preferences.defaultPlaybackSpeed)
    val defaultPlaybackSpeed: StateFlow<Float> = _defaultPlaybackSpeed.asStateFlow()

    private val _autoPlayNext = MutableStateFlow(preferences.autoPlayNext)
    val autoPlayNext: StateFlow<Boolean> = _autoPlayNext.asStateFlow()

    private val _autoSyncServersOnOpen = MutableStateFlow(preferences.autoSyncServersOnOpen)
    val autoSyncServersOnOpen: StateFlow<Boolean> = _autoSyncServersOnOpen.asStateFlow()

    private val _showDurationBadge = MutableStateFlow(preferences.showDurationBadge)
    val showDurationBadge: StateFlow<Boolean> = _showDurationBadge.asStateFlow()

    private val _showResumeBar = MutableStateFlow(preferences.showResumeBar)
    val showResumeBar: StateFlow<Boolean> = _showResumeBar.asStateFlow()

    private val _playerResizeMode = MutableStateFlow(preferences.playerResizeMode)
    val playerResizeMode: StateFlow<PlayerResizeMode> = _playerResizeMode.asStateFlow()

    private val _audioNightMode = MutableStateFlow(preferences.audioNightMode)
    val audioNightMode: StateFlow<AudioNightModeLevel> = _audioNightMode.asStateFlow()

    private val _transcodeMode = MutableStateFlow(preferences.transcodeMode)
    val transcodeMode: StateFlow<TranscodeMode> = _transcodeMode.asStateFlow()

    private val _transcodeQuality = MutableStateFlow(preferences.transcodeQuality)
    val transcodeQuality: StateFlow<TranscodeQuality> = _transcodeQuality.asStateFlow()

    private val _transcodeCodec = MutableStateFlow(preferences.transcodeCodec)
    val transcodeCodec: StateFlow<TranscodeCodec> = _transcodeCodec.asStateFlow()

    private val _isAnimationsEnabled = MutableStateFlow(preferences.isAnimationsEnabled)
    val isAnimationsEnabled: StateFlow<Boolean> = _isAnimationsEnabled.asStateFlow()

    private val _isLowEndOptimization = MutableStateFlow(preferences.isLowEndOptimization)
    val isLowEndOptimization: StateFlow<Boolean> = _isLowEndOptimization.asStateFlow()

    private val _targetFrameRate = MutableStateFlow(preferences.targetFrameRate)
    val targetFrameRate: StateFlow<TargetFrameRate> = _targetFrameRate.asStateFlow()

    private val _isDpiOptimizationEnabled = MutableStateFlow(preferences.isDpiOptimizationEnabled)
    val isDpiOptimizationEnabled: StateFlow<Boolean> = _isDpiOptimizationEnabled.asStateFlow()

    private val _dpiScaleMode = MutableStateFlow(preferences.dpiScaleMode)
    val dpiScaleMode: StateFlow<DpiScaleMode> = _dpiScaleMode.asStateFlow()

    private val _isDataSaverMode = MutableStateFlow(preferences.isDataSaverMode)
    val isDataSaverMode: StateFlow<Boolean> = _isDataSaverMode.asStateFlow()

    private val _customFontPath = MutableStateFlow(preferences.customFontPath)
    val customFontPath: StateFlow<String> = _customFontPath.asStateFlow()

    private val _customFontName = MutableStateFlow(preferences.customFontName)
    val customFontName: StateFlow<String> = _customFontName.asStateFlow()

    private val _appLanguage = MutableStateFlow(preferences.appLanguage)
    val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

    private val _isProfileActionBusy = MutableStateFlow(false)
    val isProfileActionBusy: StateFlow<Boolean> = _isProfileActionBusy.asStateFlow()

    private val _profileDialogError = MutableStateFlow<String?>(null)
    val profileDialogError: StateFlow<String?> = _profileDialogError.asStateFlow()

    private val _storageMetrics = MutableStateFlow(MediaStorageMetrics())
    val storageMetrics: StateFlow<MediaStorageMetrics> = _storageMetrics.asStateFlow()

    private val _lastBackupStatus = MutableStateFlow(preferences.lastBackupStatus)
    val lastBackupStatus: StateFlow<String> = _lastBackupStatus.asStateFlow()

    private val _lastBackupTimestamp = MutableStateFlow(preferences.lastBackupTimestamp)
    val lastBackupTimestamp: StateFlow<Long> = _lastBackupTimestamp.asStateFlow()

    private val _detectedRefreshRate = MutableStateFlow(60)
    val detectedRefreshRate: StateFlow<Int> = _detectedRefreshRate.asStateFlow()

    private val _autoCheckUpdates = MutableStateFlow(preferences.autoCheckUpdates)
    val autoCheckUpdates: StateFlow<Boolean> = _autoCheckUpdates.asStateFlow()

    private val _lastUpdateCheckMs = MutableStateFlow(preferences.lastUpdateCheckMs)
    val lastUpdateCheckMs: StateFlow<Long> = _lastUpdateCheckMs.asStateFlow()

    private val _dismissedUpdateVersion = MutableStateFlow(preferences.dismissedUpdateVersion)
    val dismissedUpdateVersion: StateFlow<String> = _dismissedUpdateVersion.asStateFlow()

    private val _appUpdateState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val appUpdateState: StateFlow<AppUpdateUiState> = _appUpdateState.asStateFlow()

    private fun currentStrings(): AppStrings = when (preferences.appLanguage) {
        AppLanguage.SPANISH -> StringsEs
        AppLanguage.FRENCH -> StringsFr
        AppLanguage.ENGLISH -> StringsEn
    }

    private fun formatHostError(err: Throwable, fallback: String): String {
        return if (err.isOfflineHostError()) {
            currentStrings().hostOfflineError
        } else {
            err.message?.takeIf { it.isNotBlank() } ?: fallback
        }
    }

    fun setDetectedRefreshRate(hz: Int) {
        if (hz > 0) _detectedRefreshRate.value = hz
    }

    fun setDetectedScreenDpi(dpi: Int) {
        if (dpi > 0) preferences.detectedScreenDpi = dpi
    }

    init {
        refreshStorageMetrics()
        viewModelScope.launch {
            repository.observeMediaItems().collect { latestItems ->
                val openId = _selectedMediaDetail.value?.id ?: return@collect
                val updated = latestItems.firstOrNull { it.id == openId }
                if (updated != null && updated != _selectedMediaDetail.value) {
                    _selectedMediaDetail.value = updated
                }
            }
        }
        viewModelScope.launch {
            repository.downloadEvents.collect { evt ->
                if (evt.success) {
                    _statusMessage.value = evt.message
                    refreshStorageMetrics()
                } else {
                    _errorMessage.value = evt.message
                }
            }
        }
        viewModelScope.launch {
            if (!preferences.isOfflineModeEnabled) {
                val existingServers = repository.getAllServersOnce()
                if (existingServers.isNotEmpty()) {
                    if (preferences.autoSyncServersOnOpen) {
                        repository.syncAllServers().onFailure { err ->
                            if (err.isOfflineHostError()) {
                                _errorMessage.value = currentStrings().hostOfflineError
                            }
                        }
                    } else {
                        repository.probeServersStatus()
                    }
                    repository.measureAllServersConnection(includeSpeedTest = true)
                }
                enrichMissingMetadata(silent = true)
            }
        }
        viewModelScope.launch {
            var lastHandledEpoch = ApiClient.networkEpoch.value
            ApiClient.networkEpoch.collectLatest { epoch ->
                if (epoch == 0L || epoch == lastHandledEpoch) return@collectLatest
                lastHandledEpoch = epoch
                delay(1_200L)
                if (!preferences.isOfflineModeEnabled) {
                    LootStreamHostClient.clearCachedRoutes()
                    if (repository.getAllServersOnce().isNotEmpty()) {
                        repository.probeServersStatus()
                        repository.measureAllServersConnection(includeSpeedTest = true)
                    }
                }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                if (!preferences.isOfflineModeEnabled && !_isRunningSpeedTest.value) {
                    if (repository.getAllServersOnce().isNotEmpty()) {
                        repository.measureAllServersConnection(includeSpeedTest = false)
                    }
                }
            }
        }
        if (preferences.autoCheckUpdates && !preferences.isOfflineModeEnabled) {
            val now = System.currentTimeMillis()
            val twelveHoursMs = 12L * 3600L * 1000L
            if (now - preferences.lastUpdateCheckMs >= twelveHoursMs) {
                checkForAppUpdates(manual = false)
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(20_000L)
                _epgClockMs.value = System.currentTimeMillis()
            }
        }
        viewModelScope.launch {
            ratingScopedMediaItems
                .map { items ->
                    val signature = items.asSequence()
                        .filter { AutoChannelEngine.isPlayableOnChannel(it) }
                        .map { "${it.id}:${it.mediaType.name}:${it.isFavorite}:${it.genres.joinToString(",")}" }
                        .sorted()
                        .joinToString("|")
                    signature to items
                }
                .distinctUntilChanged { old, new -> old.first == new.first }
                .collectLatest { (signature, items) ->
                    if (signature.isNotEmpty()) {
                        delay(200L)
                        repository.regenerateAutoChannels(items, forceRebuildAuto = false)
                        _epgClockMs.value = System.currentTimeMillis()
                    }
                }
        }
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun setSearchVisible(visible: Boolean) {
        _isSearchVisible.value = visible
        if (!visible) _searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSourceFilter(source: MediaSourceType) {
        _sourceFilter.value = source
    }

    fun setMediaTypeFilter(type: MediaType) {
        _mediaTypeFilter.value = type
        if (type != MediaType.SERIES) {
            _selectedShowKey.value = null
        }
    }

    fun selectShowKey(key: String?) {
        _selectedShowKey.value = key
    }

    fun openShowSeasons(item: MediaItem) {
        val showKey = ShowGroupingEngine.normalizeShowKey(ShowGroupingEngine.resolveShowName(item))
        _selectedTab.value = MainTab.LIBRARY
        _mediaTypeFilter.value = MediaType.SERIES
        _selectedShowKey.value = showKey
    }

    fun setWatchStatusFilter(status: WatchStatus?) {
        _watchStatusFilter.value = status
    }

    fun setSortOption(option: MediaSortOption) {
        _sortOption.value = option
    }

    fun resetLibraryFilters() {
        _searchQuery.value = ""
        _sourceFilter.value = MediaSourceType.ALL
        _mediaTypeFilter.value = MediaType.ALL
        _selectedShowKey.value = null
        _watchStatusFilter.value = null
        _sortOption.value = MediaSortOption.RECENTLY_PLAYED
    }

    fun setCollectionsFilter(filter: CollectionsFilter) {
        preferences.collectionsFilter = filter
        _collectionsFilter.value = filter
    }

    fun openMediaDetail(item: MediaItem) {
        _selectedMediaDetail.value = item
    }

    fun dismissMediaDetail() {
        _selectedMediaDetail.value = null
    }

    fun openCreateSubtitles(item: MediaItem, positionMs: Long? = null) {
        if (!item.supportsSubtitles) return
        val activePos = if (playbackState.value.currentItem?.id == item.id) {
            playbackState.value.positionMs
        } else {
            item.playbackPositionMs
        }
        _subtitleDialogInitialPosMs.value = (positionMs ?: activePos).coerceAtLeast(0L)
        _subtitleDialogStatus.value = null
        _subtitleDialogError.value = null
        _subtitleDraftText.value = "WEBVTT\n\n"
        _subtitleDialogItem.value = item

        if (item.hasSubtitles) {
            viewModelScope.launch {
                _isSubtitleBusy.value = true
                val existing = repository.readSubtitlesForItem(item)
                _isSubtitleBusy.value = false
                if (!existing.isNullOrBlank()) {
                    _subtitleDraftText.value = existing
                }
            }
        }
    }

    fun dismissCreateSubtitles() {
        _subtitleDialogItem.value = null
        _subtitleDialogStatus.value = null
        _subtitleDialogError.value = null
        _isSubtitleBusy.value = false
    }

    fun updateSubtitleDraft(text: String) {
        _subtitleDraftText.value = text
    }

    fun autoGenerateSubtitlesForDialog() {
        val target = _subtitleDialogItem.value ?: return
        if (_isSubtitleBusy.value) return
        viewModelScope.launch {
            _isSubtitleBusy.value = true
            _subtitleDialogError.value = null
            _subtitleDialogStatus.value = "Checking embedded tracks & speech transcription..."
            val res = repository.generateSubtitlesForItem(target)
            _isSubtitleBusy.value = false
            res.onSuccess { outcome ->
                _subtitleDialogItem.value = outcome.updatedItem
                if (outcome.content.isNotBlank()) {
                    _subtitleDraftText.value = outcome.content
                }
                if (_selectedMediaDetail.value?.id == outcome.updatedItem.id) {
                    _selectedMediaDetail.value = outcome.updatedItem
                }
                playbackController.updateActiveItemSubtitles(outcome.updatedItem)
                _subtitleDialogStatus.value = outcome.message
                _statusMessage.value = outcome.message
            }.onFailure { err ->
                _subtitleDialogStatus.value = null
                _subtitleDialogError.value = err.message ?: "Unable to auto-generate subtitles"
            }
        }
    }

    fun saveSubtitlesFromDialog(rawContent: String) {
        val target = _subtitleDialogItem.value ?: return
        if (_isSubtitleBusy.value) return
        viewModelScope.launch {
            _isSubtitleBusy.value = true
            _subtitleDialogError.value = null
            _subtitleDialogStatus.value = "Saving subtitles..."
            val res = repository.saveSubtitlesForItem(target, rawContent)
            _isSubtitleBusy.value = false
            res.onSuccess { outcome ->
                _subtitleDialogItem.value = outcome.updatedItem
                _subtitleDraftText.value = outcome.content
                if (_selectedMediaDetail.value?.id == outcome.updatedItem.id) {
                    _selectedMediaDetail.value = outcome.updatedItem
                }
                playbackController.updateActiveItemSubtitles(outcome.updatedItem)
                _statusMessage.value = outcome.message
                dismissCreateSubtitles()
            }.onFailure { err ->
                _subtitleDialogStatus.value = null
                _subtitleDialogError.value = err.message ?: "Unable to save subtitles"
            }
        }
    }

    fun deleteSubtitlesFromDialog() {
        val target = _subtitleDialogItem.value ?: return
        if (_isSubtitleBusy.value) return
        viewModelScope.launch {
            _isSubtitleBusy.value = true
            _subtitleDialogError.value = null
            val res = repository.deleteSubtitlesForItem(target)
            _isSubtitleBusy.value = false
            res.onSuccess { updated ->
                if (_selectedMediaDetail.value?.id == updated.id) {
                    _selectedMediaDetail.value = updated
                }
                playbackController.updateActiveItemSubtitles(updated)
                _statusMessage.value = "Removed subtitles for \"${updated.title}\""
                dismissCreateSubtitles()
            }.onFailure { err ->
                _subtitleDialogError.value = err.message ?: "Unable to delete subtitles"
            }
        }
    }

    fun setShowAddMediaSheet(show: Boolean) { _showAddMediaSheet.value = show }
    fun setShowHostDialog(show: Boolean) { _showHostDialog.value = show }
    fun setShowStreamUrlDialog(show: Boolean) { _showStreamUrlDialog.value = show }
    fun setShowFilterSheet(show: Boolean) { _showFilterSheet.value = show }
    fun setShowProfileDialog(show: Boolean) { _showProfileDialog.value = show }
    fun setShowWatchStatisticsDialog(show: Boolean) { _showWatchStatisticsDialog.value = show }
    fun setShowConnectionHealthDialog(show: Boolean) {
        _showConnectionHealthDialog.value = show
        if (show && !preferences.isOfflineModeEnabled) {
            val now = System.currentTimeMillis()
            val healthMap = serverConnectionHealth.value
            val needsFreshTest = servers.value.any { srv ->
                val h = healthMap[srv.id]
                h == null || h.speedMbps == null || (now - h.measuredAtMs) > 30_000L
            }
            if (needsFreshTest) {
                runConnectionSpeedTest(includeSpeedTest = true)
            }
        }
    }

    fun runConnectionSpeedTest(serverId: String? = null, includeSpeedTest: Boolean = true) {
        if (preferences.isOfflineModeEnabled) return
        if (_isRunningSpeedTest.value) return
        viewModelScope.launch {
            _isRunningSpeedTest.value = true
            try {
                if (serverId.isNullOrBlank()) {
                    repository.measureAllServersConnection(includeSpeedTest = includeSpeedTest)
                } else {
                    repository.measureServerConnection(serverId, includeSpeedTest = includeSpeedTest)
                }
            } finally {
                _isRunningSpeedTest.value = false
            }
        }
    }

    fun setStatsSelectedProfileKey(profileKey: String) {
        _statsSelectedProfileKey.value = profileKey.ifBlank { WatchStatisticsAggregator.ALL_PROFILES_KEY }
    }

    fun dismissStatusMessage() { _statusMessage.value = null }
    fun dismissErrorMessage() { _errorMessage.value = null }

    fun completeInitialLanguageSelection(language: AppLanguage) {
        setAppLanguage(language)
        preferences.hasSelectedInitialLanguage = true
        _showInitialLanguageDialog.value = false
        if (!preferences.hasSeenOnboarding) {
            _showOnboardingDialog.value = true
        }
    }

    fun completeOnboarding() {
        preferences.hasSeenOnboarding = true
        _showOnboardingDialog.value = false
    }

    fun replayOnboarding() {
        _showOnboardingDialog.value = true
    }

    fun openRetroArchCoreLoader(targetItem: MediaItem? = null) {
        _retroArchDialogTarget.value = targetItem
        _showRetroArchDialog.value = true
    }

    fun dismissRetroArchCoreLoader() {
        _showRetroArchDialog.value = false
        _retroArchDialogTarget.value = null
    }

    fun setEmulatorEngineMode(mode: EmulationEngineMode) {
        preferences.emulatorEngineMode = mode.id
        _retroArchConfig.value = readRetroArchConfigFromPrefs()
    }

    fun setEmulatorNesCore(core: LibretroCore) {
        preferences.emulatorNesCore = core.id
        _retroArchConfig.value = readRetroArchConfigFromPrefs()
    }

    fun setEmulatorSnesCore(core: LibretroCore) {
        preferences.emulatorSnesCore = core.id
        _retroArchConfig.value = readRetroArchConfigFromPrefs()
    }

    fun setEmulatorShader(shader: RetroArchShader) {
        preferences.emulatorShader = shader.id
        _retroArchConfig.value = readRetroArchConfigFromPrefs()
    }

    fun setEmulatorFastForwardRatio(ratio: String) {
        preferences.emulatorFastForwardRatio = ratio
        _retroArchConfig.value = readRetroArchConfigFromPrefs()
    }

    fun setEmulatorRewindEnabled(enabled: Boolean) {
        preferences.emulatorRewindEnabled = enabled
        _retroArchConfig.value = readRetroArchConfigFromPrefs()
    }

    fun setEmulatorSaveSlot(slot: Int) {
        preferences.emulatorSaveSlot = slot
        _retroArchConfig.value = readRetroArchConfigFromPrefs()
    }

    fun closeEmulator() {
        _activeEmulatorItem.value = null
        _activeEmulatorEngineOverride.value = null
    }

    fun playGameWithEngine(item: MediaItem, engineOverride: EmulationEngineMode? = null) {
        playbackController.stopAndClose()
        _activeEmulatorEngineOverride.value = engineOverride
        _activeEmulatorItem.value = item
    }

    fun playMedia(item: MediaItem, queue: List<MediaItem>? = null, startFromBeginning: Boolean = false) {
        if (item.isEmulatedGame) {
            playGameWithEngine(item, null)
            return
        }
        val effectiveQueue = queue ?: filteredLibraryItems.value.ifEmpty { listOf(item) }
        _activeLiveIptvChannel.value = null
        playbackController.playMedia(
            item = item,
            queue = effectiveQueue,
            startFromBeginning = startFromBeginning,
            expandPlayer = true
        )
    }

    fun playFromUnifiedSource(source: UnifiedMediaSource, startFromBeginning: Boolean = false) {
        playMedia(
            item = source.item,
            queue = listOf(source.item),
            startFromBeginning = startFromBeginning
        )
    }

    fun setShowTvGuideScreen(show: Boolean) {
        _showTvGuideScreen.value = false
        if (show) {
            _selectedTab.value = MainTab.LIVE_TV
            _epgClockMs.value = System.currentTimeMillis()
        }
    }

    fun saveCustomVirtualChannel(channel: VirtualChannel) {
        viewModelScope.launch {
            val saved = channel.copy(
                name = channel.name.trim().ifBlank { "Channel ${channel.channelNumber}" },
                channelNumber = channel.channelNumber.coerceIn(1, 9999),
                updatedAtMs = System.currentTimeMillis()
            )
            repository.upsertVirtualChannel(saved)
            _epgClockMs.value = System.currentTimeMillis()
            _statusMessage.value = "Saved Ch ${saved.channelNumber} • ${saved.name}"
        }
    }

    fun togglePinVirtualChannel(channel: VirtualChannel) {
        viewModelScope.launch {
            repository.upsertVirtualChannel(
                channel.copy(
                    isPinned = !channel.isPinned,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteVirtualChannel(channelId: String) {
        viewModelScope.launch {
            repository.deleteVirtualChannel(channelId)
            _statusMessage.value = "Removed TV channel"
        }
    }

    fun tuneToChannel(channel: VirtualChannel) {
        val nowMs = System.currentTimeMillis()
        _epgClockMs.value = nowMs
        val scoped = ratingScopedMediaItems.value.let { items ->
            if (_isOfflineModeEnabled.value) items.filter { it.isAvailableOffline } else items
        }
        val (queue, seekOffsetMs) = AutoChannelEngine.buildTuneQueue(
            channel = channel,
            libraryItems = scoped,
            nowMs = nowMs
        )
        val firstItem = queue.firstOrNull()
        if (firstItem == null) {
            _errorMessage.value = "No matching media currently available for Ch ${channel.channelNumber}"
            return
        }
        _activeLiveIptvChannel.value = null
        playbackController.playMedia(
            item = firstItem,
            queue = queue,
            startFromBeginning = seekOffsetMs <= 0L,
            expandPlayer = true,
            overrideStartPositionMs = seekOffsetMs,
            liveChannel = LiveChannelPlaybackInfo(
                channelId = channel.id,
                channelNumber = channel.channelNumber,
                channelName = channel.name,
                accentColorHex = channel.accentColorHex
            )
        )
    }

    fun tuneToIptvChannel(channel: IptvChannel, nowPlayingTitle: String? = null) {
        if (!channel.hasPlayableStream) {
            _errorMessage.value = "Channel \"${channel.name}\" does not have a playable stream URL"
            return
        }
        playbackController.registerStreamHeaders(channel.streamUrl, channel.userAgent, channel.referer)
        val mediaItem = channel.toPlayableMediaItem(nowPlayingTitle)
        _activeLiveIptvChannel.value = channel
        val numericChannel = channel.channelNumber.substringBefore('.').toIntOrNull()
            ?: (channel.sortOrder + 1)
        playbackController.playMedia(
            item = mediaItem,
            queue = listOf(mediaItem),
            startFromBeginning = true,
            expandPlayer = true,
            liveChannel = LiveChannelPlaybackInfo(
                channelId = channel.id,
                channelNumber = numericChannel,
                channelName = channel.name,
                accentColorHex = if (channel.sourceType == com.example.data.model.IptvSourceType.HDHOMERUN) {
                    "#00FF87"
                } else {
                    "#00E5FF"
                }
            )
        )
    }

    fun importIptvFile(uri: Uri) {
        if (_isIptvBusy.value) return
        viewModelScope.launch {
            _isIptvBusy.value = true
            _errorMessage.value = null
            val res = iptvRepository.importLocalFile(uri)
            _isIptvBusy.value = false
            res.onSuccess { info ->
                _epgClockMs.value = System.currentTimeMillis()
                val parts = buildList {
                    if (info.channelsImported > 0) add("${info.channelsImported} channels")
                    if (info.programsImported > 0) add("${info.programsImported} EPG programs")
                }.joinToString(" & ")
                _statusMessage.value = "Imported ${info.source.name}: $parts"
            }.onFailure { err ->
                _errorMessage.value = err.message ?: "Could not import M3U / XML file"
            }
        }
    }

    fun importIptvRemoteUrl(
        name: String,
        m3uUrl: String,
        xmltvUrl: String = "",
        onComplete: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        if (_isIptvBusy.value) return
        viewModelScope.launch {
            _isIptvBusy.value = true
            _errorMessage.value = null
            val res = iptvRepository.importRemoteSource(name = name, m3uUrl = m3uUrl, xmltvUrl = xmltvUrl)
            _isIptvBusy.value = false
            res.onSuccess { info ->
                _epgClockMs.value = System.currentTimeMillis()
                val parts = buildList {
                    if (info.channelsImported > 0) add("${info.channelsImported} channels")
                    if (info.programsImported > 0) add("${info.programsImported} EPG programs")
                }.joinToString(" & ")
                _statusMessage.value = "Synced ${info.source.name}: $parts"
                onComplete(true, null)
            }.onFailure { err ->
                val msg = err.message ?: "Unable to load IPTV / XMLTV URL"
                _errorMessage.value = msg
                onComplete(false, msg)
            }
        }
    }

    fun discoverNetworkTuners() {
        if (_isDiscoveringTuners.value) return
        viewModelScope.launch {
            _isDiscoveringTuners.value = true
            val found = runCatching { iptvRepository.discoverHdHomeRunTuners() }.getOrDefault(emptyList())
            _discoveredTuners.value = found
            _isDiscoveringTuners.value = false
            if (found.isNotEmpty()) {
                _statusMessage.value = "Found ${found.size} network tuner ${if (found.size == 1) "device" else "devices"}"
            }
        }
    }

    fun probeManualHdHomeRun(
        hostOrUrl: String,
        onComplete: (DiscoveredTunerDevice?, String?) -> Unit
    ) {
        viewModelScope.launch {
            _isDiscoveringTuners.value = true
            val device = runCatching { iptvRepository.probeHdHomeRunHost(hostOrUrl) }.getOrNull()
            _isDiscoveringTuners.value = false
            if (device != null) {
                _discoveredTuners.value = (_discoveredTuners.value.filterNot { it.deviceId == device.deviceId }) + device
                onComplete(device, null)
            } else {
                onComplete(null, "No HDHomeRun /discover.json tuner found at \"$hostOrUrl\"")
            }
        }
    }

    fun addHdHomeRunDevice(
        device: DiscoveredTunerDevice,
        onComplete: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        if (_isIptvBusy.value) return
        viewModelScope.launch {
            _isIptvBusy.value = true
            val res = iptvRepository.addOrSyncHdHomeRunDevice(device)
            _isIptvBusy.value = false
            res.onSuccess { info ->
                _statusMessage.value = "Added ${device.friendlyName} (${info.channelsImported} channels)"
                onComplete(true, null)
            }.onFailure { err ->
                val msg = err.message ?: "Could not load HDHomeRun channel lineup"
                _errorMessage.value = msg
                onComplete(false, msg)
            }
        }
    }

    private fun resolveTargetUsbCoaxHost(): HostServerConfig? {
        val srvList = servers.value
        if (srvList.isEmpty()) return null
        val online = serverOnlineStatus.value
        val activeProfileSrv = activeHostProfile.value?.serverId
        return srvList.firstOrNull { it.id == activeProfileSrv && online[it.id] == true }
            ?: srvList.firstOrNull { online[it.id] == true }
            ?: srvList.firstOrNull { it.id == activeProfileSrv }
            ?: srvList.firstOrNull()
    }

    fun detectHostUsbCoaxTuners(silent: Boolean = false) {
        val server = resolveTargetUsbCoaxHost()
        if (server == null) {
            if (!silent) {
                _usbCoaxHostStatus.value = "Pair a Linux or Windows LootStream host first to scan USB coaxial tuners."
            }
            return
        }
        if (_isScanningUsbCoax.value) return
        viewModelScope.launch {
            _isScanningUsbCoax.value = true
            val res = LootStreamHostClient.detectHostUsbCoaxTuners(getApplication(), server)
            _isScanningUsbCoax.value = false
            res.onSuccess { info: HostUsbCoaxDetectResult ->
                _detectedUsbCoaxTuners.value = info.devices
                val devWord = if (info.devices.size == 1) "USB coax tuner" else "USB coax tuners"
                val baseMsg = if (info.devices.isNotEmpty()) {
                    "${server.name} (${info.platform.ifBlank { "Host" }}): ${info.devices.size} $devWord ready"
                } else {
                    info.lastMessage.ifBlank {
                        "Connected to ${server.name}. Plug in a USB coax antenna tuner or capture stick and tap Detect."
                    }
                }
                _usbCoaxHostStatus.value = baseMsg
                if (!silent && info.devices.isNotEmpty()) {
                    _statusMessage.value = baseMsg
                }
            }.onFailure { err ->
                if (!silent) {
                    _usbCoaxHostStatus.value = err.message ?: "Unable to reach host USB coax endpoint"
                }
            }
        }
    }

    fun scanHostUsbCoaxToM3u(
        deviceId: String,
        standard: String,
        country: String,
        freqMhz: String,
        channelName: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        val server = resolveTargetUsbCoaxHost()
        if (server == null) {
            onComplete(false, "Connect a Linux or Windows LootStream host first.")
            return
        }
        if (_isScanningUsbCoax.value || _isIptvBusy.value) return
        viewModelScope.launch {
            _isScanningUsbCoax.value = true
            _isIptvBusy.value = true
            _usbCoaxHostStatus.value = "Scanning USB coax static on ${server.name} & building .m3u..."
            val res = LootStreamHostClient.scanHostUsbCoaxToM3u(
                context = getApplication(),
                server = server,
                deviceId = deviceId,
                standard = standard,
                country = country,
                freqMhz = freqMhz,
                channelName = channelName,
                fileName = "usb_coax_antenna.m3u",
                autoImport = true
            )
            _isScanningUsbCoax.value = false
            res.onSuccess { scanRes ->
                scanRes.detectResult?.let { _detectedUsbCoaxTuners.value = it.devices }
                val m3uBody = scanRes.m3uText
                val plUrl = scanRes.playlist?.playlistUrl.orEmpty()
                val plTitle = scanRes.playlist?.fileName
                    ?.substringBeforeLast('.')
                    ?.ifBlank { "USB Coax (${server.name})" }
                    ?: "USB Coax (${server.name})"
                if (m3uBody.isNotBlank()) {
                    val importRes = iptvRepository.importRawM3uText(
                        name = plTitle,
                        m3uContent = m3uBody,
                        playlistUrl = plUrl,
                        sourceType = IptvSourceType.USB_COAX
                    )
                    _isIptvBusy.value = false
                    importRes.onSuccess { imported ->
                        _epgClockMs.value = System.currentTimeMillis()
                        val msg = "Created ${scanRes.playlist?.fileName ?: "usb_coax.m3u"} (${imported.channelsImported} ch) & added to Live TV"
                        _usbCoaxHostStatus.value = msg
                        _statusMessage.value = msg
                        onComplete(true, null)
                    }.onFailure { err ->
                        val msg = scanRes.message.ifBlank { err.message ?: "Generated .m3u had no playable channels" }
                        _usbCoaxHostStatus.value = msg
                        onComplete(false, msg)
                    }
                } else {
                    _isIptvBusy.value = false
                    val msg = scanRes.message.ifBlank { "No RF channels locked on antenna scan" }
                    _usbCoaxHostStatus.value = msg
                    onComplete(false, msg)
                }
            }.onFailure { err ->
                _isIptvBusy.value = false
                val msg = err.message ?: "USB coax scan failed on host"
                _usbCoaxHostStatus.value = msg
                onComplete(false, msg)
            }
        }
    }

    fun refreshIptvSource(sourceId: String) {
        if (_isIptvBusy.value) return
        viewModelScope.launch {
            _isIptvBusy.value = true
            val res = iptvRepository.refreshSource(sourceId)
            _isIptvBusy.value = false
            res.onSuccess { info ->
                _epgClockMs.value = System.currentTimeMillis()
                _statusMessage.value = "Refreshed ${info.source.name} (${info.channelsImported} channels)"
            }.onFailure { err ->
                _errorMessage.value = err.message ?: "Refresh failed"
            }
        }
    }

    fun deleteIptvSource(sourceId: String) {
        viewModelScope.launch {
            iptvRepository.deleteSource(sourceId)
            _statusMessage.value = "Removed IPTV / tuner source"
        }
    }

    fun toggleIptvChannelFavorite(channel: IptvChannel) {
        viewModelScope.launch {
            iptvRepository.toggleChannelFavorite(channel.id, !channel.isFavorite)
        }
    }

    fun startInstantDvrRecording(
        channel: IptvChannel,
        programTitle: String? = null,
        programSubtitle: String = "",
        durationMinutes: Int = 60
    ) {
        viewModelScope.launch {
            val active = dvrRecordings.value.firstOrNull {
                it.channelId == channel.id && it.status == DvrRecordingStatus.RECORDING
            }
            if (active != null) {
                _statusMessage.value = "Already recording ${channel.name}"
                return@launch
            }
            val title = programTitle?.takeIf { it.isNotBlank() }
                ?: iptvGuideRows.value.firstOrNull { it.channel.id == channel.id }?.nowPlaying?.title
                ?: "${channel.name} Live"
            iptvRepository.startInstantRecording(
                channel = channel,
                programTitle = title,
                programSubtitle = programSubtitle,
                durationMinutes = durationMinutes
            )
            _statusMessage.value = "DVR recording started: $title"
        }
    }

    fun scheduleDvrRecording(
        channel: IptvChannel,
        programTitle: String,
        programSubtitle: String = "",
        startTimeMs: Long,
        endTimeMs: Long
    ) {
        viewModelScope.launch {
            val rec = iptvRepository.scheduleRecording(
                channel = channel,
                programTitle = programTitle,
                programSubtitle = programSubtitle,
                startTimeMs = startTimeMs,
                endTimeMs = endTimeMs
            )
            _statusMessage.value = if (rec.status == DvrRecordingStatus.RECORDING) {
                "DVR recording started: ${rec.programTitle}"
            } else {
                "Scheduled DVR: ${rec.programTitle}"
            }
        }
    }

    fun stopDvrRecording(recordingId: String) {
        viewModelScope.launch {
            iptvRepository.stopRecording(recordingId)
            _statusMessage.value = "Stopping DVR recording and saving to library..."
        }
    }

    fun cancelDvrRecording(recordingId: String) {
        viewModelScope.launch {
            iptvRepository.cancelScheduledRecording(recordingId)
            _statusMessage.value = "Cancelled scheduled DVR recording"
        }
    }

    fun deleteDvrRecording(recordingId: String) {
        viewModelScope.launch {
            iptvRepository.deleteRecording(recordingId)
            _statusMessage.value = "Deleted DVR recording"
            refreshStorageMetrics()
        }
    }

    fun playDvrRecording(recording: DvrRecording) {
        if (recording.filePath.isBlank() || !java.io.File(recording.filePath).exists()) {
            _errorMessage.value = "Recording file not found on device"
            return
        }
        val mediaItem = recording.toPlayableMediaItem()
        _activeLiveIptvChannel.value = null
        playbackController.playMedia(
            item = mediaItem,
            queue = listOf(mediaItem),
            startFromBeginning = false,
            expandPlayer = true
        )
    }

    fun toggleRecordCurrentLiveChannel() {
        val liveCh = _activeLiveIptvChannel.value ?: return
        val existingRec = dvrRecordings.value.firstOrNull {
            it.channelId == liveCh.id && it.status == DvrRecordingStatus.RECORDING
        }
        if (existingRec != null) {
            stopDvrRecording(existingRec.id)
        } else {
            startInstantDvrRecording(liveCh, durationMinutes = 60)
        }
    }

    fun surfChannel(delta: Int) {
        val currentLiveIptv = _activeLiveIptvChannel.value
        if (currentLiveIptv != null) {
            val rows = iptvGuideRows.value.filter { it.channel.hasPlayableStream }
            if (rows.isEmpty()) return
            val curIdx = rows.indexOfFirst { it.channel.id == currentLiveIptv.id }
            val nextIdx = if (curIdx == -1) 0 else ((curIdx + delta) % rows.size + rows.size) % rows.size
            val nextRow = rows[nextIdx]
            tuneToIptvChannel(nextRow.channel, nextRow.nowPlaying?.title)
            return
        }
        val snapshots = channelGuideSnapshots.value.filter { it.nowPlaying != null }
        if (snapshots.isEmpty()) return
        val activeId = playbackState.value.activeChannel?.channelId
        val curIdx = snapshots.indexOfFirst { it.channel.id == activeId }
        val nextIdx = if (curIdx == -1) {
            0
        } else {
            ((curIdx + delta) % snapshots.size + snapshots.size) % snapshots.size
        }
        tuneToChannel(snapshots[nextIdx].channel)
    }

    fun buildChannelM3uPlaylist(): String =
        AutoChannelEngine.buildM3uPlaylist(channelGuideSnapshots.value)

    fun buildChannelXmltvGuide(): String =
        AutoChannelEngine.buildXmltvGuide(channelGuideSnapshots.value)

    fun discoverWifiHosts() {
        if (_isDiscoveringHosts.value) return
        viewModelScope.launch {
            _isDiscoveringHosts.value = true
            runCatching { repository.discoverAllHosts() }
                .onSuccess { hosts -> _discoveredHosts.value = hosts }
            _isDiscoveringHosts.value = false
        }
    }

    fun setUnifyMultiHostLibrary(enabled: Boolean) {
        preferences.unifyMultiHostLibrary = enabled
        _unifyMultiHostLibrary.value = enabled
    }

    fun setDedupeUnifiedTitles(enabled: Boolean) {
        preferences.dedupeUnifiedTitles = enabled
        _dedupeUnifiedTitles.value = enabled
    }

    fun setTailscaleRemoteEnabled(enabled: Boolean) {
        preferences.isTailscaleRemoteEnabled = enabled
        _isTailscaleRemoteEnabled.value = enabled
    }

    fun setRemoteTailscaleUrl(url: String) {
        val trimmed = url.trim()
        preferences.remoteTailscaleUrl = trimmed
        _remoteTailscaleUrl.value = trimmed
    }

    fun connectHostServer(
        url: String,
        pin: String,
        remoteUrl: String = "",
        onComplete: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        val effectiveRemote = remoteUrl.trim().ifBlank { _remoteTailscaleUrl.value }
        if (effectiveRemote.isNotBlank()) {
            setRemoteTailscaleUrl(effectiveRemote)
        }
        viewModelScope.launch {
            _isSyncing.value = true
            _errorMessage.value = null
            val res = repository.connectHostServer(url, pin, remoteUrl = effectiveRemote)
            _isSyncing.value = false
            res.onSuccess { srv ->
                _remoteTailscaleUrl.value = preferences.remoteTailscaleUrl
                _isTailscaleRemoteEnabled.value = preferences.isTailscaleRemoteEnabled
                _statusMessage.value = "Connected to ${srv.name} (${srv.itemCount} items synced)"
                onComplete(true, null)
                runConnectionSpeedTest(srv.id, includeSpeedTest = true)
                refreshStorageMetrics()
                enrichMissingMetadata(silent = true)
            }.onFailure { err ->
                val msg = formatHostError(err, "Unable to connect to LootStream PC Host")
                _errorMessage.value = msg
                onComplete(false, msg)
            }
        }
    }

    fun connectWithSixDigitCode(
        code: String,
        preferredUrl: String? = null,
        remoteUrl: String? = null,
        onComplete: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        val effectiveRemote = remoteUrl?.trim()?.ifBlank { null } ?: _remoteTailscaleUrl.value.ifBlank { null }
        if (!effectiveRemote.isNullOrBlank()) {
            setRemoteTailscaleUrl(effectiveRemote)
        }
        viewModelScope.launch {
            _isSyncing.value = true
            _errorMessage.value = null
            val res = repository.connectHostWithQuickCode(
                quickCode = code,
                knownHosts = _discoveredHosts.value,
                preferredUrl = preferredUrl,
                remoteUrl = effectiveRemote
            )
            _isSyncing.value = false
            res.onSuccess { srv ->
                _remoteTailscaleUrl.value = preferences.remoteTailscaleUrl
                _isTailscaleRemoteEnabled.value = preferences.isTailscaleRemoteEnabled
                _statusMessage.value = "Connected to ${srv.name} (${srv.itemCount} items synced)"
                onComplete(true, null)
                runConnectionSpeedTest(srv.id, includeSpeedTest = true)
                refreshStorageMetrics()
                enrichMissingMetadata(silent = true)
            }.onFailure { err ->
                val msg = formatHostError(err, "Unable to connect using 6-digit code")
                _errorMessage.value = msg
                onComplete(false, msg)
            }
        }
    }

    fun connectFromQrPayload(
        rawQr: String,
        onComplete: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        val parsed = LootStreamHostClient.parsePairQrPayload(rawQr)
        if (parsed == null) {
            val msg = "Not a valid LootStream Host QR code"
            _errorMessage.value = msg
            onComplete(false, msg)
            return
        }
        if (parsed.url.isNotBlank() && !LootStreamHostClient.isTailscaleAddress(parsed.url)) {
            preferences.localHostUrl = parsed.url
        } else if (parsed.url.isNotBlank() && preferences.localHostUrl.isBlank()) {
            preferences.localHostUrl = parsed.url
        }
        if (parsed.remoteUrl.isNotBlank()) {
            setRemoteTailscaleUrl(parsed.remoteUrl)
            setTailscaleRemoteEnabled(true)
        }
        viewModelScope.launch {
            _isSyncing.value = true
            _errorMessage.value = null
            val res = repository.connectHostServer(
                rawUrl = parsed.url,
                pin = "",
                quickCode = parsed.code,
                remoteUrl = parsed.remoteUrl
            )
            _isSyncing.value = false
            res.onSuccess { srv ->
                _remoteTailscaleUrl.value = preferences.remoteTailscaleUrl
                _isTailscaleRemoteEnabled.value = preferences.isTailscaleRemoteEnabled
                _statusMessage.value = "Connected to ${srv.name} (${srv.itemCount} items synced)"
                onComplete(true, null)
                runConnectionSpeedTest(srv.id, includeSpeedTest = true)
                refreshStorageMetrics()
                enrichMissingMetadata(silent = true)
            }.onFailure { err ->
                val msg = formatHostError(err, "Unable to pair from QR code")
                _errorMessage.value = msg
                onComplete(false, msg)
            }
        }
    }

    fun syncServer(serverId: String) {
        viewModelScope.launch {
            _isSyncing.value = true
            val res = repository.syncServer(serverId)
            _isSyncing.value = false
            res.onSuccess { count ->
                _statusMessage.value = "Synced $count media items"
                refreshStorageMetrics()
                enrichMissingMetadata(silent = true)
            }.onFailure { err ->
                _errorMessage.value = formatHostError(err, "Server sync failed")
            }
        }
    }

    fun syncAllServers(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _isSyncing.value = true
            val res = repository.syncAllServers()
            if (!silent) _isSyncing.value = false
            res.onSuccess { total ->
                if (!silent) {
                    _statusMessage.value = if (total > 0) "Synced $total items from servers" else "No active servers to sync"
                }
                refreshStorageMetrics()
                enrichMissingMetadata(silent = true)
            }.onFailure { err ->
                val msg = formatHostError(err, "Sync failed")
                if (!silent || err.isOfflineHostError()) {
                    _errorMessage.value = msg
                }
            }
        }
    }

    fun probeServersStatus() {
        viewModelScope.launch {
            repository.probeServersStatus()
        }
    }

    fun removeServer(serverId: String) {
        viewModelScope.launch {
            repository.removeServer(serverId)
            _statusMessage.value = "Server removed"
            refreshStorageMetrics()
        }
    }

    fun importLocalMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isSyncing.value = true
            val count = repository.importLocalMedia(uris)
            _isSyncing.value = false
            if (count > 0) {
                _statusMessage.value = "Imported $count local media ${if (count == 1) "file" else "files"}"
                refreshStorageMetrics()
                enrichMissingMetadata(silent = true)
            } else {
                _errorMessage.value = "Could not import selected media"
            }
        }
    }

    fun addDirectStreamUrl(
        title: String,
        streamUrl: String,
        mediaType: MediaType,
        posterUrl: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.addDirectStreamUrl(
                title = title,
                streamUrl = streamUrl,
                mediaType = mediaType,
                posterUrl = posterUrl
            )
            res.onSuccess { item ->
                _statusMessage.value = "Added stream \"${item.title}\""
                refreshStorageMetrics()
                onSuccess()
                enrichMissingMetadata(silent = true)
            }.onFailure { err ->
                _errorMessage.value = err.message ?: "Invalid stream URL"
            }
        }
    }

    fun enrichMissingMetadata(silent: Boolean = false, forceAll: Boolean = false) {
        if (_isEnrichingMetadata.value) return
        viewModelScope.launch {
            _isEnrichingMetadata.value = true
            val result = runCatching {
                repository.enrichLibraryMetadata(
                    dataSaverMode = preferences.isDataSaverMode,
                    forceAll = forceAll
                )
            }.getOrNull()
            _isEnrichingMetadata.value = false

            if (result == null) {
                if (!silent) _errorMessage.value = "Unable to refresh metadata"
                return@launch
            }
            if (!silent) {
                if (result.updatedCount > 0) {
                    _statusMessage.value = "Updated posters, episode names, plots & cast for ${result.updatedCount} titles"
                } else {
                    _statusMessage.value = "Library metadata is already up to date"
                }
            }
        }
    }

    fun refreshItemMetadata(item: MediaItem) {
        if (_enrichingItemId.value != null) return
        viewModelScope.launch {
            _enrichingItemId.value = item.id
            val res = repository.enrichSingleMediaItem(
                itemId = item.id,
                dataSaverMode = preferences.isDataSaverMode,
                forceRefresh = true
            )
            _enrichingItemId.value = null
            res.onSuccess { updated ->
                if (_selectedMediaDetail.value?.id == updated.id) {
                    _selectedMediaDetail.value = updated
                }
                _statusMessage.value = "Updated metadata for \"${updated.title}\""
            }.onFailure { err ->
                _errorMessage.value = err.message ?: "Metadata lookup failed"
            }
        }
    }

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch {
            val updated = repository.toggleFavorite(item)
            if (_selectedMediaDetail.value?.id == updated.id) {
                _selectedMediaDetail.value = updated
            }
        }
    }

    fun toggleWatchlist(item: MediaItem) {
        viewModelScope.launch {
            val updated = repository.toggleWatchlist(item)
            if (_selectedMediaDetail.value?.id == updated.id) {
                _selectedMediaDetail.value = updated
            }
        }
    }

    fun updateWatchStatus(item: MediaItem, status: WatchStatus) {
        viewModelScope.launch {
            val updated = repository.updateWatchStatus(item, status)
            if (_selectedMediaDetail.value?.id == updated.id) {
                _selectedMediaDetail.value = updated
            }
        }
    }

    fun deleteMediaItem(item: MediaItem) {
        viewModelScope.launch {
            if (playbackState.value.currentItem?.id == item.id) {
                playbackController.stopAndClose()
            }
            if (_activeEmulatorItem.value?.id == item.id) {
                _activeEmulatorItem.value = null
            }
            repository.deleteMediaItem(item.id)
            if (_selectedMediaDetail.value?.id == item.id) {
                _selectedMediaDetail.value = null
            }
            _statusMessage.value = "Removed \"${item.title}\""
            refreshStorageMetrics()
        }
    }

    fun clearLocalAndStreamMedia() {
        viewModelScope.launch {
            repository.clearLocalAndStreamMedia()
            _statusMessage.value = "Cleared local and URL stream entries"
            refreshStorageMetrics()
        }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val res = MediaBackupManager.exportToUri(getApplication(), preferences, uri)
            res.onSuccess { count ->
                _lastBackupStatus.value = preferences.lastBackupStatus
                _lastBackupTimestamp.value = preferences.lastBackupTimestamp
                _statusMessage.value = "Exported backup ($count media items)"
            }.onFailure { err ->
                _errorMessage.value = err.message ?: "Backup export failed"
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val res = MediaBackupManager.importFromUri(getApplication(), preferences, uri)
            res.onSuccess { summary ->
                syncPreferencesFromDisk()
                _lastBackupStatus.value = preferences.lastBackupStatus
                _lastBackupTimestamp.value = preferences.lastBackupTimestamp
                _statusMessage.value = "Restored ${summary.restoredItems} items & ${summary.restoredServers} servers"
                refreshStorageMetrics()
                enrichMissingMetadata(silent = true)
            }.onFailure { err ->
                _errorMessage.value = err.message ?: "Backup import failed"
            }
        }
    }

    fun setOfflineModeEnabled(enabled: Boolean) {
        preferences.isOfflineModeEnabled = enabled
        _isOfflineModeEnabled.value = enabled
        if (enabled) {
            _statusMessage.value = "Download Mode active — showing offline & local media"
        } else {
            _statusMessage.value = "Online Mode restored — showing full library"
            if (preferences.autoSyncServersOnOpen) {
                syncAllServers(silent = true)
            }
        }
    }

    fun downloadMediaItem(item: MediaItem) {
        if (item.isDownloadedOffline) {
            _statusMessage.value = "\"${item.title}\" is already saved offline"
            return
        }
        if (!item.supportsDownload) {
            _errorMessage.value = "Cannot download this media type"
            return
        }
        val queued = repository.enqueueDownload(item)
        if (queued) {
            _statusMessage.value = "Downloading \"${item.title}\" for offline viewing..."
        }
    }

    fun downloadMediaItems(items: List<MediaItem>, label: String = "episodes") {
        val candidates = items.filter { it.supportsDownload && !it.isDownloadedOffline }
        if (candidates.isEmpty()) {
            _statusMessage.value = "All $label are already saved offline"
            return
        }
        val queued = repository.enqueueBatchDownload(candidates)
        if (queued > 0) {
            _statusMessage.value = "Queued $queued $label for offline download"
        }
    }

    fun cancelMediaDownload(itemId: String) {
        repository.cancelDownload(itemId)
        _statusMessage.value = "Download cancelled"
    }

    fun removeOfflineDownload(item: MediaItem) {
        viewModelScope.launch {
            repository.removeDownloadedMedia(item)
            refreshStorageMetrics()
            _statusMessage.value = "Removed offline download for \"${item.title}\""
        }
    }

    fun removeAllOfflineDownloads() {
        viewModelScope.launch {
            val freed = repository.removeAllDownloadedMedia()
            refreshStorageMetrics()
            val freedMb = String.format(java.util.Locale.US, "%.1f MB", freed / (1024.0 * 1024.0))
            _statusMessage.value = "Removed all offline downloads ($freedMb freed)"
        }
    }

    fun clearImageAndHttpCaches() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                LootDropApplication.clearCoilImageCache(getApplication())
                ApiClient.clearHttpCache(getApplication())
                AppDatabase.vacuumAndCompact(getApplication())
            }
            refreshStorageMetrics()
            _statusMessage.value = "Cleared media caches & compacted database"
        }
    }

    fun refreshStorageMetrics() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            _storageMetrics.value = MediaStorageMetrics(
                diskCacheBytes = LootDropApplication.getDiskCacheSizeBytes(app),
                httpCacheBytes = LootDropApplication.getHttpCacheSizeBytes(app),
                databaseBytes = LootDropApplication.getDatabaseSizeBytes(app),
                offlineDownloadsBytes = LootDropApplication.getOfflineDownloadsSizeBytes(app)
            )
        }
    }

    fun clearProfileDialogError() {
        _profileDialogError.value = null
    }

    fun selectHostProfile(profile: HostProfile) {
        preferences.activeHostProfileKey = profile.compositeKey
        _activeHostProfileKey.value = profile.compositeKey
        _profileDialogError.value = null
        viewModelScope.launch {
            _isProfileActionBusy.value = true
            val res = repository.selectHostProfile(profile)
            _isProfileActionBusy.value = false
            res.onFailure { err ->
                if (err.isOfflineHostError()) {
                    _statusMessage.value = "Switched to ${profile.name} (${currentStrings().hostOfflineError})"
                } else {
                    _profileDialogError.value = formatHostError(err, "Unable to switch profile on host")
                }
            }.onSuccess {
                _statusMessage.value = "Profile: ${profile.name} (${profile.maxRating.label})"
            }
        }
    }

    fun createHostProfile(serverId: String, name: String, maxRating: ContentRatingLimit) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            _isProfileActionBusy.value = true
            _profileDialogError.value = null
            val res = repository.createHostProfile(serverId, trimmed, maxRating)
            _isProfileActionBusy.value = false
            res.onSuccess { payload ->
                val created = payload.profiles.firstOrNull { it.id == payload.activeProfileId }
                    ?: payload.profiles.lastOrNull()
                if (created != null) {
                    preferences.activeHostProfileKey = created.compositeKey
                    _activeHostProfileKey.value = created.compositeKey
                }
                _statusMessage.value = "Added profile \"$trimmed\" (${maxRating.label})"
            }.onFailure { err ->
                val msg = formatHostError(err, "Unable to create profile on host")
                _profileDialogError.value = msg
                _errorMessage.value = msg
            }
        }
    }

    fun updateHostProfile(
        profile: HostProfile,
        newName: String? = null,
        maxRating: ContentRatingLimit
    ) {
        viewModelScope.launch {
            _isProfileActionBusy.value = true
            _profileDialogError.value = null
            val res = repository.updateHostProfile(profile, newName, maxRating)
            _isProfileActionBusy.value = false
            res.onSuccess {
                _statusMessage.value = "${newName ?: profile.name}: ${maxRating.label}"
            }.onFailure { err ->
                val msg = formatHostError(err, "Unable to update profile")
                _profileDialogError.value = msg
                _errorMessage.value = msg
            }
        }
    }

    fun limitProfileToPg13(profile: HostProfile) {
        updateHostProfile(profile = profile, maxRating = ContentRatingLimit.PG_13)
    }

    fun deleteHostProfile(profile: HostProfile) {
        viewModelScope.launch {
            _isProfileActionBusy.value = true
            _profileDialogError.value = null
            val res = repository.deleteHostProfile(profile)
            _isProfileActionBusy.value = false
            res.onSuccess { payload ->
                if (preferences.activeHostProfileKey == profile.compositeKey) {
                    val next = payload.profiles.firstOrNull { it.id == payload.activeProfileId }
                        ?: payload.profiles.firstOrNull()
                    val nextKey = next?.compositeKey.orEmpty()
                    preferences.activeHostProfileKey = nextKey
                    _activeHostProfileKey.value = nextKey
                }
                _statusMessage.value = "Removed profile \"${profile.name}\""
            }.onFailure { err ->
                val msg = formatHostError(err, "Unable to delete profile")
                _profileDialogError.value = msg
                _errorMessage.value = msg
            }
        }
    }

    fun importCustomFont(uri: Uri) {
        viewModelScope.launch {
            when (val res = withContext(Dispatchers.IO) {
                CustomFontHelper.importFontFromUri(getApplication(), uri)
            }) {
                is CustomFontHelper.ImportResult.Success -> {
                    preferences.customFontPath = res.filePath
                    preferences.customFontName = res.displayName
                    _customFontPath.value = res.filePath
                    _customFontName.value = res.displayName
                    _statusMessage.value = "Applied font: ${res.displayName}"
                }
                is CustomFontHelper.ImportResult.Error -> {
                    _errorMessage.value = res.message
                }
            }
        }
    }

    fun resetCustomFont() {
        CustomFontHelper.clearCustomFonts(getApplication())
        preferences.customFontPath = ""
        preferences.customFontName = ""
        _customFontPath.value = ""
        _customFontName.value = ""
        _statusMessage.value = "Restored default typography"
    }

    // Preference Setters
    fun setThemeMode(mode: ThemeMode) {
        preferences.themeMode = mode
        _themeMode.value = mode
    }

    fun setAccentTheme(theme: AccentTheme) {
        preferences.accentTheme = theme
        _accentTheme.value = theme
    }

    fun setDarkBackgroundTheme(bg: BackgroundTheme) {
        preferences.darkBackgroundTheme = bg
        _darkBackgroundTheme.value = bg
    }

    fun setLightBackgroundTheme(bg: BackgroundTheme) {
        preferences.lightBackgroundTheme = bg
        _lightBackgroundTheme.value = bg
    }

    fun setCardDensity(density: CardDensity) {
        preferences.cardDensity = density
        _cardDensity.value = density
    }

    fun setDefaultTab(tab: MainTab) {
        preferences.defaultTab = tab
        _defaultTab.value = tab
    }

    fun setDefaultSourceFilter(source: MediaSourceType) {
        preferences.defaultSourceFilter = source
        _defaultSourceFilter.value = source
    }

    fun setDefaultPlaybackSpeed(speed: Float) {
        preferences.defaultPlaybackSpeed = speed
        _defaultPlaybackSpeed.value = speed
        playbackController.setPlaybackSpeed(speed)
    }

    fun setAutoPlayNext(enabled: Boolean) {
        preferences.autoPlayNext = enabled
        _autoPlayNext.value = enabled
    }

    fun setAutoSyncServersOnOpen(enabled: Boolean) {
        preferences.autoSyncServersOnOpen = enabled
        _autoSyncServersOnOpen.value = enabled
    }

    fun setShowDurationBadge(enabled: Boolean) {
        preferences.showDurationBadge = enabled
        _showDurationBadge.value = enabled
    }

    fun setShowResumeBar(enabled: Boolean) {
        preferences.showResumeBar = enabled
        _showResumeBar.value = enabled
    }

    fun setPlayerResizeMode(mode: PlayerResizeMode) {
        preferences.playerResizeMode = mode
        _playerResizeMode.value = mode
    }

    fun setAudioNightMode(level: AudioNightModeLevel) {
        preferences.audioNightMode = level
        _audioNightMode.value = level
        playbackController.setNightMode(level)
    }

    fun cycleAudioNightMode(): AudioNightModeLevel {
        val next = playbackController.cycleNightMode()
        _audioNightMode.value = next
        return next
    }

    fun setTranscodeMode(mode: TranscodeMode) {
        preferences.transcodeMode = mode
        _transcodeMode.value = mode
        playbackController.reloadWithTranscodeSettings(
            mode = mode,
            quality = _transcodeQuality.value,
            codec = _transcodeCodec.value
        )
    }

    fun setTranscodeQuality(quality: TranscodeQuality) {
        preferences.transcodeQuality = quality
        _transcodeQuality.value = quality
        playbackController.reloadWithTranscodeSettings(
            mode = _transcodeMode.value,
            quality = quality,
            codec = _transcodeCodec.value
        )
    }

    fun setTranscodeCodec(codec: TranscodeCodec) {
        preferences.transcodeCodec = codec
        _transcodeCodec.value = codec
        playbackController.reloadWithTranscodeSettings(
            mode = _transcodeMode.value,
            quality = _transcodeQuality.value,
            codec = codec
        )
    }

    fun cyclePlayerTranscodePreset() {
        val (nextMode, nextQuality) = playbackController.cycleTranscodePreset()
        _transcodeMode.value = nextMode
        _transcodeQuality.value = nextQuality
    }

    fun fallbackToHardwareTranscode() {
        val nextMode = if (_transcodeMode.value == TranscodeMode.DIRECT) TranscodeMode.AUTO_HW else _transcodeMode.value
        val nextQuality = if (_transcodeQuality.value == TranscodeQuality.ORIGINAL) TranscodeQuality.P720_4M else _transcodeQuality.value
        preferences.transcodeMode = nextMode
        preferences.transcodeQuality = nextQuality
        _transcodeMode.value = nextMode
        _transcodeQuality.value = nextQuality
        playbackController.reloadWithTranscodeSettings(
            mode = nextMode,
            quality = nextQuality,
            codec = _transcodeCodec.value
        )
    }

    fun refreshHostTranscodeCapabilities(serverId: String? = null) {
        viewModelScope.launch {
            val targetIds = if (!serverId.isNullOrBlank()) {
                listOf(serverId)
            } else {
                servers.value.filter { it.isActive }.map { it.id }
            }
            var refreshedCount = 0
            targetIds.forEach { id ->
                repository.refreshHostTranscodeCapabilities(id, refresh = true)
                    .onSuccess { refreshedCount++ }
            }
            if (refreshedCount > 0) {
                _statusMessage.value = "Updated Intel & AMD GPU probe for $refreshedCount host${if (refreshedCount == 1) "" else "s"}"
            }
        }
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        preferences.isAnimationsEnabled = enabled
        _isAnimationsEnabled.value = enabled
    }

    fun setLowEndOptimization(enabled: Boolean) {
        preferences.isLowEndOptimization = enabled
        _isLowEndOptimization.value = enabled
    }

    fun setTargetFrameRate(fps: TargetFrameRate) {
        preferences.targetFrameRate = fps
        _targetFrameRate.value = fps
    }

    fun setDpiOptimizationEnabled(enabled: Boolean) {
        preferences.isDpiOptimizationEnabled = enabled
        _isDpiOptimizationEnabled.value = enabled
    }

    fun setDpiScaleMode(mode: DpiScaleMode) {
        preferences.dpiScaleMode = mode
        _dpiScaleMode.value = mode
    }

    fun setDataSaverMode(enabled: Boolean) {
        preferences.isDataSaverMode = enabled
        _isDataSaverMode.value = enabled
    }

    fun setAppLanguage(language: AppLanguage) {
        preferences.appLanguage = language
        _appLanguage.value = language
        LocaleSyncHelper.applyAppLanguage(getApplication(), language)
    }

    fun checkForAppUpdates(manual: Boolean = true) {
        if (_appUpdateState.value is AppUpdateUiState.Checking ||
            _appUpdateState.value is AppUpdateUiState.Downloading
        ) return
        viewModelScope.launch {
            _appUpdateState.value = AppUpdateUiState.Checking
            val res = GitHubUpdateChecker.checkLatestRelease(
                context = getApplication(),
                currentVersionName = BuildConfig.VERSION_NAME
            )
            val checkedAt = System.currentTimeMillis()
            preferences.lastUpdateCheckMs = checkedAt
            _lastUpdateCheckMs.value = checkedAt

            res.onSuccess { release ->
                if (release != null) {
                    _appUpdateState.value = AppUpdateUiState.UpdateAvailable(release)
                    if (manual && preferences.dismissedUpdateVersion == release.releaseTag) {
                        preferences.dismissedUpdateVersion = ""
                        _dismissedUpdateVersion.value = ""
                    }
                    if (manual) {
                        _statusMessage.value = "Update ${release.releaseTag} available on GitHub"
                    }
                } else {
                    _appUpdateState.value = AppUpdateUiState.UpToDate(
                        currentVersion = BuildConfig.VERSION_NAME,
                        checkedAtMs = checkedAt
                    )
                    if (manual) {
                        _statusMessage.value = "LootStream v${BuildConfig.VERSION_NAME} is up to date"
                    }
                }
            }.onFailure { err ->
                val msg = err.message ?: "Unable to check GitHub Releases"
                _appUpdateState.value = AppUpdateUiState.Error(msg)
                if (manual) {
                    _errorMessage.value = msg
                }
            }
        }
    }

    fun downloadAndInstallUpdate(release: GitHubAppUpdateInfo) {
        if (_appUpdateState.value is AppUpdateUiState.Downloading) return
        viewModelScope.launch {
            var lastUiPercent = -1
            _appUpdateState.value = AppUpdateUiState.Downloading(
                release = release,
                progressPercent = 0,
                downloadedMb = 0f,
                totalMb = 0f
            )
            val downloadRes = GitHubUpdateChecker.downloadApkUpdate(
                context = getApplication(),
                release = release,
                onProgress = { downloaded, total ->
                    val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                    if (pct != lastUiPercent) {
                        lastUiPercent = pct
                        _appUpdateState.value = AppUpdateUiState.Downloading(
                            release = release,
                            progressPercent = pct,
                            downloadedMb = downloaded / (1024f * 1024f),
                            totalMb = if (total > 0L) total / (1024f * 1024f) else 0f
                        )
                    }
                }
            )
            downloadRes.onSuccess { apkFile ->
                val canInstall = GitHubUpdateChecker.canInstallPackages(getApplication())
                _appUpdateState.value = AppUpdateUiState.ReadyToInstall(
                    release = release,
                    apkFilePath = apkFile.absolutePath,
                    needsInstallPermission = !canInstall
                )
                if (canInstall) {
                    GitHubUpdateChecker.launchApkInstall(getApplication(), apkFile)
                        .onFailure { err ->
                            _errorMessage.value = err.message ?: "Unable to open APK installer"
                        }
                } else {
                    _statusMessage.value = "Allow unknown app installs to finish updating"
                }
            }.onFailure { err ->
                val msg = err.message ?: "Unable to download update APK"
                _appUpdateState.value = AppUpdateUiState.Error(msg, release)
                _errorMessage.value = msg
            }
        }
    }

    fun launchPendingApkInstall(): Boolean {
        val state = _appUpdateState.value as? AppUpdateUiState.ReadyToInstall ?: return false
        val apkFile = java.io.File(state.apkFilePath)
        if (!apkFile.exists()) {
            _appUpdateState.value = AppUpdateUiState.UpdateAvailable(state.release)
            _errorMessage.value = "Downloaded APK expired; please download again"
            return false
        }
        val canInstall = GitHubUpdateChecker.canInstallPackages(getApplication())
        if (!canInstall) {
            _appUpdateState.value = state.copy(needsInstallPermission = true)
            return false
        }
        _appUpdateState.value = state.copy(needsInstallPermission = false)
        GitHubUpdateChecker.launchApkInstall(getApplication(), apkFile)
            .onFailure { err ->
                _errorMessage.value = err.message ?: "Unable to launch package installer"
            }
        return true
    }

    fun refreshPendingInstallPermission(autoLaunchIfGranted: Boolean = false) {
        val state = _appUpdateState.value as? AppUpdateUiState.ReadyToInstall ?: return
        val canInstall = GitHubUpdateChecker.canInstallPackages(getApplication())
        if (state.needsInstallPermission && canInstall) {
            _appUpdateState.value = state.copy(needsInstallPermission = false)
            if (autoLaunchIfGranted) {
                launchPendingApkInstall()
            }
        } else if (!state.needsInstallPermission && !canInstall) {
            _appUpdateState.value = state.copy(needsInstallPermission = true)
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        preferences.autoCheckUpdates = enabled
        _autoCheckUpdates.value = enabled
        if (enabled && _appUpdateState.value is AppUpdateUiState.Idle) {
            checkForAppUpdates(manual = false)
        }
    }

    fun dismissAvailableUpdate(tag: String) {
        preferences.dismissedUpdateVersion = tag
        _dismissedUpdateVersion.value = tag
    }

    private fun syncPreferencesFromDisk() {
        _themeMode.value = preferences.themeMode
        _accentTheme.value = preferences.accentTheme
        _darkBackgroundTheme.value = preferences.darkBackgroundTheme
        _lightBackgroundTheme.value = preferences.lightBackgroundTheme
        _cardDensity.value = preferences.cardDensity
        _defaultTab.value = preferences.defaultTab
        _defaultSourceFilter.value = preferences.defaultSourceFilter
        _defaultPlaybackSpeed.value = preferences.defaultPlaybackSpeed
        _autoPlayNext.value = preferences.autoPlayNext
        _autoSyncServersOnOpen.value = preferences.autoSyncServersOnOpen
        _showDurationBadge.value = preferences.showDurationBadge
        _showResumeBar.value = preferences.showResumeBar
        _playerResizeMode.value = preferences.playerResizeMode
        _audioNightMode.value = preferences.audioNightMode
        playbackController.setNightMode(preferences.audioNightMode)
        _transcodeMode.value = preferences.transcodeMode
        _transcodeQuality.value = preferences.transcodeQuality
        _transcodeCodec.value = preferences.transcodeCodec
        _collectionsFilter.value = preferences.collectionsFilter
        _isAnimationsEnabled.value = preferences.isAnimationsEnabled
        _isLowEndOptimization.value = preferences.isLowEndOptimization
        _targetFrameRate.value = preferences.targetFrameRate
        _isDpiOptimizationEnabled.value = preferences.isDpiOptimizationEnabled
        _dpiScaleMode.value = preferences.dpiScaleMode
        _isDataSaverMode.value = preferences.isDataSaverMode
        _appLanguage.value = preferences.appLanguage
        _isOfflineModeEnabled.value = preferences.isOfflineModeEnabled
        _autoCheckUpdates.value = preferences.autoCheckUpdates
        _lastUpdateCheckMs.value = preferences.lastUpdateCheckMs
        _dismissedUpdateVersion.value = preferences.dismissedUpdateVersion
        _activeHostProfileKey.value = preferences.activeHostProfileKey
        _unifyMultiHostLibrary.value = preferences.unifyMultiHostLibrary
        _dedupeUnifiedTitles.value = preferences.dedupeUnifiedTitles
        _retroArchConfig.value = readRetroArchConfigFromPrefs()
    }

    override fun onCleared() {
        super.onCleared()
        playbackController.release()
    }
}
