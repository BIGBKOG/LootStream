package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.HostConnectionHealth
import com.example.data.model.HostProfile
import com.example.data.model.MainTab
import com.example.data.model.MediaLibraryStats
import com.example.data.model.MediaSortOption
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.WatchStatus
import com.example.data.remote.GitHubAppUpdateInfo
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.i18n.localizedLabel
import com.example.ui.channels.AnimatedDvrRecordingPill
import com.example.ui.components.ConnectionQualityPill
import com.example.ui.components.ExpressiveTopActionBar
import com.example.ui.components.ProfileAvatarCircle
import com.example.ui.components.desktopPointerHand
import com.example.ui.density.LocalScreenDensityInfo
import com.example.ui.theme.CollapsibleHeaderState
import com.example.ui.theme.ExpressiveMotion
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.collapsibleHeaderLayout
import com.example.util.LocalLowEndOptimization
import java.util.Locale

@Composable
internal fun HomeTopBarChrome(
    currentTab: MainTab,
    activeHostProfile: HostProfile?,
    reducedMotion: Boolean,
    collapsibleHeaderState: CollapsibleHeaderState,
    isSearchExpanded: Boolean,
    searchQuery: String,
    activeFilterCount: Int,
    connectedServersCount: Int,
    isSyncing: Boolean,
    isLowEndOptimization: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    appUpdateState: AppUpdateUiState = AppUpdateUiState.Idle,
    dismissedUpdateVersion: String = "",
    onOpenProfile: () -> Unit,
    onToggleSearch: () -> Unit,
    onFilterClick: () -> Unit,
    onAddMediaClick: () -> Unit,
    onDismissStatusBanner: () -> Unit,
    onDismissErrorBanner: () -> Unit,
    onDownloadAndInstallUpdate: (GitHubAppUpdateInfo) -> Unit = {},
    onInstallReadyApk: () -> Unit = {},
    onOpenUnknownSourcesSettings: () -> Unit = {},
    onOpenUpdateRelease: (GitHubAppUpdateInfo) -> Unit = {},
    onDismissUpdateBanner: (String) -> Unit = {},
    isOfflineModeEnabled: Boolean = false,
    downloadedCount: Int = 0,
    onToggleOfflineMode: () -> Unit = {},
    primaryConnectionHealth: HostConnectionHealth? = null,
    onConnectionHealthClick: () -> Unit = {},
    unifiedHostCount: Int = 0,
    onUnifiedHostsClick: () -> Unit = {},
    activeDvrCount: Int = 0,
    onActiveDvrClick: () -> Unit = {}
) {
    val s = LocalAppStrings.current
    val screenDensityInfo = LocalScreenDensityInfo.current
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = screenDensityInfo.maxContentWidth)
                .collapsibleHeaderLayout(collapsibleHeaderState, applyParallaxFade = !reducedMotion)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = screenDensityInfo.adaptiveHorizontalPadding, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                if (currentTab == MainTab.HOME) {
                    ProfileAvatarCircle(profile = activeHostProfile, size = 36.dp, onClick = onOpenProfile)
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.ic_lootstream_logo),
                        contentDescription = "LootStream Logo",
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Loot",
                            style = MaterialTheme.typography.titleLarge,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            "Stream",
                            style = MaterialTheme.typography.titleLarge,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    val subtitleLabel = when (currentTab) {
                        MainTab.HOME -> if (activeHostProfile != null) {
                            "${activeHostProfile.name.uppercase()} (${activeHostProfile.maxRating.label}) • ${s.subtitleHome.uppercase()}"
                        } else {
                            s.subtitleHome.uppercase()
                        }
                        MainTab.LIBRARY -> s.subtitleLibrary.uppercase()
                        MainTab.LIVE_TV -> s.subtitleLiveTv.uppercase()
                        MainTab.COLLECTIONS -> s.subtitleVault.uppercase()
                        MainTab.SETTINGS -> s.subtitleSettings.uppercase()
                    }
                    Text(
                        text = subtitleLabel,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            ExpressiveTopActionBar(
                isSearchExpanded = isSearchExpanded && currentTab != MainTab.SETTINGS,
                searchQuery = searchQuery,
                onToggleSearch = onToggleSearch,
                activeFilterCount = activeFilterCount,
                onFilterClick = onFilterClick,
                connectedServersCount = connectedServersCount,
                isSyncing = isSyncing,
                onAddMediaClick = onAddMediaClick,
                isOfflineModeEnabled = isOfflineModeEnabled,
                downloadedCount = downloadedCount,
                onToggleOfflineMode = onToggleOfflineMode,
                isLowEndOptimization = isLowEndOptimization
            )
        }

        AnimatedVisibility(
            visible = ((connectedServersCount > 0 && !isOfflineModeEnabled) || activeDvrCount > 0) && currentTab != MainTab.SETTINGS,
            enter = ExpressiveMotion.expressiveExpandEnter(reducedMotion),
            exit = ExpressiveMotion.expressiveCollapseExit(reducedMotion)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = screenDensityInfo.adaptiveHorizontalPadding, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (connectedServersCount > 0 && !isOfflineModeEnabled) {
                    ConnectionQualityPill(
                        health = primaryConnectionHealth,
                        onClick = onConnectionHealthClick,
                        testTagName = "home_connection_quality_pill"
                    )
                }
                if (activeDvrCount > 0) {
                    AnimatedDvrRecordingPill(
                        label = if (activeDvrCount > 1) "REC ($activeDvrCount)" else "REC",
                        onClick = onActiveDvrClick,
                        containerColor = Color(0xCCDC2626),
                        borderColor = Color(0xFFFCA5A5),
                        beaconColor = Color.White,
                        testTagName = "home_topbar_dvr_rec_pill"
                    )
                }
                if (unifiedHostCount > 1 && connectedServersCount > 0 && !isOfflineModeEnabled) {
                    Surface(
                        onClick = onUnifiedHostsClick,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_unified_hosts_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Dns,
                                contentDescription = s.unifiedHostsConnectedBadge,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "${s.unifiedHostsConnectedBadge} • $unifiedHostCount",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isOfflineModeEnabled && currentTab != MainTab.SETTINGS,
            enter = ExpressiveMotion.expressiveExpandEnter(reducedMotion),
            exit = ExpressiveMotion.expressiveCollapseExit(reducedMotion)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeonGreen.copy(alpha = 0.14f))
                    .border(1.dp, NeonGreen.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .testTag("home_offline_mode_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = NeonGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${s.offlineModeActiveBadge} • ${s.offlineModeDesc}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    onClick = onToggleOfflineMode,
                    shape = RoundedCornerShape(8.dp),
                    color = NeonGreen.copy(alpha = 0.2f),
                    modifier = Modifier.testTag("banner_disable_offline_btn")
                ) {
                    Text(
                        text = "Online",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NeonGreen,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = (errorMessage != null || statusMessage != null) && currentTab != MainTab.SETTINGS,
            enter = ExpressiveMotion.expressiveExpandEnter(reducedMotion),
            exit = ExpressiveMotion.expressiveCollapseExit(reducedMotion)
        ) {
            val isError = errorMessage != null
            val msg = errorMessage ?: statusMessage ?: ""
            val borderTint = if (isError) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, borderTint, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("home_status_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Default.ErrorOutline else Icons.Default.Sync,
                        contentDescription = null,
                        tint = if (isError) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        msg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = if (isError) onDismissErrorBanner else onDismissStatusBanner,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Dismiss",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        val bannerUpdateRelease: GitHubAppUpdateInfo? = when (appUpdateState) {
            is AppUpdateUiState.UpdateAvailable -> appUpdateState.release
            is AppUpdateUiState.Downloading -> appUpdateState.release
            is AppUpdateUiState.ReadyToInstall -> appUpdateState.release
            is AppUpdateUiState.Error -> appUpdateState.release
            else -> null
        }
        val showUpdateBanner = currentTab == MainTab.HOME &&
            bannerUpdateRelease != null &&
            bannerUpdateRelease.releaseTag != dismissedUpdateVersion

        AnimatedVisibility(
            visible = showUpdateBanner,
            enter = ExpressiveMotion.expressiveExpandEnter(reducedMotion),
            exit = ExpressiveMotion.expressiveCollapseExit(reducedMotion)
        ) {
            val update = bannerUpdateRelease ?: return@AnimatedVisibility
            val downloadingState = appUpdateState as? AppUpdateUiState.Downloading
            val readyState = appUpdateState as? AppUpdateUiState.ReadyToInstall

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                NeonGreen.copy(alpha = 0.14f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                            )
                        )
                    )
                    .border(1.dp, NeonGreen.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp)
                    .testTag("home_github_update_banner"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(NeonGreen.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                readyState != null -> Icons.Default.InstallMobile
                                downloadingState != null -> Icons.Default.Download
                                else -> Icons.Default.SystemUpdate
                            },
                            contentDescription = null,
                            tint = NeonGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                downloadingState != null -> stringResource(
                                    R.string.update_downloading,
                                    downloadingState.progressPercent
                                )
                                readyState != null -> stringResource(R.string.update_ready_to_install)
                                else -> stringResource(R.string.update_banner_title, update.releaseTag)
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                readyState?.needsInstallPermission == true -> stringResource(R.string.update_permission_hint)
                                downloadingState != null && downloadingState.totalMb > 0f -> String.format(
                                    Locale.US,
                                    "%.1f / %.1f MB",
                                    downloadingState.downloadedMb,
                                    downloadingState.totalMb
                                )
                                else -> stringResource(R.string.update_direct_note)
                            },
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (downloadingState == null) {
                        Button(
                            onClick = {
                                when {
                                    readyState?.needsInstallPermission == true -> onOpenUnknownSourcesSettings()
                                    readyState != null -> onInstallReadyApk()
                                    update.hasApkAsset -> onDownloadAndInstallUpdate(update)
                                    else -> onOpenUpdateRelease(update)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonGreen,
                                contentColor = Color(0xFF06121A)
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("home_update_view_button")
                        ) {
                            Icon(
                                imageVector = when {
                                    readyState?.needsInstallPermission == true -> Icons.Default.Security
                                    readyState != null -> Icons.Default.InstallMobile
                                    update.hasApkAsset -> Icons.Default.Download
                                    else -> Icons.Default.OpenInBrowser
                                },
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = when {
                                    readyState?.needsInstallPermission == true -> stringResource(R.string.update_allow_install_sources)
                                    readyState != null -> stringResource(R.string.update_install_now)
                                    update.hasApkAsset -> stringResource(R.string.update_banner_action)
                                    else -> stringResource(R.string.update_banner_view_action)
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    IconButton(
                        onClick = { onDismissUpdateBanner(update.releaseTag) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .testTag("home_update_dismiss_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.update_banner_dismiss),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (downloadingState != null) {
                    LinearProgressIndicator(
                        progress = { (downloadingState.progressPercent.coerceIn(0, 100)) / 100f },
                        color = NeonGreen,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 6.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }
        }
    }
}

@Composable
fun VaultSummaryBanner(
    stats: MediaLibraryStats,
    isAnimationsEnabled: Boolean = true,
    onOpenWatchStats: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val effectiveAnimations = isAnimationsEnabled && !LocalLowEndOptimization.current
    val (borderAlpha, iconBob, iconRot) = rememberVaultBannerAnimations(enabled = effectiveAnimations)
    val animatedHours = if (effectiveAnimations) {
        animateFloatAsState(
            targetValue = stats.watchedDurationHours.toFloat(),
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
            label = "animatedWatchedHours"
        ).value
    } else {
        stats.watchedDurationHours.toFloat()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .desktopPointerHand()
            .clickable(onClick = onOpenWatchStats)
            .background(MaterialTheme.colorScheme.surface)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        NeonGreen.copy(alpha = 0.14f),
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f)
                    )
                )
            )
            .border(1.dp, NeonGreen.copy(alpha = borderAlpha * 0.6f), RoundedCornerShape(20.dp))
            .padding(16.dp)
            .testTag("vault_summary_banner")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(NeonGreen.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Bookmarks, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(15.dp))
                    }
                    Text(
                        s.vaultBannerTitle.uppercase(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonGreen,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = String.format(Locale.US, "%.1fh", animatedHours),
                        style = MaterialTheme.typography.displayMedium,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        s.statWatched.uppercase(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonGreen,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${stats.favoritesCount} ★ • ${stats.watchedCount} ${s.statWatched} • ${stats.totalItems} ${s.statTotalMedia}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box(
                modifier = Modifier
                    .then(
                        if (effectiveAnimations) {
                            Modifier.graphicsLayer { translationY = iconBob; rotationZ = iconRot }
                        } else Modifier
                    )
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(NeonGreen.copy(alpha = 0.15f))
                    .border(1.dp, NeonGreen.copy(alpha = borderAlpha), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.BarChart, contentDescription = s.watchStatsButtonLabel, tint = NeonGreen, modifier = Modifier.size(26.dp))
            }
        }
    }
}

@Composable
internal fun ActiveMediaFiltersSummaryPill(
    sourceFilter: MediaSourceType,
    mediaTypeFilter: MediaType,
    watchStatusFilter: WatchStatus?,
    sortOption: MediaSortOption,
    onOpenFilterSheet: () -> Unit,
    onResetFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val language = LocalAppLanguage.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenFilterSheet)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
            Text(
                text = buildString {
                    if (sourceFilter != MediaSourceType.ALL) append(sourceFilter.localizedLabel(language))
                    if (mediaTypeFilter != MediaType.ALL) {
                        if (isNotEmpty()) append(" • ")
                        append(mediaTypeFilter.localizedLabel(language))
                    }
                    if (watchStatusFilter != null) {
                        if (isNotEmpty()) append(" • ")
                        append(watchStatusFilter.localizedLabel(language))
                    }
                    if (sortOption != MediaSortOption.RECENTLY_PLAYED) {
                        if (isNotEmpty()) append(" • ")
                        append(sortOption.localizedLabel(language))
                    }
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = s.filterReset,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onResetFilters)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
internal fun rememberAnimatedBeamAngle(enabled: Boolean): Float {
    if (!enabled) return 0f
    val transition = rememberInfiniteTransition(label = "borderBeamTransition")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 3800, easing = LinearEasing), RepeatMode.Restart),
        label = "borderBeamAngle"
    )
    return angle
}

@Composable
private fun rememberVaultBannerAnimations(enabled: Boolean): Triple<Float, Float, Float> {
    if (!enabled) return Triple(0.6f, 0f, 0f)
    val transition = rememberInfiniteTransition(label = "vaultBannerAnim")
    val borderAlpha by transition.animateFloat(0.4f, 0.9f, infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "vaultBorderAlpha")
    val medalBob by transition.animateFloat(-2.5f, 2.5f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "vaultIconBob")
    val medalRot by transition.animateFloat(-5f, 5f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "vaultIconRot")
    return Triple(borderAlpha, medalBob, medalRot)
}

@Composable
internal fun rememberEmptyBob(enabled: Boolean): Float {
    if (!enabled) return 0f
    val transition = rememberInfiniteTransition(label = "emptyBob")
    val bob by transition.animateFloat(-4f, 4f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "emptyIconBob")
    return bob
}
