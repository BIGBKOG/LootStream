package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.channels.AutoChannelEngine
import com.example.data.local.AppDatabase
import com.example.data.local.HostProfileEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.MediaServerEntity
import com.example.data.local.VirtualChannelEntity
import com.example.data.local.WatchSessionEntity
import com.example.data.model.ConnectionQualityTier
import com.example.data.model.ContentRatingLimit
import com.example.data.model.HostConnectionHealth
import com.example.data.model.HostProfile
import com.example.data.model.HostServerConfig
import com.example.data.model.HostTranscodeCapabilities
import com.example.data.model.MediaItem
import com.example.data.model.MediaLibraryStats
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.VirtualChannel
import com.example.data.model.WatchSession
import com.example.data.model.WatchStatus
import com.example.preferences.AppPreferences
import com.example.data.remote.ApiClient
import com.example.data.remote.DownloadCompletionEvent
import com.example.data.remote.DownloadTaskProgress
import com.example.data.remote.HostOfflineException
import com.example.data.remote.HostProfilesSyncPayload
import com.example.data.remote.LootStreamHostClient
import com.example.data.remote.MediaMetadataEnricher
import com.example.data.remote.MediaTitleParser
import com.example.data.remote.OfflineDownloadManager
import com.example.data.remote.isOfflineHostError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.UUID

data class MetadataEnrichmentResult(
    val updatedCount: Int,
    val hostConnected: Boolean,
    val providerConfigured: Boolean,
    val attemptedCount: Int
)

data class SubtitleOperationOutcome(
    val updatedItem: MediaItem,
    val content: String,
    val message: String
)

class MediaRepository(private val context: Context) {

    private val database = AppDatabase.getInstance(context)
    private val itemDao = database.mediaItemDao()
    private val serverDao = database.mediaServerDao()
    private val hostProfileDao = database.hostProfileDao()
    private val watchSessionDao = database.watchSessionDao()
    private val virtualChannelDao = database.virtualChannelDao()
    private val preferences = AppPreferences(context)
    val metadataEnricher = MediaMetadataEnricher(context)
    val offlineDownloadManager = OfflineDownloadManager(
        context = context,
        itemDao = itemDao,
        serverDao = serverDao,
        subtitleFetcher = { item -> readSubtitlesForItem(item) }
    )

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _serverOnlineStatus = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val serverOnlineStatus: StateFlow<Map<String, Boolean>> = _serverOnlineStatus.asStateFlow()

    private val _hostTranscodeCapabilities = MutableStateFlow<Map<String, HostTranscodeCapabilities>>(emptyMap())
    val hostTranscodeCapabilities: StateFlow<Map<String, HostTranscodeCapabilities>> = _hostTranscodeCapabilities.asStateFlow()

    private val _serverConnectionHealth = MutableStateFlow<Map<String, HostConnectionHealth>>(emptyMap())
    val serverConnectionHealth: StateFlow<Map<String, HostConnectionHealth>> = _serverConnectionHealth.asStateFlow()

    init {
        LootStreamHostClient.onServerRouteHealed = { serverId, newLocalUrl, newRemoteUrl ->
            repoScope.launch {
                applyHealedServerRoute(serverId, newLocalUrl, newRemoteUrl)
            }
        }
    }

    private suspend fun applyHealedServerRoute(
        serverId: String,
        newLocalUrl: String?,
        newRemoteUrl: String?
    ) {
        val existing = serverDao.getById(serverId) ?: return
        val cleanLocal = newLocalUrl?.trim()?.takeIf { it.isNotBlank() }
        val cleanRemote = newRemoteUrl?.trim()?.takeIf { it.isNotBlank() }
        val updatedLocal = cleanLocal ?: existing.serverUrl
        val updatedRemote = cleanRemote ?: existing.remoteUrl
        if (updatedLocal != existing.serverUrl || updatedRemote != existing.remoteUrl) {
            serverDao.upsert(
                existing.copy(
                    serverUrl = updatedLocal,
                    remoteUrl = updatedRemote
                )
            )
            if (cleanLocal != null && !LootStreamHostClient.isTailscaleAddress(cleanLocal)) {
                preferences.localHostUrl = cleanLocal
            }
            if (cleanRemote != null) {
                preferences.remoteTailscaleUrl = cleanRemote
            }
            ApiClient.registerHostCredentials(updatedLocal, updatedRemote, existing.accessToken)
        }
    }

    val activeDownloads: StateFlow<Map<String, DownloadTaskProgress>>
        get() = offlineDownloadManager.activeDownloads

    val downloadEvents: SharedFlow<DownloadCompletionEvent>
        get() = offlineDownloadManager.events

    fun observeMediaItems(): Flow<List<MediaItem>> =
        itemDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    fun observeServers(): Flow<List<HostServerConfig>> =
        serverDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    fun observeHostProfiles(): Flow<List<HostProfile>> =
        hostProfileDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    fun observeWatchSessions(): Flow<List<WatchSession>> =
        watchSessionDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    fun observeVirtualChannels(): Flow<List<VirtualChannel>> =
        virtualChannelDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun getAllMediaOnce(): List<MediaItem> =
        itemDao.getAllOnce().map { it.toDomain() }

    suspend fun getAllServersOnce(): List<HostServerConfig> =
        serverDao.getAllOnce().map { it.toDomain() }

    suspend fun getAllHostProfilesOnce(): List<HostProfile> =
        hostProfileDao.getAllOnce().map { it.toDomain() }

    suspend fun getAllWatchSessionsOnce(): List<WatchSession> =
        watchSessionDao.getAllOnce().map { it.toDomain() }

    fun computeStats(items: List<MediaItem>, servers: List<HostServerConfig>): MediaLibraryStats {
        var movieCount = 0
        var seriesCount = 0
        var gameCount = 0
        var audioCount = 0
        var videoCount = 0
        var streamUrlCount = 0
        var pcHostCount = 0
        var localCount = 0
        var continueWatchingCount = 0
        var favoritesCount = 0
        var watchedCount = 0
        var watchlistCount = 0
        var totalDurationMs = 0L
        var watchedDurationMs = 0L
        var downloadedCount = 0
        var downloadedBytes = 0L

        for (item in items) {
            when (item.mediaType) {
                MediaType.MOVIE -> movieCount++
                MediaType.SERIES, MediaType.EPISODE -> seriesCount++
                MediaType.GAME -> gameCount++
                MediaType.AUDIO -> audioCount++
                MediaType.VIDEO -> videoCount++
                MediaType.LIVE_STREAM, MediaType.ALL -> videoCount++
            }
            when (item.sourceType) {
                MediaSourceType.PC_HOST -> pcHostCount++
                MediaSourceType.LOCAL -> localCount++
                MediaSourceType.STREAM_URL -> streamUrlCount++
                MediaSourceType.ALL -> Unit
            }
            if (item.isDownloadedOffline) {
                downloadedCount++
                downloadedBytes += item.downloadedBytes.coerceAtLeast(0L)
            }
            if (item.isResumeAvailable) continueWatchingCount++
            if (item.isFavorite) favoritesCount++
            if (item.watchStatus == WatchStatus.WATCHED) {
                watchedCount++
                watchedDurationMs += item.durationMs
            } else if (item.playbackPositionMs > 0L) {
                watchedDurationMs += item.playbackPositionMs.coerceAtMost(item.durationMs)
            }
            if (item.isWatchlist) watchlistCount++
            totalDurationMs += item.durationMs.coerceAtLeast(0L)
        }

        return MediaLibraryStats(
            totalItems = items.size,
            movieCount = movieCount,
            seriesCount = seriesCount,
            gameCount = gameCount,
            audioCount = audioCount,
            videoCount = videoCount,
            streamUrlCount = streamUrlCount,
            pcHostCount = pcHostCount,
            localCount = localCount,
            continueWatchingCount = continueWatchingCount,
            favoritesCount = favoritesCount,
            watchedCount = watchedCount,
            watchlistCount = watchlistCount,
            totalDurationHours = totalDurationMs / 3_600_000.0,
            watchedDurationHours = watchedDurationMs / 3_600_000.0,
            connectedServersCount = servers.count { it.isActive },
            downloadedCount = downloadedCount,
            downloadedBytes = downloadedBytes
        )
    }

