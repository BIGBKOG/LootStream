package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.example.ui.density.LocalScreenDensityInfo
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.WatchStatus
import com.example.data.model.formatByteSize
import com.example.data.model.formatPlayerTimestamp
import com.example.data.remote.DownloadStateStatus
import com.example.data.remote.DownloadTaskProgress
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.i18n.localizedLabel
import com.example.ui.UnifiedMediaSource
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGold
import com.example.ui.theme.NeonGreen
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailDialog(
    item: MediaItem,
    isRefreshingMetadata: Boolean = false,
    onRefreshMetadata: (() -> Unit)? = null,
    onBrowseSeasons: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onPlayClick: (Boolean) -> Unit,
    onOpenRetroArch: (() -> Unit)? = null,
    onToggleFavorite: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onUpdateWatchStatus: (WatchStatus) -> Unit,
    onDeleteItem: () -> Unit,
    onOpenCreateSubtitles: (() -> Unit)? = null,
    downloadProgress: DownloadTaskProgress? = null,
    onDownloadOffline: (() -> Unit)? = null,
    onCancelDownload: (() -> Unit)? = null,
    onRemoveOfflineDownload: (() -> Unit)? = null,
    unifiedSources: List<UnifiedMediaSource> = emptyList(),
    onPlayUnifiedSource: ((UnifiedMediaSource) -> Unit)? = null
) {
    val screenDensityInfo = LocalScreenDensityInfo.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler { onDismiss() }

        MediaDetailInspectorPanel(
            item = item,
            isRefreshingMetadata = isRefreshingMetadata,
            onRefreshMetadata = onRefreshMetadata,
            onBrowseSeasons = onBrowseSeasons,
            onDismiss = onDismiss,
            onPlayClick = onPlayClick,
            onOpenRetroArch = onOpenRetroArch,
            onToggleFavorite = onToggleFavorite,
            onToggleWatchlist = onToggleWatchlist,
            onUpdateWatchStatus = onUpdateWatchStatus,
            onDeleteItem = onDeleteItem,
            onOpenCreateSubtitles = onOpenCreateSubtitles,
            downloadProgress = downloadProgress,
            onDownloadOffline = onDownloadOffline,
            onCancelDownload = onCancelDownload,
            onRemoveOfflineDownload = onRemoveOfflineDownload,
            unifiedSources = unifiedSources,
            onPlayUnifiedSource = onPlayUnifiedSource,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = screenDensityInfo.maxDialogWidth)
                .padding(16.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailInspectorPanel(
    item: MediaItem,
    isRefreshingMetadata: Boolean = false,
    onRefreshMetadata: (() -> Unit)? = null,
    onBrowseSeasons: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onPlayClick: (Boolean) -> Unit,
    onOpenRetroArch: (() -> Unit)? = null,
    onToggleFavorite: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onUpdateWatchStatus: (WatchStatus) -> Unit,
    onDeleteItem: () -> Unit,
    onOpenCreateSubtitles: (() -> Unit)? = null,
    downloadProgress: DownloadTaskProgress? = null,
    onDownloadOffline: (() -> Unit)? = null,
    onCancelDownload: (() -> Unit)? = null,
    onRemoveOfflineDownload: (() -> Unit)? = null,
    unifiedSources: List<UnifiedMediaSource> = emptyList(),
    onPlayUnifiedSource: ((UnifiedMediaSource) -> Unit)? = null,
    isDockedSidePane: Boolean = false,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val language = LocalAppLanguage.current
    val sourceColor = sourceAccentColor(item.sourceType)

    Surface(
        shape = RoundedCornerShape(if (isDockedSidePane) 20.dp else 24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)),
        modifier = modifier
            .then(if (isDockedSidePane) Modifier.fillMaxHeight() else Modifier)
            .testTag("media_detail_dialog")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
                val isEpisode = item.mediaType == MediaType.EPISODE
                val episodePictureUrl = if (isEpisode) {
                    item.backdropUrl.takeIf { it.isNotBlank() && it != item.posterUrl }.orEmpty()
                } else {
                    item.backdropUrl.ifBlank { item.posterUrl }
                }
                val heroModel = rememberOptimizedImageRequest(episodePictureUrl, widthPx = 720, heightPx = 440)
                // Hero Backdrop
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    if (heroModel != null) {
                        AsyncImage(
                            model = heroModel,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(sourceColor.copy(alpha = 0.28f), MaterialTheme.colorScheme.surfaceVariant)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(mediaTypeIcon(item.mediaType), contentDescription = null, tint = sourceColor, modifier = Modifier.size(64.dp))
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x55000000), Color.Transparent, MaterialTheme.colorScheme.surface)
                                )
                            )
                    )

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0xAA0B0F19))
                            .testTag("detail_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xCC0B0F19),
                            border = BorderStroke(1.dp, sourceColor.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = item.sourceType.localizedLabel(language).uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = sourceColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (item.contentRating.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xCC111827),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = item.contentRating,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (item.codecBadge.isNotBlank()) {
                            Surface(shape = RoundedCornerShape(8.dp), color = Color(0xCC131926)) {
                                Text(
                                    text = item.codecBadge,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (item.supportsSubtitles) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (item.hasSubtitles) Color(0xCC064E3B) else Color(0xCC1F2937),
                                border = BorderStroke(
                                    1.dp,
                                    if (item.hasSubtitles) Color(0xFF34D399) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                )
                            ) {
                                Text(
                                    text = if (item.hasSubtitles) s.subtitlesReadyLabel else s.subtitlesNoneLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (item.hasSubtitles) Color(0xFF6EE7B7) else Color(0xFFD1D5DB),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (item.isDownloadedOffline) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xCC064E3B),
                                border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.8f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DownloadDone,
                                        contentDescription = s.badgeDownloaded,
                                        tint = NeonGreen,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = s.badgeDownloaded,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = NeonGreen
                                    )
                                }
                            }
                        }
                    }
                }

                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    // Poster Thumbnail + Title / Year / Rating / Director header row
                    val cardThumbUrl = if (isEpisode) episodePictureUrl else item.posterUrl
                    val cardThumbModel = rememberOptimizedImageRequest(
                        url = cardThumbUrl,
                        widthPx = if (isEpisode) 480 else 320,
                        heightPx = if (isEpisode) 300 else 460
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (cardThumbModel != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .width(if (isEpisode) 128.dp else 88.dp)
                                    .height(if (isEpisode) 78.dp else 132.dp)
                                    .testTag("detail_poster_image")
                            ) {
                                AsyncImage(
                                    model = cardThumbModel,
                                    contentDescription = if (isEpisode) "${item.title} episode image" else "${item.title} poster",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val sub = listOfNotNull(
                                    item.subtitle.takeIf { it.isNotBlank() },
                                    item.releaseYear?.toString(),
                                    item.formattedDuration.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                                if (sub.isNotBlank()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                                if (item.communityRating != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Star, contentDescription = null, tint = NeonGold, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = String.format(Locale.US, "%.1f", item.communityRating),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = NeonGold
                                        )
                                    }
                                }
                            }

                            if (item.director.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${s.detailDirector}: ${item.director}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("detail_director_text")
                                )
                            }
                        }
                    }

                    if (item.progressFraction > 0.01f && item.durationMs > 0L) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { item.progressFraction },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${formatPlayerTimestamp(item.playbackPositionMs)} / ${formatPlayerTimestamp(item.durationMs)}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Primary Play / Resume & Restart row
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { onPlayClick(false) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_play_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (item.isResumeAvailable) s.actionResume else s.actionPlay,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (item.isResumeAvailable) {
                            OutlinedButton(
                                onClick = { onPlayClick(true) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("detail_restart_button")
                            ) {
                                Icon(Icons.Default.Replay, contentDescription = s.actionReplay, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (unifiedSources.size > 1 && onPlayUnifiedSource != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_unified_sources_card")
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = "${s.unifiedSourcesTitle} (${unifiedSources.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonCyan
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    unifiedSources.forEach { src ->
                                        val isCurrent = src.item.id == item.id
                                        val sz = formatByteSize(src.fileSizeBytes)
                                        val badgeParts = listOfNotNull(
                                            src.routeLabel.takeIf { it.isNotBlank() },
                                            src.codecBadge.takeIf { it.isNotBlank() },
                                            sz.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        Surface(
                                            onClick = { onPlayUnifiedSource(src) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isCurrent) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            },
                                            border = BorderStroke(
                                                width = if (isCurrent) 1.5.dp else 1.dp,
                                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            ),
                                            modifier = Modifier
                                                .testTag("detail_host_source_${src.serverId}")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier
                                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(if (src.isOnline) NeonGreen else MaterialTheme.colorScheme.error)
                                                )
                                                Column {
                                                    Text(
                                                        text = src.serverName,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    if (badgeParts.isNotBlank()) {
                                                        Text(
                                                            text = badgeParts,
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (downloadProgress != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    val sizeProgress = if (downloadProgress.totalBytes > 0L) {
                                        "${formatByteSize(downloadProgress.bytesDownloaded).ifBlank { "0 KB" }} / ${formatByteSize(downloadProgress.totalBytes)}"
                                    } else {
                                        formatByteSize(downloadProgress.bytesDownloaded)
                                    }
                                    Text(
                                        text = if (downloadProgress.status == DownloadStateStatus.QUEUED) {
                                            s.actionQueued
                                        } else {
                                            "${s.actionDownloading} ${downloadProgress.percent}% ${if (sizeProgress.isNotBlank()) "• $sizeProgress" else ""}"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NeonGreen
                                    )
                                    if (onCancelDownload != null) {
                                        Text(
                                            text = s.actionCancelDownload,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFEF4444),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable(onClick = onCancelDownload)
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .testTag("detail_cancel_download_button")
                                        )
                                    }
                                }
                                if (downloadProgress.totalBytes > 0L && downloadProgress.status == DownloadStateStatus.DOWNLOADING) {
                                    LinearProgressIndicator(
                                        progress = { downloadProgress.fraction },
                                        color = NeonGreen,
                                        trackColor = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = NeonGreen,
                                        trackColor = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                    )
                                }
                            }
                        }
                    } else if (item.isDownloadedOffline && onRemoveOfflineDownload != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onRemoveOfflineDownload,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("detail_remove_download_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DownloadDone,
                                contentDescription = s.actionRemoveDownload,
                                tint = NeonGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val sz = item.formattedDownloadedSize
                            Text(
                                text = if (sz.isNotBlank()) "${s.actionRemoveDownload} ($sz)" else s.actionRemoveDownload,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    } else if (item.supportsDownload && onDownloadOffline != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onDownloadOffline,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("detail_download_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DownloadForOffline,
                                contentDescription = s.actionDownloadOffline,
                                tint = NeonGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val sz = item.formattedFileSize
                            Text(
                                text = if (sz.isNotBlank()) "${s.actionDownloadOffline} ($sz)" else s.actionDownloadOffline,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (item.isEmulatedGame && onOpenRetroArch != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onOpenRetroArch,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("detail_retroarch_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Memory,
                                contentDescription = "RetroArch Core Loader",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("RetroArch Core Loader (Cores, Shaders & Cheats)", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Favorite, Queue & Fetch Metadata row
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onToggleFavorite,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_favorite_button")
                        ) {
                            Icon(
                                imageVector = if (item.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = null,
                                tint = if (item.isFavorite) Color(0xFFFB7185) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (item.isFavorite) s.actionFavorited else s.actionFavorite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = onToggleWatchlist,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_queue_button")
                        ) {
                            Icon(
                                imageVector = if (item.isWatchlist) Icons.Default.PlaylistAddCheck else Icons.Default.PlaylistAdd,
                                contentDescription = null,
                                tint = if (item.isWatchlist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (item.isWatchlist) s.actionInQueue else s.actionAddToQueue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (onBrowseSeasons != null &&
                        (item.mediaType == MediaType.SERIES || item.mediaType == MediaType.EPISODE || !item.seriesName.isNullOrBlank())
                    ) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onBrowseSeasons,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("detail_browse_seasons_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tv,
                                contentDescription = "Browse Seasons",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val browseLabel = when (language) {
                                com.example.i18n.AppLanguage.SPANISH -> "Explorar Temporadas y Episodios"
                                com.example.i18n.AppLanguage.FRENCH -> "Parcourir Saisons & Épisodes"
                                com.example.i18n.AppLanguage.ENGLISH -> "Browse Seasons & Episodes"
                            }
                            Text(browseLabel, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (onRefreshMetadata != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onRefreshMetadata,
                            enabled = !isRefreshingMetadata,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("detail_refresh_metadata_button")
                        ) {
                            if (isRefreshingMetadata) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(s.actionRefreshingMetadata, fontWeight = FontWeight.SemiBold)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = s.actionRefreshMetadata,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(s.actionRefreshMetadata, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    if (item.supportsSubtitles && onOpenCreateSubtitles != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onOpenCreateSubtitles,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (!item.hasSubtitles) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag(if (item.hasSubtitles) "detail_manage_subtitles_button" else "detail_create_subtitles_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ClosedCaption,
                                contentDescription = if (item.hasSubtitles) s.actionManageSubtitles else s.actionCreateSubtitles,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (item.hasSubtitles) s.actionManageSubtitles else s.actionCreateSubtitles,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (item.genres.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item.genres.forEach { genre ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = genre,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (item.overview.isNotBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = s.detailOverview,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = item.overview,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("detail_overview_text")
                        )
                    }

                    if (item.cast.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = s.detailCast,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("detail_cast_list")
                        ) {
                            item.cast.forEach { actor ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = actor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = s.detailWatchStatus,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WatchStatus.entries.forEach { st ->
                            FilterChip(
                                selected = item.watchStatus == st,
                                onClick = { onUpdateWatchStatus(st) },
                                label = { Text(st.localizedLabel(language), fontSize = 12.sp) }
                            )
                        }
                    }

                    // Technical stream details
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = s.detailMediaInfo,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            DetailInfoRow(s.detailServer, item.sourceType.localizedLabel(language))
                            if (item.originServerName.isNotBlank()) {
                                DetailInfoRow(
                                    s.unifiedOriginLabel,
                                    if (item.isFederatedPeer) "${item.originServerName} (Peer)" else item.originServerName
                                )
                            }
                            if (item.contentRating.isNotBlank()) {
                                val ratingLabel = when (language) {
                                    com.example.i18n.AppLanguage.SPANISH -> "Clasificación"
                                    com.example.i18n.AppLanguage.FRENCH -> "Classification"
                                    com.example.i18n.AppLanguage.ENGLISH -> "Rating"
                                }
                                DetailInfoRow(ratingLabel, item.contentRating)
                            }
                            if (item.director.isNotBlank()) DetailInfoRow(s.detailDirector, item.director)
                            if (item.imdbId.isNotBlank()) DetailInfoRow(s.detailImdbId, item.imdbId)
                            if (item.codecBadge.isNotBlank()) DetailInfoRow(s.detailCodec, item.codecBadge)
                            if (item.formattedDuration.isNotBlank()) DetailInfoRow(s.detailDuration, item.formattedDuration)
                            if (item.formattedFileSize.isNotBlank()) DetailInfoRow(s.detailFileSize, item.formattedFileSize)
                            if (item.isDownloadedOffline) {
                                DetailInfoRow(s.badgeDownloaded, item.formattedDownloadedSize.ifBlank { "Ready" })
                            }
                        }
                    }

                    if (item.sourceType != MediaSourceType.PC_HOST) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                                .clickable(onClick = onDeleteItem)
                                .testTag("detail_delete_button")
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(s.actionRemoveItem, color = Color(0xFFEF4444), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}
