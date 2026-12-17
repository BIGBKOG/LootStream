package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionOff
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.components.enqueueArtworkPrefetch
import com.example.ui.components.rememberOptimizedImageRequest
import com.example.data.model.MediaItem
import com.example.data.model.MediaSortOption
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.WatchStatus
import com.example.data.model.formatByteSize
import com.example.data.remote.DownloadStateStatus
import com.example.data.remote.DownloadTaskProgress
import com.example.emulator.EmulationEngineMode
import com.example.emulator.GamesRetroArchLoaderBanner
import com.example.emulator.RetroArchConfig
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.i18n.localizedLabel
import com.example.preferences.CardDensity
import com.example.ui.components.CompactMediaCard
import com.example.ui.components.MinimalMediaCard
import com.example.ui.components.RichMediaCard
import com.example.ui.components.desktopPointerHand
import com.example.ui.density.ScreenDensityInfo
import com.example.ui.theme.NeonGold
import com.example.ui.theme.NeonGreen
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaLibraryTabContent(
    items: List<MediaItem>,
    sourceFilter: MediaSourceType,
    mediaTypeFilter: MediaType,
    selectedShowKey: String? = null,
    watchStatusFilter: WatchStatus?,
    sortOption: MediaSortOption,
    cardDensity: CardDensity,
    showDurationBadge: Boolean,
    showResumeBar: Boolean,
    isSyncing: Boolean,
    isAnimationsEnabled: Boolean,
    isLowEndOptimization: Boolean,
    beamAngle: Float,
    screenDensityInfo: ScreenDensityInfo,
    listState: LazyListState,
    gridState: LazyGridState,
    onRefresh: () -> Unit,
    onSelectSource: (MediaSourceType) -> Unit,
    onSelectMediaType: (MediaType) -> Unit,
    onSelectShowKey: (String?) -> Unit = {},
    onOpenFilterSheet: () -> Unit,
    onResetFilters: () -> Unit,
    onOpenAddMedia: () -> Unit,
    onOpenHostDialog: () -> Unit,
    onImportLocalMedia: () -> Unit,
    onItemClick: (MediaItem) -> Unit,
    onPlayClick: (MediaItem) -> Unit,
    onPlayQueue: (MediaItem, List<MediaItem>) -> Unit = { item, _ -> onPlayClick(item) },
    onToggleFavorite: (MediaItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    retroArchConfig: RetroArchConfig = RetroArchConfig(),
    onSelectEngineMode: (EmulationEngineMode) -> Unit = {},
    onOpenRetroArchLoader: (MediaItem?) -> Unit = {},
    onJoinMultiplayerRoom: () -> Unit = {},
    onCreateSubtitles: (MediaItem) -> Unit = {},
    activeDownloads: Map<String, DownloadTaskProgress> = emptyMap(),
    isOfflineModeEnabled: Boolean = false,
    onToggleOfflineMode: () -> Unit = {},
    onDownloadItem: (MediaItem) -> Unit = {},
    onDownloadSeason: (List<MediaItem>) -> Unit = {},
    onCancelDownload: (MediaItem) -> Unit = {},
    onRemoveDownload: (MediaItem) -> Unit = {},
    unifiedSourcesByItemId: Map<String, List<UnifiedMediaSource>> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val language = LocalAppLanguage.current
    val pullRefreshState = rememberPullToRefreshState()
    val hasActiveExtraFilters = sourceFilter != MediaSourceType.ALL ||
        mediaTypeFilter != MediaType.ALL ||
        watchStatusFilter != null ||
        sortOption != MediaSortOption.RECENTLY_PLAYED

    val showGroups = remember(items, mediaTypeFilter) {
        if (mediaTypeFilter == MediaType.SERIES) ShowGroupingEngine.groupTvShows(items) else emptyList()
    }
    val activeShow = remember(showGroups, selectedShowKey) {
        selectedShowKey?.let { key -> showGroups.firstOrNull { it.key == key } }
    }
    val context = LocalContext.current
    LaunchedEffect(showGroups, activeShow) {
        if (activeShow == null && showGroups.isNotEmpty()) {
            enqueueArtworkPrefetch(
                context = context,
                urls = showGroups.map { it.posterUrl },
                widthPx = 420,
                heightPx = 580,
                limit = 20
            )
        }
    }

    val bottomPadding = if (screenDensityInfo.isDesktopMode) 110.dp else 140.dp

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = screenDensityInfo.maxContentWidth)
        ) {
            // Source Filter Chips + Add button
            LazyRow(
                contentPadding = PaddingValues(horizontal = screenDensityInfo.adaptiveHorizontalPadding, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(MediaSourceType.entries, key = { it.name }) { src ->
                    val selected = sourceFilter == src
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSource(src) },
                        label = {
                            Text(
                                text = src.localizedLabel(language),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .desktopPointerHand()
                            .testTag("source_chip_${src.name.lowercase()}")
                    )
                }
                item(key = "add_media_chip") {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .height(34.dp)
                            .desktopPointerHand()
                            .clickable(onClick = onOpenAddMedia)
                            .testTag("library_add_media_chip")
                    ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = s.actionAddMedia,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
            item(key = "offline_mode_chip") {
                FilterChip(
                    selected = isOfflineModeEnabled,
                    onClick = onToggleOfflineMode,
                    leadingIcon = {
                        Icon(
                            imageVector = if (isOfflineModeEnabled) Icons.Default.CloudOff else Icons.Default.DownloadDone,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (isOfflineModeEnabled) s.offlineModeActiveBadge else s.offlineModeTitle,
                            fontWeight = if (isOfflineModeEnabled) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NeonGreen.copy(alpha = 0.2f),
                        selectedLabelColor = NeonGreen,
                        selectedLeadingIconColor = NeonGreen
                    ),
                    modifier = Modifier.testTag("library_offline_mode_chip")
                )
            }
        }

        // Media Type Chips (includes Games)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val typeChoices = listOf(
                MediaType.ALL,
                MediaType.MOVIE,
                MediaType.SERIES,
                MediaType.GAME,
                MediaType.VIDEO,
                MediaType.AUDIO,
                MediaType.LIVE_STREAM
            )
            items(typeChoices, key = { it.name }) { type ->
                val selected = mediaTypeFilter == type
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .desktopPointerHand()
                        .clickable { onSelectMediaType(type) }
                        .testTag("type_chip_${type.name.lowercase()}")
                ) {
                    Text(
                        text = type.localizedLabel(language),
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (hasActiveExtraFilters) {
            ActiveMediaFiltersSummaryPill(
                sourceFilter = sourceFilter,
                mediaTypeFilter = mediaTypeFilter,
                watchStatusFilter = watchStatusFilter,
                sortOption = sortOption,
                onOpenFilterSheet = onOpenFilterSheet,
                onResetFilters = onResetFilters
            )
        }

        if (mediaTypeFilter == MediaType.GAME) {
            GamesRetroArchLoaderBanner(
                config = retroArchConfig,
                onSelectEngine = onSelectEngineMode,
                onOpenCoreLoader = { onOpenRetroArchLoader(null) },
                onJoinMultiplayerRoom = onJoinMultiplayerRoom
            )
        }

        if (activeDownloads.isNotEmpty()) {
            val primaryTask = activeDownloads.values.firstOrNull { it.status == DownloadStateStatus.DOWNLOADING }
                ?: activeDownloads.values.first()
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = NeonGreen.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("library_download_queue_banner")
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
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
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                tint = NeonGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${primaryTask.title} (${primaryTask.percent}%)" +
                                    if (activeDownloads.size > 1) " +${activeDownloads.size - 1}" else "",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (primaryTask.bytesDownloaded > 0L) {
                            Text(
                                text = formatByteSize(primaryTask.bytesDownloaded),
                                fontSize = 11.sp,
                                color = NeonGreen,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { primaryTask.fraction.coerceAtLeast(0.05f) },
                        color = NeonGreen,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = isSyncing,
            onRefresh = onRefresh,
            state = pullRefreshState,
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) {
            if (items.isEmpty()) {
                val bob = rememberEmptyBob(enabled = isAnimationsEnabled && !isLowEndOptimization)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .graphicsLayer { translationY = bob }
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.VideoLibrary,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (isOfflineModeEnabled) s.offlineModeTitle else s.libraryEmptyTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isOfflineModeEnabled) s.offlineModeDesc else s.libraryEmptySubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (isOfflineModeEnabled) {
                                Button(
                                    onClick = onToggleOfflineMode,
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("library_exit_offline_btn")
                                ) {
                                    Icon(Icons.Default.CloudOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(s.offlineModeActiveBadge, fontWeight = FontWeight.Bold, color = Color(0xFF052E16))
                                }
                            } else {
                                Button(
                                    onClick = onOpenHostDialog,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(s.actionConnectServer, fontWeight = FontWeight.Bold)
                                }
                            }
                            OutlinedButton(
                                onClick = onImportLocalMedia,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(s.btnImportLocal, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            } else if (mediaTypeFilter == MediaType.SERIES && activeShow != null) {
                BackHandler { onSelectShowKey(null) }
                ShowSeasonsDetailBrowser(
                    show = activeShow,
                    language = language,
                    showDurationBadge = showDurationBadge,
                    showResumeBar = showResumeBar,
                    activeDownloads = activeDownloads,
                    onBackToShows = { onSelectShowKey(null) },
                    onEpisodeClick = onItemClick,
                    onPlayEpisode = { ep, seasonQueue -> onPlayQueue(ep, seasonQueue) },
                    onCreateSubtitles = onCreateSubtitles,
                    onDownloadSeason = onDownloadSeason,
                    onDownloadEpisode = onDownloadItem,
                    onCancelDownload = onCancelDownload,
                    onRemoveDownload = onRemoveDownload
                )
            } else if (mediaTypeFilter == MediaType.SERIES && showGroups.isNotEmpty()) {
                val posterColumns = maxOf(2, screenDensityInfo.gridColumns)
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(posterColumns),
                    contentPadding = PaddingValues(
                        start = screenDensityInfo.adaptiveHorizontalPadding,
                        end = screenDensityInfo.adaptiveHorizontalPadding,
                        top = 8.dp,
                        bottom = bottomPadding
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("library_shows_poster_grid")
                ) {
                    items(showGroups, key = { it.key }) { show ->
                        ShowPosterIconCard(
                            show = show,
                            language = language,
                            onClick = { onSelectShowKey(show.key) }
                        )
                    }
                }
            } else if (screenDensityInfo.gridColumns > 1 && cardDensity == CardDensity.RICH_CARDS) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(screenDensityInfo.gridColumns),
                    contentPadding = PaddingValues(
                        start = screenDensityInfo.adaptiveHorizontalPadding,
                        end = screenDensityInfo.adaptiveHorizontalPadding,
                        top = 8.dp,
                        bottom = bottomPadding
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize().testTag("library_media_grid")
                ) {
                    items(items, key = { it.id }) { item ->
                        RichMediaCard(
                            item = item,
                            showDurationBadge = showDurationBadge,
                            showResumeBar = showResumeBar,
                            isAnimationsEnabled = isAnimationsEnabled,
                            isLowEndOptimization = isLowEndOptimization,
                            beamAngle = beamAngle,
                            onCardClick = onItemClick,
                            onPlayClick = onPlayClick,
                            onToggleFavorite = onToggleFavorite,
                            onToggleWatchlist = onToggleWatchlist,
                            onOpenRetroArch = if (item.isEmulatedGame) onOpenRetroArchLoader else null,
                            downloadProgress = activeDownloads[item.id],
                            onDownloadClick = { target ->
                                if (target.isDownloadedOffline) onRemoveDownload(target) else onDownloadItem(target)
                            },
                            onCancelDownload = onCancelDownload,
                            unifiedSourceCount = unifiedSourcesByItemId[item.id]?.size ?: 1
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = screenDensityInfo.adaptiveHorizontalPadding,
                        end = screenDensityInfo.adaptiveHorizontalPadding,
                        top = 8.dp,
                        bottom = bottomPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (cardDensity == CardDensity.MINIMAL_LIST) 8.dp else 14.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (screenDensityInfo.isDesktopMode) Modifier.widthIn(max = 960.dp) else Modifier)
                        .testTag("library_media_list")
                ) {
                    items(items, key = { it.id }) { item ->
                        when (cardDensity) {
                            CardDensity.RICH_CARDS -> RichMediaCard(
                                item = item,
                                showDurationBadge = showDurationBadge,
                                showResumeBar = showResumeBar,
                                isAnimationsEnabled = isAnimationsEnabled,
                                isLowEndOptimization = isLowEndOptimization,
                                beamAngle = beamAngle,
                                onCardClick = onItemClick,
                                onPlayClick = onPlayClick,
                                onToggleFavorite = onToggleFavorite,
                                onToggleWatchlist = onToggleWatchlist,
                                onOpenRetroArch = if (item.isEmulatedGame) onOpenRetroArchLoader else null,
                                downloadProgress = activeDownloads[item.id],
                                onDownloadClick = { target ->
                                    if (target.isDownloadedOffline) onRemoveDownload(target) else onDownloadItem(target)
                                },
                                onCancelDownload = onCancelDownload,
                                unifiedSourceCount = unifiedSourcesByItemId[item.id]?.size ?: 1
                            )
                            CardDensity.COMPACT_CARDS -> CompactMediaCard(
                                item = item,
                                showDurationBadge = showDurationBadge,
                                showResumeBar = showResumeBar,
                                onCardClick = onItemClick,
                                onPlayClick = onPlayClick,
                                onToggleFavorite = onToggleFavorite,
                                downloadProgress = activeDownloads[item.id],
                                onDownloadClick = { target ->
                                    if (target.isDownloadedOffline) onRemoveDownload(target) else onDownloadItem(target)
                                },
                                onCancelDownload = onCancelDownload
                            )
                            CardDensity.MINIMAL_LIST -> MinimalMediaCard(
                                item = item,
                                showDurationBadge = showDurationBadge,
                                onCardClick = onItemClick,
                                onPlayClick = onPlayClick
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
private fun ShowPosterIconCard(
    show: ShowGroup,
    language: AppLanguage,
    onClick: () -> Unit
) {
    val seasonsWord = when (language) {
        AppLanguage.SPANISH -> if (show.seasons.size == 1) "Temp." else "Temps."
        AppLanguage.FRENCH -> if (show.seasons.size == 1) "Saison" else "Saisons"
        AppLanguage.ENGLISH -> if (show.seasons.size == 1) "Season" else "Seasons"
    }
    val epsWord = when (language) {
        AppLanguage.SPANISH -> "Ep."
        AppLanguage.FRENCH -> "Ép."
        AppLanguage.ENGLISH -> "Ep."
    }

    val showInteraction = remember { MutableInteractionSource() }
    val isHovered by showInteraction.collectIsHoveredAsState()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .desktopPointerHand()
            .hoverable(interactionSource = showInteraction)
            .clickable(interactionSource = showInteraction, indication = null, onClick = onClick)
            .testTag("show_poster_card_${show.key}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isHovered) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isHovered) 1.5.dp else 1.dp,
            color = if (isHovered) MaterialTheme.colorScheme.primary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
        )
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                val posterModel = rememberOptimizedImageRequest(show.posterUrl, widthPx = 420, heightPx = 580)
                if (posterModel != null) {
                    AsyncImage(
                        model = posterModel,
                        contentDescription = show.showName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                        MaterialTheme.colorScheme.surfaceVariant
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tv,
                            contentDescription = show.showName,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x22000000), Color.Transparent, Color(0xCC060912))
                            )
                        )
                )

                if (show.rating != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xCC0B0F19),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Star, contentDescription = null, tint = NeonGold, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = String.format(Locale.US, "%.1f", show.rating),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = NeonGold
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xCC0B0F19),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${show.seasons.size} $seasonsWord • ${show.totalEpisodes} $epsWord",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = show.showName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (show.watchedEpisodes > 0) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${show.watchedEpisodes}/${show.totalEpisodes} watched",
                        fontSize = 11.sp,
                        color = NeonGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowSeasonsDetailBrowser(
    show: ShowGroup,
    language: AppLanguage,
    showDurationBadge: Boolean,
    showResumeBar: Boolean,
    activeDownloads: Map<String, DownloadTaskProgress> = emptyMap(),
    onBackToShows: () -> Unit,
    onEpisodeClick: (MediaItem) -> Unit,
    onPlayEpisode: (MediaItem, List<MediaItem>) -> Unit,
    onCreateSubtitles: (MediaItem) -> Unit,
    onDownloadSeason: (List<MediaItem>) -> Unit = {},
    onDownloadEpisode: (MediaItem) -> Unit = {},
    onCancelDownload: (MediaItem) -> Unit = {},
    onRemoveDownload: (MediaItem) -> Unit = {}
) {
    val s = LocalAppStrings.current
    var selectedSeasonNumber by remember(show.key) {
        mutableIntStateOf(show.seasons.firstOrNull()?.seasonNumber ?: 1)
    }
    val context = LocalContext.current
    val activeSeason = show.seasons.firstOrNull { it.seasonNumber == selectedSeasonNumber }
        ?: show.seasons.firstOrNull()
    LaunchedEffect(show.key, activeSeason?.seasonNumber) {
        val eps = activeSeason?.episodes.orEmpty()
        if (eps.isNotEmpty()) {
            val urls = eps.mapNotNull { ep ->
                ep.backdropUrl.takeIf { it.isNotBlank() && it != show.posterUrl && it != ep.posterUrl }
                    ?: ep.posterUrl.takeIf { it.isNotBlank() && it != show.posterUrl && it.contains("local_thumbs") }
            }
            enqueueArtworkPrefetch(
                context = context,
                urls = urls,
                widthPx = 480,
                heightPx = 320,
                limit = 32
            )
        }
    }

    val backLabel = when (language) {
        AppLanguage.SPANISH -> "Todas las Series"
        AppLanguage.FRENCH -> "Toutes les Séries"
        AppLanguage.ENGLISH -> "All TV Shows"
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("show_seasons_browser")
    ) {
        item(key = "show_back_row") {
            OutlinedButton(
                onClick = onBackToShows,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("show_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backLabel, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(backLabel, fontWeight = FontWeight.Bold)
            }
        }

        item(key = "show_hero_header") {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .width(90.dp)
                            .height(132.dp)
                    ) {
                        val heroPosterModel = rememberOptimizedImageRequest(show.posterUrl, widthPx = 300, heightPx = 420)
                        if (heroPosterModel != null) {
                            AsyncImage(
                                model = heroPosterModel,
                                contentDescription = show.showName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Default.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = show.showName,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "${show.seasons.size} Seasons • ${show.totalEpisodes} Episodes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            if (show.rating != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = NeonGold, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(
                                        text = String.format(Locale.US, "%.1f", show.rating),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NeonGold
                                    )
                                }
                            }
                        }
                        if (show.overview.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = show.overview,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val seasonEps = activeSeason?.episodes.orEmpty()
                        if (seasonEps.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onPlayEpisode(seasonEps.first(), seasonEps) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("play_season_button")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("${s.actionPlay} ${activeSeason?.label.orEmpty()}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                val downloadableEps = seasonEps.filter { it.supportsDownload }
                                if (downloadableEps.isNotEmpty()) {
                                    val offlineCount = downloadableEps.count { it.isDownloadedOffline }
                                    val allOffline = offlineCount == downloadableEps.size
                                    val seasonDownloading = downloadableEps.any { activeDownloads.containsKey(it.id) }
                                    OutlinedButton(
                                        onClick = { onDownloadSeason(downloadableEps) },
                                        enabled = !allOffline && !seasonDownloading,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (allOffline) NeonGreen.copy(alpha = 0.6f)
                                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("download_season_button")
                                    ) {
                                        Icon(
                                            imageVector = if (allOffline) Icons.Default.DownloadDone else Icons.Default.Download,
                                            contentDescription = null,
                                            tint = if (allOffline) NeonGreen else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = when {
                                                allOffline -> "${s.badgeDownloaded} ($offlineCount/${downloadableEps.size})"
                                                seasonDownloading -> s.actionDownloading
                                                else -> "${s.actionDownloadSeason} (${downloadableEps.size - offlineCount})"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = if (allOffline) NeonGreen else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "season_selector_tabs") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(show.seasons, key = { it.seasonNumber }) { season ->
                    val selected = season.seasonNumber == activeSeason?.seasonNumber
                    val localizedSeasonLabel = when (language) {
                        AppLanguage.SPANISH -> if (season.seasonNumber == 0) "Especiales" else "Temporada ${season.seasonNumber}"
                        AppLanguage.FRENCH -> if (season.seasonNumber == 0) "Spéciaux" else "Saison ${season.seasonNumber}"
                        AppLanguage.ENGLISH -> season.label
                    }
                    Surface(
                        onClick = { selectedSeasonNumber = season.seasonNumber },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("season_chip_${season.seasonNumber}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            Text(
                                text = "$localizedSeasonLabel (${season.episodes.size})",
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        val seasonEpisodes = activeSeason?.episodes.orEmpty()
        items(seasonEpisodes, key = { it.id }) { ep ->
            SeasonEpisodeCard(
                episode = ep,
                showPosterUrl = show.posterUrl,
                showDurationBadge = showDurationBadge,
                showResumeBar = showResumeBar,
                downloadProgress = activeDownloads[ep.id],
                onClick = { onEpisodeClick(ep) },
                onPlay = { onPlayEpisode(ep, seasonEpisodes) },
                onCreateSubtitles = { onCreateSubtitles(ep) },
                onDownload = { onDownloadEpisode(ep) },
                onCancelDownload = { onCancelDownload(ep) },
                onRemoveDownload = { onRemoveDownload(ep) }
            )
        }
    }
}

@Composable
private fun SeasonEpisodeCard(
    episode: MediaItem,
    showPosterUrl: String,
    showDurationBadge: Boolean,
    showResumeBar: Boolean,
    downloadProgress: DownloadTaskProgress? = null,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onCreateSubtitles: () -> Unit,
    onDownload: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onRemoveDownload: () -> Unit = {}
) {
    val s = LocalAppStrings.current
    val epCode = if (episode.seasonNumber != null && episode.episodeNumber != null) {
        String.format(Locale.US, "S%02dE%02d", episode.seasonNumber, episode.episodeNumber)
    } else if (episode.episodeNumber != null) {
        "E${episode.episodeNumber}"
    } else {
        "EP"
    }

    val epInteraction = remember { MutableInteractionSource() }
    val isEpHovered by epInteraction.collectIsHoveredAsState()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .desktopPointerHand()
            .hoverable(interactionSource = epInteraction)
            .clickable(interactionSource = epInteraction, indication = null, onClick = onClick)
            .testTag("season_episode_card_${episode.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isEpHovered) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isEpHovered) 1.5.dp else 1.dp,
            color = when {
                isEpHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                episode.watchStatus == WatchStatus.WATCHED -> NeonGreen.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
            }
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 112.dp, height = 74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                val thumb = episode.backdropUrl
                    .takeIf { it.isNotBlank() && it != showPosterUrl && it != episode.posterUrl }
                    ?: episode.posterUrl.takeIf {
                        it.isNotBlank() && it != showPosterUrl && it.contains("local_thumbs")
                    }.orEmpty()
                val thumbModel = rememberOptimizedImageRequest(thumb, widthPx = 480, heightPx = 320)
                if (thumbModel != null) {
                    AsyncImage(
                        model = thumbModel,
                        contentDescription = episode.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xCC0B0F19),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                ) {
                    Text(
                        text = epCode,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (episode.isDownloadedOffline) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xDD064E3B),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(5.dp)
                    ) {
                        Text(
                            text = s.badgeDownloaded,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NeonGreen,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
                if (showResumeBar && episode.progressFraction > 0.01f) {
                    LinearProgressIndicator(
                        progress = { episode.progressFraction },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (episode.watchStatus == WatchStatus.WATCHED) {
                        Icon(Icons.Default.CheckCircle, contentDescription = s.statWatched, tint = NeonGreen, modifier = Modifier.size(16.dp))
                    }
                }
                val metaParts = listOfNotNull(
                    epCode,
                    episode.formattedDuration.takeIf { showDurationBadge && it.isNotBlank() },
                    episode.communityRating?.let { String.format(Locale.US, "★ %.1f", it) },
                    episode.formattedDownloadedSize.takeIf { episode.isDownloadedOffline && it.isNotBlank() }
                ).joinToString(" • ")
                Text(
                    text = metaParts,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (downloadProgress != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { downloadProgress.fraction.coerceAtLeast(0.06f) },
                        color = NeonGreen,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else if (episode.overview.isNotBlank() &&
                    !episode.overview.startsWith("Hosted from", ignoreCase = true) &&
                    !episode.overview.startsWith("Imported from", ignoreCase = true)
                ) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = episode.overview,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            if (episode.supportsDownload) {
                IconButton(
                    onClick = {
                        when {
                            downloadProgress != null -> onCancelDownload()
                            episode.isDownloadedOffline -> onRemoveDownload()
                            else -> onDownload()
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (episode.isDownloadedOffline) NeonGreen.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .testTag("episode_download_btn_${episode.id}")
                ) {
                    when {
                        downloadProgress != null -> Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                progress = { downloadProgress.fraction.coerceAtLeast(0.08f) },
                                color = NeonGreen,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(22.dp)
                            )
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = s.actionCancelDownload,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        episode.isDownloadedOffline -> Icon(
                            imageVector = Icons.Default.DownloadDone,
                            contentDescription = s.actionRemoveDownload,
                            tint = NeonGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        else -> Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = s.actionDownloadOffline,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
            }

            Surface(
                onClick = onCreateSubtitles,
                shape = RoundedCornerShape(12.dp),
                color = if (episode.hasSubtitles) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                border = BorderStroke(
                    1.dp,
                    if (episode.hasSubtitles) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("episode_subtitles_btn_${episode.id}")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = if (episode.hasSubtitles) Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionOff,
                        contentDescription = if (episode.hasSubtitles) s.actionManageSubtitles else s.actionCreateSubtitles,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = if (episode.hasSubtitles) "CC" else "+CC",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            Surface(
                onClick = onPlay,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("episode_play_btn_${episode.id}")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = s.actionPlay,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