    suspend fun discoverLanHosts(): List<com.example.data.remote.DiscoveredHost> =
        LootStreamHostClient.discoverLanHosts(context)

    suspend fun discoverAllHosts(): List<com.example.data.remote.DiscoveredHost> =
        LootStreamHostClient.discoverAllHosts(context, getAllServersOnce())

    suspend fun connectHostServer(
        rawUrl: String,
        pin: String,
        quickCode: String = "",
        remoteUrl: String = ""
    ): Result<HostServerConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val localCandidate = rawUrl.trim()
                .takeIf { it.isNotEmpty() && !it.endsWith(".") }
                ?.let { LootStreamHostClient.normalizeEndpointUrl(it) }
                .orEmpty()
            val remoteCandidate = remoteUrl.trim()
                .takeIf { it.isNotEmpty() }
                ?.let { LootStreamHostClient.normalizeEndpointUrl(it) }
                .orEmpty()
            val primaryUrl = localCandidate.ifBlank { remoteCandidate }
            require(primaryUrl.isNotEmpty()) { "Host address cannot be empty" }
            val fallbackUrl = if (localCandidate.isNotBlank() && remoteCandidate != primaryUrl) {
                remoteCandidate
            } else {
                ""
            }
            val pairResult = LootStreamHostClient.pairWithHost(
                context = context,
                rawUrl = primaryUrl,
                pin = pin,
                quickCode = quickCode,
                remoteFallbackUrl = fallbackUrl
            ).getOrThrow()

            val effectiveLocal = localCandidate
                .ifBlank { pairResult.localUrl }
                .ifBlank { primaryUrl }
            val effectiveRemote = remoteCandidate
                .ifBlank { pairResult.remoteUrl }
            savePairedHostAndSync(effectiveLocal, effectiveRemote, pairResult)
        }
    }

    suspend fun connectHostWithQuickCode(
        quickCode: String,
        knownHosts: List<com.example.data.remote.DiscoveredHost>,
        preferredUrl: String? = null,
        remoteUrl: String? = null
    ): Result<HostServerConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedRemoteInput = remoteUrl?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { LootStreamHostClient.normalizeEndpointUrl(it) }
                .orEmpty()
            val (resolvedUrl, pairResult) = LootStreamHostClient.pairWithAnyDiscoveredHost(
                context = context,
                quickCode = quickCode,
                knownHosts = knownHosts,
                preferredUrl = preferredUrl,
                remoteUrl = normalizedRemoteInput.ifBlank { null }
            ).getOrThrow()

            val effectiveLocal = pairResult.localUrl.ifBlank { resolvedUrl }
            val effectiveRemote = normalizedRemoteInput.ifBlank { pairResult.remoteUrl }
            savePairedHostAndSync(effectiveLocal, effectiveRemote, pairResult)
        }
    }

    private suspend fun savePairedHostAndSync(
        normalizedUrl: String,
        remoteUrl: String,
        pairResult: com.example.data.remote.HostPairResult
    ): HostServerConfig {
        val cleanLocal = normalizedUrl.trim()
        val cleanRemote = remoteUrl.trim()
        if (cleanLocal.isNotBlank() && !LootStreamHostClient.isTailscaleAddress(cleanLocal)) {
            preferences.localHostUrl = cleanLocal
        } else if (cleanLocal.isNotBlank() && preferences.localHostUrl.isBlank()) {
            preferences.localHostUrl = cleanLocal
        }
        if (cleanRemote.isNotBlank()) {
            preferences.remoteTailscaleUrl = cleanRemote
        }
        if (pairResult.accessToken.isNotBlank()) {
            preferences.pairingToken = pairResult.accessToken
        }
        ApiClient.registerHostCredentials(cleanLocal, cleanRemote, pairResult.accessToken)

        val deviceId = UUID.randomUUID().toString()
        val config = HostServerConfig(
            id = pairResult.serverId,
            name = pairResult.serverName,
            serverUrl = cleanLocal,
            remoteUrl = cleanRemote,
            hostPlatform = pairResult.hostPlatform,
            accessToken = pairResult.accessToken,
            deviceId = deviceId,
            serverVersion = pairResult.serverVersion,
            lastSyncedAt = 0L,
            itemCount = 0,
            isActive = true
        )
        serverDao.upsert(MediaServerEntity.fromDomain(config))
        val syncedCount = syncServer(config.id).getOrElse { 0 }
        return config.copy(
            lastSyncedAt = System.currentTimeMillis(),
            itemCount = syncedCount
        )
    }

    private suspend fun persistProfilesPayload(payload: HostProfilesSyncPayload) {
        hostProfileDao.deleteByServerId(payload.serverId)
        if (payload.profiles.isNotEmpty()) {
            hostProfileDao.upsertAll(payload.profiles.map { HostProfileEntity.fromDomain(it) })
        }
    }

    suspend fun probeServersStatus() = withContext(Dispatchers.IO) {
        val servers = serverDao.getAllOnce().filter { it.isActive }
        if (servers.isEmpty()) return@withContext
        coroutineScope {
            servers.map { entity ->
                async(Dispatchers.IO) {
                    val server = entity.toDomain()
                    ApiClient.registerHostCredentials(server.serverUrl, server.remoteUrl, server.accessToken)
                    val t0 = System.nanoTime()
                    val res = LootStreamHostClient.probeServerStatus(context, server)
                    val probeMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L).toInt()
                    val activeUrl = LootStreamHostClient.getActiveBaseUrl(server)
                    val routeType = LootStreamHostClient.classifyConnectionRoute(activeUrl)
                    res.onSuccess { payload ->
                        _serverOnlineStatus.update { it + (server.id to true) }
                        val prev = _serverConnectionHealth.value[server.id]
                        val keepSpeed = prev?.takeIf { it.activeUrl == activeUrl && it.isOnline }?.speedMbps
                        val keepJitter = prev?.takeIf { it.activeUrl == activeUrl && it.isOnline }?.jitterMs
                        _serverConnectionHealth.update { map ->
                            map + (
                                server.id to HostConnectionHealth(
                                    serverId = server.id,
                                    serverName = server.name,
                                    activeUrl = activeUrl,
                                    routeType = routeType,
                                    tier = HostConnectionHealth.evaluateTier(
                                        pingMs = probeMs,
                                        speedMbps = keepSpeed,
                                        isOnline = true
                                    ),
                                    pingMs = probeMs,
                                    jitterMs = keepJitter,
                                    speedMbps = keepSpeed,
                                    measuredAtMs = System.currentTimeMillis(),
                                    isTesting = false
                                )
                            )
                        }
                        payload.transcodeCapabilities?.let { caps ->
                            _hostTranscodeCapabilities.update { it + (server.id to caps) }
                        }
                        if (payload.profiles.isNotEmpty()) {
                            persistProfilesPayload(payload)
                        }
                    }.onFailure { err ->
                        if (err.isOfflineHostError()) {
                            _serverOnlineStatus.update { it + (server.id to false) }
                            _serverConnectionHealth.update { map ->
                                map + (
                                    server.id to HostConnectionHealth(
                                        serverId = server.id,
                                        serverName = server.name,
                                        activeUrl = activeUrl,
                                        routeType = routeType,
                                        tier = ConnectionQualityTier.OFFLINE,
                                        measuredAtMs = System.currentTimeMillis(),
                                        isTesting = false,
                                        errorMessage = err.message ?: "Host offline"
                                    )
                                )
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun measureServerConnection(
        serverId: String,
        includeSpeedTest: Boolean = true
    ): HostConnectionHealth? = withContext(Dispatchers.IO) {
        val server = serverDao.getById(serverId)?.toDomain() ?: return@withContext null
        ApiClient.registerHostCredentials(server.serverUrl, server.remoteUrl, server.accessToken)
        val previous = _serverConnectionHealth.value[server.id]
        _serverConnectionHealth.update { map ->
            map + (
                server.id to (previous?.copy(isTesting = true) ?: HostConnectionHealth(
                    serverId = server.id,
                    serverName = server.name,
                    activeUrl = LootStreamHostClient.getActiveBaseUrl(server),
                    routeType = LootStreamHostClient.classifyConnectionRoute(LootStreamHostClient.getActiveBaseUrl(server)),
                    tier = ConnectionQualityTier.CHECKING,
                    isTesting = true
                ))
            )
        }
        val measured = LootStreamHostClient.measureServerConnection(
            context = context,
            server = server,
            includeSpeedTest = includeSpeedTest
        )
        // If we did a lightweight ping-only check on the same route, preserve recent speed sample
        val finalHealth = if (!includeSpeedTest && measured.isOnline && previous != null &&
            previous.activeUrl == measured.activeUrl && previous.speedMbps != null &&
            (System.currentTimeMillis() - previous.measuredAtMs) < 10 * 60_000L
        ) {
            measured.copy(
                speedMbps = previous.speedMbps,
                tier = HostConnectionHealth.evaluateTier(
                    pingMs = measured.pingMs,
                    speedMbps = previous.speedMbps,
                    isOnline = true
                )
            )
        } else {
            measured
        }
        _serverOnlineStatus.update { it + (server.id to finalHealth.isOnline) }
        _serverConnectionHealth.update { it + (server.id to finalHealth) }
        finalHealth
    }

    suspend fun measureAllServersConnection(includeSpeedTest: Boolean = true) = withContext(Dispatchers.IO) {
        val servers = serverDao.getAllOnce().filter { it.isActive }
        if (servers.isEmpty()) return@withContext
        coroutineScope {
            servers.map { entity ->
                async(Dispatchers.IO) {
                    measureServerConnection(entity.id, includeSpeedTest = includeSpeedTest)
                }
            }.awaitAll()
        }
    }

    suspend fun refreshHostTranscodeCapabilities(
        serverId: String,
        refresh: Boolean = true
    ): Result<HostTranscodeCapabilities> = withContext(Dispatchers.IO) {
        runCatching {
            val server = serverDao.getById(serverId)?.toDomain()
                ?: error("Host server configuration not found")
            val caps = LootStreamHostClient.fetchTranscodeCapabilities(
                context = context,
                server = server,
                refresh = refresh
            ).getOrThrow()
            _serverOnlineStatus.update { it + (server.id to true) }
            _hostTranscodeCapabilities.update { it + (server.id to caps) }
            caps
        }.onFailure { err ->
            if (err.isOfflineHostError()) {
                _serverOnlineStatus.update { it + (serverId to false) }
            }
        }
    }

    suspend fun createHostProfile(
        serverId: String,
        name: String,
        maxRating: ContentRatingLimit
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val server = serverDao.getById(serverId)?.toDomain()
                ?: error("Host server configuration not found")
            val payload = LootStreamHostClient.createHostProfile(
                context = context,
                server = server,
                name = name,
                maxRating = maxRating,
                select = true
            ).getOrThrow()
            _serverOnlineStatus.update { it + (server.id to true) }
            persistProfilesPayload(payload)
            payload
        }.onFailure { err ->
            if (err.isOfflineHostError()) {
                _serverOnlineStatus.update { it + (serverId to false) }
            }
        }
    }

    suspend fun selectHostProfile(profile: HostProfile): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            // Update local active flag right away so offline profile switching keeps phone responsive
            val existing = hostProfileDao.getByServerOnce(profile.serverId)
            if (existing.isNotEmpty()) {
                hostProfileDao.upsertAll(
                    existing.map { it.copy(isActiveOnHost = it.profileId == profile.id) }
                )
            }
            val server = serverDao.getById(profile.serverId)?.toDomain()
                ?: error("Host server configuration not found")
            val payload = LootStreamHostClient.selectHostProfile(context, server, profile.id).getOrThrow()
            _serverOnlineStatus.update { it + (server.id to true) }
            persistProfilesPayload(payload)
            payload
        }.onFailure { err ->
            if (err.isOfflineHostError()) {
                _serverOnlineStatus.update { it + (profile.serverId to false) }
            }
        }
    }

    suspend fun updateHostProfile(
        profile: HostProfile,
        newName: String? = null,
        maxRating: ContentRatingLimit
    ): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val server = serverDao.getById(profile.serverId)?.toDomain()
                ?: error("Host server configuration not found")
            val payload = LootStreamHostClient.updateHostProfile(
                context = context,
                server = server,
                profileId = profile.id,
                name = newName,
                maxRating = maxRating
            ).getOrThrow()
            _serverOnlineStatus.update { it + (server.id to true) }
            persistProfilesPayload(payload)
            payload
        }.onFailure { err ->
            if (err.isOfflineHostError()) {
                _serverOnlineStatus.update { it + (profile.serverId to false) }
            }
        }
    }

    suspend fun deleteHostProfile(profile: HostProfile): Result<HostProfilesSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val server = serverDao.getById(profile.serverId)?.toDomain()
                ?: error("Host server configuration not found")
            val payload = LootStreamHostClient.deleteHostProfile(context, server, profile.id).getOrThrow()
            _serverOnlineStatus.update { it + (server.id to true) }
            persistProfilesPayload(payload)
            payload
        }.onFailure { err ->
            if (err.isOfflineHostError()) {
                _serverOnlineStatus.update { it + (profile.serverId to false) }
            }
        }
    }

    suspend fun syncServer(serverId: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val entity = serverDao.getById(serverId) ?: error("Host configuration not found")
            val server = entity.toDomain()
            val syncResult = LootStreamHostClient.fetchLibraryResult(context, server).getOrThrow()
            _serverOnlineStatus.update { it + (server.id to true) }
            val fetchedItems = syncResult.items

            val profilesPayload = syncResult.profilesPayload
                ?: LootStreamHostClient.fetchHostProfiles(context, server).getOrNull()
            if (profilesPayload != null) {
                persistProfilesPayload(profilesPayload)
            }
            if (_hostTranscodeCapabilities.value[server.id] == null) {
                LootStreamHostClient.fetchTranscodeCapabilities(context, server, refresh = false)
                    .onSuccess { caps ->
                        _hostTranscodeCapabilities.update { it + (server.id to caps) }
                    }
            }

            // Sync host metadata updates (including desktop Fix Match corrections) while preserving local enrichment if host has none
            val existingById = itemDao.getAllOnce().associateBy { it.id }
            val merged = fetchedItems.map { item ->
                val prev = existingById[item.id]?.toDomain()
                val preservedWatchlist = prev?.isWatchlist ?: item.isWatchlist
                val preservedAddedAt = prev?.addedAt ?: item.addedAt
                val hostHasNewerMeta = item.metadataFetchedAt > 0L &&
                    (prev == null || item.metadataFetchedAt >= prev.metadataFetchedAt)
                val keepPrevEnriched = !hostHasNewerMeta && prev != null && prev.metadataFetchedAt > 0L
                val hostHasRealEpisodeBackdrop = item.mediaType == MediaType.EPISODE &&
                    item.backdropUrl.isNotBlank() &&
                    item.backdropUrl != item.posterUrl
                val prevHasStaleEpisodeBackdrop = prev != null && prev.mediaType == MediaType.EPISODE &&
                    (prev.backdropUrl.isBlank() || (prev.posterUrl.isNotBlank() && prev.backdropUrl == prev.posterUrl))
                val mergedBackdrop = when {
                    hostHasRealEpisodeBackdrop && (hostHasNewerMeta || prevHasStaleEpisodeBackdrop) -> item.backdropUrl
                    keepPrevEnriched && prev.backdropUrl.isNotBlank() && !prevHasStaleEpisodeBackdrop -> prev.backdropUrl
                    item.backdropUrl.isNotBlank() -> item.backdropUrl
                    prevHasStaleEpisodeBackdrop -> ""
                    else -> prev?.backdropUrl.orEmpty()
                }
                val mergedSubtitleUrl = when {
                    item.subtitleUrl.isNotBlank() -> item.subtitleUrl
                    prev?.subtitleUrl?.startsWith("file://", ignoreCase = true) == true -> prev.subtitleUrl
                    else -> ""
                }
                val mergedContentRating = when {
                    hostHasNewerMeta -> item.contentRating.ifBlank { prev?.contentRating.orEmpty() }
                    else -> item.contentRating.ifBlank { prev?.contentRating.orEmpty() }
                }
                val validOfflinePath = prev?.offlineFilePath
                    ?.takeIf { it.isNotBlank() && File(it).exists() }
                    .orEmpty()
                val validOfflineSub = if (validOfflinePath.isNotBlank()) {
                    prev?.offlineSubtitlePath?.takeIf { it.isNotBlank() && File(it).exists() }.orEmpty()
                } else ""
                val localProgressNewer = prev != null && prev.lastPlayedAt > item.lastPlayedAt
                MediaItemEntity.fromDomain(
                    item.copy(
                        title = if (keepPrevEnriched && prev.title.isNotBlank()) prev.title else item.title,
                        posterUrl = if (keepPrevEnriched && prev.posterUrl.isNotBlank()) prev.posterUrl else item.posterUrl.ifBlank { prev?.posterUrl.orEmpty() },
                        backdropUrl = mergedBackdrop,
                        overview = if (keepPrevEnriched && prev.overview.isNotBlank()) prev.overview else item.overview.ifBlank { prev?.overview.orEmpty() },
                        releaseYear = if (hostHasNewerMeta) (item.releaseYear ?: prev?.releaseYear) else (prev?.releaseYear ?: item.releaseYear),
                        communityRating = if (hostHasNewerMeta) (item.communityRating ?: prev?.communityRating) else (prev?.communityRating ?: item.communityRating),
                        genres = if (hostHasNewerMeta) item.genres.ifEmpty { prev?.genres.orEmpty() } else (prev?.genres?.ifEmpty { item.genres } ?: item.genres),
                        cast = if (hostHasNewerMeta) item.cast.ifEmpty { prev?.cast.orEmpty() } else (prev?.cast?.ifEmpty { item.cast } ?: item.cast),
                        director = if (hostHasNewerMeta) item.director.ifBlank { prev?.director.orEmpty() } else (prev?.director?.ifBlank { item.director } ?: item.director),
                        imdbId = if (hostHasNewerMeta) item.imdbId.ifBlank { prev?.imdbId.orEmpty() } else (prev?.imdbId?.ifBlank { item.imdbId } ?: item.imdbId),
                        contentRating = mergedContentRating,
                        metadataFetchedAt = if (hostHasNewerMeta) item.metadataFetchedAt else (prev?.metadataFetchedAt ?: item.metadataFetchedAt),
                        playbackPositionMs = if (localProgressNewer) prev.playbackPositionMs else item.playbackPositionMs,
                        watchStatus = if (localProgressNewer) prev.watchStatus else item.watchStatus,
                        playCount = maxOf(item.playCount, prev?.playCount ?: 0),
                        lastPlayedAt = maxOf(item.lastPlayedAt, prev?.lastPlayedAt ?: 0L),
                        isWatchlist = preservedWatchlist,
                        addedAt = preservedAddedAt,
                        subtitleUrl = mergedSubtitleUrl,
                        offlineFilePath = validOfflinePath,
                        offlineSubtitlePath = validOfflineSub,
                        downloadedBytes = if (validOfflinePath.isNotBlank()) (prev?.downloadedBytes ?: 0L) else 0L,
                        downloadedAt = if (validOfflinePath.isNotBlank()) (prev?.downloadedAt ?: 0L) else 0L
                    )
                )
            }

            itemDao.deleteByServerId(server.id)
            if (merged.isNotEmpty()) {
                itemDao.upsertAll(merged)
            }
            watchSessionDao.deleteHostSyncedByServerId(server.id)
            val existingWatchIds = watchSessionDao.getAllOnce().map { it.id }.toSet()
            val hostOnlyWatchEvents = syncResult.watchEvents
                .filter { evt -> evt.id !in existingWatchIds }
                .map { WatchSessionEntity.fromDomain(it) }
            if (hostOnlyWatchEvents.isNotEmpty()) {
                watchSessionDao.upsertAll(hostOnlyWatchEvents)
            }
            val hostGames = fetchedItems.filter { it.isEmulatedGame }
            if (hostGames.isNotEmpty()) {
                runCatching {
                    com.example.emulator.GameSaveSyncManager.syncServerGamesAutomatically(
                        context = context,
                        server = server,
                        hostGameItems = hostGames
                    )
                }
            }
            serverDao.upsert(
                entity.copy(
                    lastSyncedAt = System.currentTimeMillis(),
                    itemCount = merged.size
                )
            )
            merged.size
        }.onFailure { err ->
            if (err.isOfflineHostError()) {
                _serverOnlineStatus.update { it + (serverId to false) }
            }
        }
    }

    suspend fun syncAllServers(): Result<Int> = withContext(Dispatchers.IO) {
        val servers = serverDao.getAllOnce().filter { it.isActive }
        if (servers.isEmpty()) return@withContext Result.success(0)
        var totalSynced = 0
        var offlineError: HostOfflineException? = null
        var otherError: Throwable? = null
        for (srv in servers) {
            val res = syncServer(srv.id)
            res.onSuccess { count ->
                totalSynced += count
            }.onFailure { err ->
                if (err.isOfflineHostError()) {
                    if (offlineError == null) {
                        offlineError = err as? HostOfflineException ?: HostOfflineException("Host computer is offline", err)
                    }
                } else if (otherError == null) {
                    otherError = err
                }
            }
        }
        when {
            offlineError != null -> Result.failure(offlineError)
            otherError != null && totalSynced == 0 -> Result.failure(otherError)
            else -> Result.success(totalSynced)
        }
    }

    suspend fun removeServer(serverId: String) = withContext(Dispatchers.IO) {
        val serverItems = itemDao.getAllOnce().map { it.toDomain() }.filter { it.serverId == serverId }
        for (item in serverItems) {
            if (item.isDownloadedOffline) {
                offlineDownloadManager.removeDownloadedItem(item)
            }
        }
        itemDao.deleteByServerId(serverId)
        hostProfileDao.deleteByServerId(serverId)
        watchSessionDao.deleteByServerId(serverId)
        serverDao.deleteById(serverId)
        _serverOnlineStatus.update { it - serverId }
        _hostTranscodeCapabilities.update { it - serverId }
        _serverConnectionHealth.update { it - serverId }
    }

    suspend fun importLocalMedia(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext 0
        val resolver = context.contentResolver
        val imported = mutableListOf<MediaItemEntity>()
        val thumbDir = File(context.cacheDir, "local_thumbs").apply { mkdirs() }

        for (uri in uris) {
            runCatching {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            var displayName = ""
            var sizeBytes = 0L
            runCatching {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx).orEmpty()
                        if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }

            val mimeType = resolver.getType(uri).orEmpty()
            val cleanFileTitle = displayName
                .substringBeforeLast('.')
                .replace('_', ' ')
                .ifBlank { uri.lastPathSegment?.substringAfterLast('/') ?: "Local Media" }

            val extLower = displayName.substringAfterLast('.', "").lowercase()
            if (extLower in setOf("nes", "sfc", "smc", "zip")) {
                val inspectedRom = com.example.emulator.RomStreamLoader.inspectLocalRomFromUri(
                    context = context,
                    uri = uri,
                    displayName = displayName,
                    sizeBytes = sizeBytes
                )
                if (inspectedRom != null) {
                    val stableId = "local_${uri.toString().hashCode().toUInt()}"
                    imported.add(
                        MediaItemEntity.fromDomain(
                            MediaItem(
                                id = stableId,
                                title = inspectedRom.cleanTitle,
                                subtitle = "${inspectedRom.system.label} ROM • Device Storage",
                                overview = "Playable ${inspectedRom.system.label} cartridge (${inspectedRom.entryName})",
                                mediaType = MediaType.GAME,
                                sourceType = MediaSourceType.LOCAL,
                                streamUrl = uri.toString(),
                                posterUrl = "",
                                codecBadge = inspectedRom.system.label,
                                addedAt = System.currentTimeMillis(),
                                fileSizeBytes = inspectedRom.fileSizeBytes
                            )
                        )
                    )
                    continue
                } else if (extLower == "zip") {
                    continue
                }
            }

            var durationMs = 0L
            var metaTitle = ""
            var artist = ""
            var album = ""
            var codecBadge = ""
            var thumbPath = ""

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0

                val isAudio = mimeType.startsWith("audio/") || (width == 0 && height == 0 && album.isNotBlank())
                val ext = displayName.substringAfterLast('.', "").uppercase()
                codecBadge = when {
                    maxOf(width, height) >= 3800 -> "4K"
                    maxOf(width, height) >= 1900 -> "1080P"
                    maxOf(width, height) >= 1200 -> "720P"
                    ext.isNotBlank() && ext.length <= 5 -> ext
                    isAudio -> "AUDIO"
                    else -> "LOCAL"
                }

                val embeddedPic = retriever.embeddedPicture
                val frameBitmap = if (embeddedPic == null && !isAudio) {
                    runCatching { retriever.getFrameAtTime(1_000_000L) }.getOrNull()
                } else null

                val hashKey = uri.toString().hashCode().toString().replace("-", "m")
                val thumbFile = File(thumbDir, "thumb_$hashKey.jpg")
                if (embeddedPic != null) {
                    FileOutputStream(thumbFile).use { it.write(embeddedPic) }
                    thumbPath = Uri.fromFile(thumbFile).toString()
                } else if (frameBitmap != null) {
                    FileOutputStream(thumbFile).use { out ->
                        frameBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out)
                    }
                    frameBitmap.recycle()
                    thumbPath = Uri.fromFile(thumbFile).toString()
                }

                val preferredMetaTitle = metaTitle.takeIf {
                    it.isNotBlank() && !MediaTitleParser.isJunkEmbeddedTitle(it)
                }.orEmpty()
                val rawTitle = preferredMetaTitle.ifBlank { cleanFileTitle }
                val stableId = "local_${uri.toString().hashCode().toUInt()}"
                val baseItem = MediaItem(
                    id = stableId,
                    title = rawTitle,
                    subtitle = "",
                    overview = if (displayName.isNotBlank()) "Imported from device: $displayName" else "Local device media file",
                    mediaType = if (isAudio) MediaType.AUDIO else MediaType.VIDEO,
                    sourceType = MediaSourceType.LOCAL,
                    streamUrl = uri.toString(),
                    posterUrl = thumbPath,
                    durationMs = durationMs,
                    codecBadge = codecBadge,
                    addedAt = System.currentTimeMillis(),
                    fileSizeBytes = sizeBytes
                )
                val parsed = if (!isAudio) MediaTitleParser.parse(baseItem) else null
                val mediaType = when {
                    isAudio -> MediaType.AUDIO
                    parsed?.isGame == true -> MediaType.GAME
                    parsed?.seasonNumber != null && parsed.episodeNumber != null -> MediaType.EPISODE
                    else -> MediaType.VIDEO
                }
                val cleanedTitle = when {
                    isAudio -> rawTitle
                    mediaType == MediaType.EPISODE && !parsed?.episodeTitleHint.isNullOrBlank() ->
                        parsed?.episodeTitleHint ?: rawTitle
                    else -> parsed?.cleanTitle?.ifBlank { rawTitle } ?: rawTitle
                }
                val subtitle = when {
                    isAudio -> listOf(artist, album).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "Device Audio" }
                    mediaType == MediaType.EPISODE && parsed != null -> {
                        val sxe = String.format(java.util.Locale.US, "S%02dE%02d", parsed.seasonNumber, parsed.episodeNumber)
                        listOfNotNull(parsed.extractedSeriesName, sxe, codecBadge.takeIf { it.isNotBlank() }).joinToString(" • ")
                    }
                    else -> listOfNotNull(
                        codecBadge.takeIf { it.isNotBlank() },
                        "Device Storage"
                    ).joinToString(" • ")
                }

                imported.add(
                    MediaItemEntity.fromDomain(
                        baseItem.copy(
                            title = cleanedTitle,
                            mediaType = mediaType,
                            subtitle = subtitle,
                            releaseYear = parsed?.year,
                            imdbId = parsed?.imdbId.orEmpty(),
                            seriesName = if (mediaType == MediaType.EPISODE) parsed?.extractedSeriesName else null,
                            seasonNumber = if (mediaType == MediaType.EPISODE) parsed?.seasonNumber else null,
                            episodeNumber = if (mediaType == MediaType.EPISODE) parsed?.episodeNumber else null
                        )
                    )
                )
            } catch (_: Throwable) {
                val isAudio = mimeType.startsWith("audio/")
                val ext = displayName.substringAfterLast('.', "").uppercase()
                val stableId = "local_${uri.toString().hashCode().toUInt()}"
                imported.add(
                    MediaItemEntity.fromDomain(
                        MediaItem(
                            id = stableId,
                            title = cleanFileTitle,
                            subtitle = if (isAudio) "Device Audio" else "Device Video",
                            overview = "Imported from device storage",
                            mediaType = if (isAudio) MediaType.AUDIO else MediaType.VIDEO,
                            sourceType = MediaSourceType.LOCAL,
                            streamUrl = uri.toString(),
                            posterUrl = "",
                            durationMs = durationMs,
                            codecBadge = ext.ifBlank { if (isAudio) "AUDIO" else "LOCAL" },
                            addedAt = System.currentTimeMillis(),
                            fileSizeBytes = sizeBytes
                        )
                    )
                )
            } finally {
                runCatching { retriever.release() }
            }
        }

        if (imported.isNotEmpty()) {
            itemDao.upsertAll(imported)
        }
        imported.size
    }

    suspend fun addDirectStreamUrl(
        title: String,
        streamUrl: String,
        mediaType: MediaType,
        posterUrl: String = "",
        subtitle: String = ""
    ): Result<MediaItem> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmedUrl = streamUrl.trim()
            require(trimmedUrl.startsWith("http://", true) || trimmedUrl.startsWith("https://", true) || trimmedUrl.startsWith("rtsp://", true)) {
                "Stream URL must start with http://, https://, or rtsp://"
            }
            val cleanTitle = title.trim().ifBlank {
                trimmedUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Custom Stream" }
            }
            val lower = trimmedUrl.lowercase()
            val codecBadge = when {
                lower.contains(".m3u8") -> "HLS"
                lower.contains(".mpd") -> "DASH"
                lower.contains(".mp4") -> "MP4"
                lower.contains(".mkv") -> "MKV"
                lower.contains(".mp3") -> "MP3"
                lower.contains(".flac") -> "FLAC"
                else -> "STREAM"
            }
            val item = MediaItem(
                id = "stream_${UUID.randomUUID()}",
                title = cleanTitle,
                subtitle = subtitle.trim().ifBlank { "$codecBadge Network Stream" },
                overview = "Direct network stream: $trimmedUrl",
                mediaType = mediaType,
                sourceType = MediaSourceType.STREAM_URL,
                streamUrl = trimmedUrl,
                posterUrl = posterUrl.trim(),
                codecBadge = codecBadge,
                addedAt = System.currentTimeMillis()
            )
            itemDao.upsert(MediaItemEntity.fromDomain(item))
            item
        }
    }

    private suspend fun resolveActiveProfileForServer(preferredServerId: String?): HostProfile? {
        val all = hostProfileDao.getAllOnce().map { it.toDomain() }
        if (all.isEmpty()) return null
        val savedKey = preferences.activeHostProfileKey
        return all.firstOrNull { it.compositeKey == savedKey }
            ?: all.firstOrNull { preferredServerId != null && it.serverId == preferredServerId && it.isActiveOnHost }
            ?: all.firstOrNull { it.isActiveOnHost }
            ?: all.firstOrNull { preferredServerId != null && it.serverId == preferredServerId && it.isDefault }
            ?: all.firstOrNull { it.isDefault }
            ?: all.firstOrNull()
    }

    suspend fun updatePlaybackProgress(
        itemId: String,
        positionMs: Long,
        durationMs: Long,
        incrementPlayCount: Boolean = false,
        watchedDeltaMs: Long = 0L,
        sessionKey: String = ""
    ) = withContext(Dispatchers.IO) {
        val current = itemDao.getById(itemId)?.toDomain() ?: return@withContext
        val effectiveDuration = if (durationMs > 0L) durationMs else current.durationMs
        val progress = if (effectiveDuration > 0L) positionMs.toFloat() / effectiveDuration.toFloat() else 0f
        val newStatus = when {
            effectiveDuration > 0L && progress >= 0.90f -> WatchStatus.WATCHED
            positionMs > 5_000L -> WatchStatus.IN_PROGRESS
            else -> current.watchStatus
        }
        val finalPosition = if (newStatus == WatchStatus.WATCHED && effectiveDuration > 0L && progress >= 0.95f) 0L else positionMs
        val now = System.currentTimeMillis()

        itemDao.updatePlaybackProgress(
            id = itemId,
            positionMs = finalPosition,
            durationMs = effectiveDuration,
            watchStatus = newStatus.name,
            lastPlayedAt = now,
            playIncrement = if (incrementPlayCount) 1 else 0
        )

        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val hourOfDay = cal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
        val dayOfWeek = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)
        val activeProf = resolveActiveProfileForServer(current.serverId)
        val effectiveProfileId = activeProf?.id ?: "main"
        val effectiveProfileName = activeProf?.name ?: "Main"
        val effectiveProfileKey = activeProf?.compositeKey
            ?: current.serverId?.let { "${it}_main" }
            ?: "local_main"
        val cleanSession = sessionKey.ifBlank { itemId.take(12) }
        val clientEventId = "andevt_${cleanSession}_${effectiveProfileKey}_${dayOfWeek}_${hourOfDay}"

        if (watchedDeltaMs >= 500L) {
            val existingSession = watchSessionDao.getById(clientEventId)
            val resolvedGenres = if (current.genres.isNotEmpty()) {
                current.genres
            } else {
                listOf(
                    when (current.mediaType) {
                        MediaType.MOVIE -> "Movies"
                        MediaType.EPISODE, MediaType.SERIES -> "TV Shows"
                        MediaType.AUDIO -> "Music"
                        MediaType.GAME -> "Games"
                        else -> "Video"
                    }
                )
            }
            if (existingSession != null) {
                watchSessionDao.upsert(
                    existingSession.copy(
                        watchedMs = existingSession.watchedMs + watchedDeltaMs,
                        recordedAtMs = now,
                        genresCsv = resolvedGenres.joinToString(","),
                        mediaTitle = current.title
                    )
                )
            } else {
                watchSessionDao.upsert(
                    WatchSessionEntity(
                        id = clientEventId,
                        mediaId = current.id,
                        serverId = current.serverId,
                        profileKey = effectiveProfileKey,
                        profileId = effectiveProfileId,
                        profileName = effectiveProfileName,
                        mediaTitle = current.title,
                        mediaType = current.mediaType.name,
                        genresCsv = resolvedGenres.joinToString(","),
                        watchedMs = watchedDeltaMs,
                        startedAtMs = now,
                        recordedAtMs = now,
                        hourOfDay = hourOfDay,
                        dayOfWeek = dayOfWeek
                    )
                )
            }
        }

        if (current.sourceType == MediaSourceType.PC_HOST && !current.serverId.isNullOrBlank() && !current.remoteItemId.isNullOrBlank()) {
            val server = serverDao.getById(current.serverId)?.toDomain()
            if (server != null) {
                LootStreamHostClient.reportPlaybackProgress(
                    context = context,
                    server = server,
                    remoteItemId = current.remoteItemId,
                    positionMs = finalPosition,
                    durationMs = effectiveDuration,
                    watchStatus = newStatus,
                    profileId = effectiveProfileId,
                    profileName = effectiveProfileName,
                    watchedDeltaMs = watchedDeltaMs,
                    hourOfDay = hourOfDay,
                    dayOfWeek = dayOfWeek,
                    clientEventId = clientEventId,
                    genres = current.genres,
                    mediaTitle = current.title,
                    mediaType = current.mediaType.name,
                    originServerId = current.originServerId,
                    originItemId = current.originItemId,
                    isFederatedPeer = current.isFederatedPeer
                )
            }
        }
    }

    suspend fun toggleFavorite(item: MediaItem): MediaItem = withContext(Dispatchers.IO) {
        val next = !item.isFavorite
        itemDao.updateFavorite(item.id, next)
        if (item.sourceType == MediaSourceType.PC_HOST && !item.serverId.isNullOrBlank() && !item.remoteItemId.isNullOrBlank()) {
            val server = serverDao.getById(item.serverId)?.toDomain()
            if (server != null) {
                LootStreamHostClient.markFavorite(
                    context = context,
                    server = server,
                    remoteItemId = item.remoteItemId,
                    favorite = next,
                    originServerId = item.originServerId,
                    originItemId = item.originItemId,
                    isFederatedPeer = item.isFederatedPeer
                )
            }
        }
        item.copy(isFavorite = next)
    }

    suspend fun toggleWatchlist(item: MediaItem): MediaItem = withContext(Dispatchers.IO) {
        val next = !item.isWatchlist
        itemDao.updateWatchlist(item.id, next)
        item.copy(isWatchlist = next)
    }

    suspend fun updateWatchStatus(item: MediaItem, status: WatchStatus): MediaItem = withContext(Dispatchers.IO) {
        itemDao.updateWatchStatus(item.id, status.name)
        if (item.sourceType == MediaSourceType.PC_HOST && !item.serverId.isNullOrBlank() && !item.remoteItemId.isNullOrBlank()) {
            val server = serverDao.getById(item.serverId)?.toDomain()
            if (server != null && (status == WatchStatus.WATCHED || status == WatchStatus.UNWATCHED)) {
                LootStreamHostClient.markWatchStatus(
                    context = context,
                    server = server,
                    remoteItemId = item.remoteItemId,
                    watchStatus = status,
                    originServerId = item.originServerId,
                    originItemId = item.originItemId,
                    isFederatedPeer = item.isFederatedPeer
                )
            }
        }
        item.copy(watchStatus = status)
    }

    suspend fun deleteMediaItem(id: String) = withContext(Dispatchers.IO) {
        itemDao.getById(id)?.toDomain()?.let { item ->
            if (item.isDownloadedOffline) {
                offlineDownloadManager.removeDownloadedItem(item)
            } else {
                offlineDownloadManager.cancelDownload(id)
            }
        }
        itemDao.deleteById(id)
    }

    suspend fun clearLocalAndStreamMedia() = withContext(Dispatchers.IO) {
        val nonServer = itemDao.getAllOnce().map { it.toDomain() }.filter { it.sourceType != MediaSourceType.PC_HOST }
        for (item in nonServer) {
            if (item.isDownloadedOffline) {
                offlineDownloadManager.removeDownloadedItem(item)
            }
        }
        itemDao.deleteAllNonServerMedia()
    }

    fun enqueueDownload(item: MediaItem): Boolean = offlineDownloadManager.enqueueDownload(item)

    fun enqueueBatchDownload(items: List<MediaItem>): Int = offlineDownloadManager.enqueueBatch(items)

    fun cancelDownload(itemId: String) = offlineDownloadManager.cancelDownload(itemId)

    suspend fun removeDownloadedMedia(item: MediaItem) = offlineDownloadManager.removeDownloadedItem(item)

    suspend fun removeAllDownloadedMedia(): Long = offlineDownloadManager.removeAllDownloadedItems()

    suspend fun enrichLibraryMetadata(
        dataSaverMode: Boolean = false,
        forceAll: Boolean = false
    ): MetadataEnrichmentResult = withContext(Dispatchers.IO) {
        val activeHosts = serverDao.getAllOnce().map { it.toDomain() }.filter { it.isActive }
        val candidates = itemDao.getAllOnce()
            .map { it.toDomain() }
            .filter { metadataEnricher.needsEnrichment(it, forceRefresh = forceAll) }

        if (candidates.isEmpty()) {
            return@withContext MetadataEnrichmentResult(
                updatedCount = 0,
                hostConnected = true,
                providerConfigured = true,
                attemptedCount = 0
            )
        }

        val semaphore = Semaphore(8)
        val updates = coroutineScope {
            candidates.map { item ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val outcome = metadataEnricher.fetchMetadataForItem(
                            item = item,
                            hosts = activeHosts,
                            dataSaverMode = dataSaverMode,
                            bypassCache = forceAll
                        )
                        val fetched = outcome.metadata ?: return@withPermit false
                        val enriched = MediaMetadataEnricher.applyToItem(
                            item = item,
                            fetched = fetched,
                            overwriteExisting = forceAll
                        )
                        itemDao.updateEnrichedMetadata(
                            id = enriched.id,
                            title = enriched.title,
                            mediaType = if (enriched.mediaType != item.mediaType) enriched.mediaType.name else "",
                            posterUrl = enriched.posterUrl,
                            backdropUrl = enriched.backdropUrl,
                            overview = enriched.overview,
                            releaseYear = enriched.releaseYear,
                            communityRating = enriched.communityRating,
                            genresCsv = enriched.genres.joinToString(","),
                            castCsv = enriched.cast.joinToString("|"),
                            director = enriched.director,
                            imdbId = enriched.imdbId,
                            contentRating = enriched.contentRating,
                            metadataFetchedAt = enriched.metadataFetchedAt
                        )
                        true
                    }
                }
            }.awaitAll()
        }

        MetadataEnrichmentResult(
            updatedCount = updates.count { it },
            hostConnected = true,
            providerConfigured = true,
            attemptedCount = candidates.size
        )
    }

    suspend fun enrichSingleMediaItem(
        itemId: String,
        dataSaverMode: Boolean = false,
        forceRefresh: Boolean = true
    ): Result<MediaItem> = withContext(Dispatchers.IO) {
        runCatching {
            val activeHosts = serverDao.getAllOnce().map { it.toDomain() }.filter { it.isActive }
            val current = itemDao.getById(itemId)?.toDomain() ?: error("Media item not found")
            val outcome = metadataEnricher.fetchMetadataForItem(
                item = current,
                hosts = activeHosts,
                dataSaverMode = dataSaverMode,
                bypassCache = forceRefresh
            )
            val fetched = outcome.metadata ?: error(
                "No IMDb, TMDb, or OMDb match found for \"${MediaTitleParser.parse(current).cleanTitle}\""
            )

            val enriched = MediaMetadataEnricher.applyToItem(
                item = current,
                fetched = fetched,
                overwriteExisting = forceRefresh
            )
            itemDao.updateEnrichedMetadata(
                id = enriched.id,
                title = enriched.title,
                mediaType = if (enriched.mediaType != current.mediaType) enriched.mediaType.name else "",
                posterUrl = enriched.posterUrl,
                backdropUrl = enriched.backdropUrl,
                overview = enriched.overview,
                releaseYear = enriched.releaseYear,
                communityRating = enriched.communityRating,
                genresCsv = enriched.genres.joinToString(","),
                castCsv = enriched.cast.joinToString("|"),
                director = enriched.director,
                imdbId = enriched.imdbId,
                contentRating = enriched.contentRating,
                metadataFetchedAt = enriched.metadataFetchedAt
            )
            enriched
        }
    }

    private fun subtitleDir(): File = File(context.filesDir, "subtitles").apply { mkdirs() }

    private fun localSubtitleFileFor(itemId: String): File {
        val safeName = itemId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(subtitleDir(), "$safeName.vtt")
    }

    fun normalizeSubtitleToVtt(rawText: String): String {
        val normalizedNewlines = rawText.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalizedNewlines.isBlank()) return "WEBVTT\n\n"
        val tsRegex = Regex("""(\d{1,2}:)?\d{1,2}:\d{2}[.,]\d{1,3}""")
        val lines = normalizedNewlines.lines()
        val out = StringBuilder()
        var i = 0
        if (lines.firstOrNull()?.trim()?.startsWith("WEBVTT", ignoreCase = true) == true) {
            out.append("WEBVTT\n\n")
            i = 1
        } else {
            out.append("WEBVTT\n\n")
        }
        while (i < lines.size) {
            val line = lines[i].trimEnd()
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                out.append('\n')
                i++
                continue
            }
            if (trimmed.all { it.isDigit() } && i + 1 < lines.size && lines[i + 1].contains("-->")) {
                i++
                continue
            }
            if (line.contains("-->")) {
                val fixed = tsRegex.replace(line) { m ->
                    val raw = m.value.replace(',', '.')
                    val dotParts = raw.split('.')
                    val hms = dotParts[0].split(':')
                    val ms = (dotParts.getOrNull(1) ?: "0").padEnd(3, '0').take(3)
                    when (hms.size) {
                        3 -> "${hms[0].padStart(2, '0')}:${hms[1].padStart(2, '0')}:${hms[2].padStart(2, '0')}.$ms"
                        2 -> "00:${hms[0].padStart(2, '0')}:${hms[1].padStart(2, '0')}.$ms"
                        else -> raw
                    }
                }
                out.append(fixed).append('\n')
            } else {
                out.append(line).append('\n')
            }
            i++
        }
        return out.toString().trimEnd() + "\n"
    }

    suspend fun readSubtitlesForItem(item: MediaItem): String? = withContext(Dispatchers.IO) {
        if (item.sourceType == MediaSourceType.PC_HOST &&
            !item.serverId.isNullOrBlank() &&
            !item.remoteItemId.isNullOrBlank() &&
            !item.subtitleUrl.startsWith("file://", ignoreCase = true)
        ) {
            val server = serverDao.getById(item.serverId)?.toDomain()
            if (server != null) {
                val remoteText = LootStreamHostClient.fetchHostSubtitleText(context, server, item.remoteItemId)
                if (!remoteText.isNullOrBlank()) return@withContext remoteText
            }
        }
        val localFile = localSubtitleFileFor(item.id)
        if (localFile.exists() && localFile.length() > 0L) {
            return@withContext runCatching { localFile.readText(Charsets.UTF_8) }.getOrNull()
        }
        null
    }

    suspend fun generateSubtitlesForItem(item: MediaItem): Result<SubtitleOperationOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            require(item.supportsSubtitles) { "Subtitles are supported for movies, episodes, and videos" }
            if (item.sourceType == MediaSourceType.PC_HOST && !item.serverId.isNullOrBlank() && !item.remoteItemId.isNullOrBlank()) {
                val server = serverDao.getById(item.serverId)?.toDomain() ?: error("Host server configuration not found")
                val res = LootStreamHostClient.generateHostSubtitles(context, server, item.remoteItemId).getOrThrow()
                itemDao.updateSubtitleUrl(item.id, res.subtitleUrl)
                val updated = item.copy(subtitleUrl = res.subtitleUrl)
                val content = res.content.ifBlank {
                    LootStreamHostClient.fetchHostSubtitleText(context, server, item.remoteItemId).orEmpty()
                }
                return@runCatching SubtitleOperationOutcome(
                    updatedItem = updated,
                    content = content,
                    message = res.message.ifBlank { "Subtitles generated on host" }
                )
            }
            error("Auto-extraction requires a PC Host video. For device files or stream URLs, use Voice Dictate, Cue Builder, or Import .SRT/.VTT below.")
        }
    }

    suspend fun saveSubtitlesForItem(
        item: MediaItem,
        rawContent: String,
        format: String = "vtt"
    ): Result<SubtitleOperationOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            require(item.supportsSubtitles) { "Subtitles are supported for movies, episodes, and videos" }
            val normalizedVtt = normalizeSubtitleToVtt(rawContent)
            require(normalizedVtt.contains("-->")) { "Add at least one subtitle cue with timestamps (-->) before saving" }

            if (item.sourceType == MediaSourceType.PC_HOST && !item.serverId.isNullOrBlank() && !item.remoteItemId.isNullOrBlank()) {
                val server = serverDao.getById(item.serverId)?.toDomain()
                if (server != null) {
                    val res = LootStreamHostClient.saveHostSubtitles(
                        context = context,
                        server = server,
                        remoteItemId = item.remoteItemId,
                        content = normalizedVtt,
                        format = format
                    ).getOrThrow()
                    itemDao.updateSubtitleUrl(item.id, res.subtitleUrl)
                    val updated = item.copy(subtitleUrl = res.subtitleUrl)
                    return@runCatching SubtitleOperationOutcome(
                        updatedItem = updated,
                        content = res.content.ifBlank { normalizedVtt },
                        message = res.message.ifBlank { "Subtitles saved on PC Host" }
                    )
                }
            }

            val file = localSubtitleFileFor(item.id)
            file.writeText(normalizedVtt, Charsets.UTF_8)
            val localUri = Uri.fromFile(file).toString()
            itemDao.updateSubtitleUrl(item.id, localUri)
            val updated = item.copy(subtitleUrl = localUri)
            SubtitleOperationOutcome(
                updatedItem = updated,
                content = normalizedVtt,
                message = "Subtitles saved & attached to \"${item.title}\""
            )
        }
    }

    suspend fun deleteSubtitlesForItem(item: MediaItem): Result<MediaItem> = withContext(Dispatchers.IO) {
        runCatching {
            if (item.sourceType == MediaSourceType.PC_HOST && !item.serverId.isNullOrBlank() && !item.remoteItemId.isNullOrBlank()) {
                val server = serverDao.getById(item.serverId)?.toDomain()
                if (server != null) {
                    LootStreamHostClient.deleteHostSubtitles(context, server, item.remoteItemId)
                }
            }
            val file = localSubtitleFileFor(item.id)
            if (file.exists()) {
                runCatching { file.delete() }
            }
            itemDao.updateSubtitleUrl(item.id, "")
            item.copy(subtitleUrl = "")
        }
    }

    suspend fun getVirtualChannelsOnce(): List<VirtualChannel> = withContext(Dispatchers.IO) {
        virtualChannelDao.getAllOnce().map { it.toDomain() }
    }

    suspend fun upsertVirtualChannel(channel: VirtualChannel) = withContext(Dispatchers.IO) {
        virtualChannelDao.upsert(VirtualChannelEntity.fromDomain(channel))
    }

    suspend fun deleteVirtualChannel(channelId: String) = withContext(Dispatchers.IO) {
        virtualChannelDao.deleteById(channelId)
        if (channelId.startsWith("auto_")) {
            preferences.suppressedAutoChannelIds = preferences.suppressedAutoChannelIds + channelId
        }
    }

    suspend fun regenerateAutoChannels(
        libraryItems: List<MediaItem>,
        forceRebuildAuto: Boolean = false
    ): List<VirtualChannel> = withContext(Dispatchers.IO) {
        if (forceRebuildAuto) {
            preferences.suppressedAutoChannelIds = emptySet()
        }
        val suppressed = if (forceRebuildAuto) emptySet() else preferences.suppressedAutoChannelIds
        val existing = virtualChannelDao.getAllOnce().map { it.toDomain() }
        val generated = AutoChannelEngine.generateAutomaticChannels(
            items = libraryItems,
            existingChannels = existing,
            nowMs = System.currentTimeMillis(),
            forceRebuildAuto = forceRebuildAuto,
            suppressedAutoIds = suppressed
        )
        val generatedIds = generated.map { it.id }.toSet()
        if (forceRebuildAuto) {
            virtualChannelDao.deleteAutoGenerated()
        } else {
            existing
                .filter { it.isAutoGenerated && !generatedIds.contains(it.id) }
                .forEach { virtualChannelDao.deleteById(it.id) }
        }
        val existingById = existing.associateBy { it.id }
        val changedOrNew = generated.filter { ch ->
            val prev = existingById[ch.id]
            prev == null || prev.copy(updatedAtMs = 0L) != ch.copy(updatedAtMs = 0L)
        }
        if (changedOrNew.isNotEmpty()) {
            virtualChannelDao.upsertAll(changedOrNew.map { VirtualChannelEntity.fromDomain(it) })
        }
        preferences.hasInitializedAutoChannels = true
        generated
    }
}
