package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.HostProfile
import com.example.data.model.MainTab
import com.example.i18n.LocalAppStrings
import com.example.ui.theme.ExpressiveMotion
import com.example.ui.theme.NeonGreen

@Composable
fun DesktopNavigationRail(
    selectedTab: MainTab,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onTabSelected: (MainTab) -> Unit,
    activeHostProfile: HostProfile?,
    connectedServersCount: Int,
    isSyncing: Boolean,
    vaultCount: Int,
    upNextCount: Int,
    onOpenProfile: () -> Unit,
    onOpenHosts: () -> Unit,
    onSyncAll: () -> Unit,
    tvChannelCount: Int = 0,
    isTvGuideOpen: Boolean = false,
    onOpenTvGuide: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val railWidth by animateDpAsState(
        targetValue = if (isExpanded) 232.dp else 86.dp,
        animationSpec = ExpressiveMotion.spatialDefault(),
        label = "desktop_rail_width"
    )
    val themePrimary = MaterialTheme.colorScheme.primary

    Surface(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .testTag("desktop_nav_rail"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Header: Brand + Collapse/Expand button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (isExpanded) Arrangement.SpaceBetween else Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    if (isExpanded) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_lootstream_logo),
                                contentDescription = "LootStream",
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Loot",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Stream",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = themePrimary
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onToggleExpanded,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .desktopPointerHand()
                            .testTag("desktop_rail_toggle")
                    ) {
                        Icon(
                            imageVector = if (isExpanded) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu,
                            contentDescription = if (isExpanded) "Collapse sidebar" else "Expand sidebar",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Active Profile Quick Card
                val profileInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .desktopHoverSurface(profileInteraction, shape = RoundedCornerShape(14.dp))
                        .clickable(interactionSource = profileInteraction, indication = null, onClick = onOpenProfile)
                        .testTag("desktop_rail_profile_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (isExpanded) Arrangement.Start else Arrangement.Center,
                        modifier = Modifier.padding(horizontal = if (isExpanded) 10.dp else 6.dp, vertical = 8.dp)
                    ) {
                        ProfileAvatarCircle(profile = activeHostProfile, size = 34.dp, onClick = onOpenProfile)
                        if (isExpanded) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeHostProfile?.name ?: "Host Profile",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = activeHostProfile?.maxRating?.label ?: "All Ratings",
                                    fontSize = 10.sp,
                                    color = themePrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                DesktopRailNavItem(
                    title = s.tabHome,
                    icon = Icons.Default.Home,
                    shortcutHint = "1",
                    isSelected = selectedTab == MainTab.HOME,
                    isExpanded = isExpanded,
                    onClick = { onTabSelected(MainTab.HOME) },
                    testTag = "nav_tab_home"
                )
                DesktopRailNavItem(
                    title = s.tabLibrary,
                    icon = Icons.Default.VideoLibrary,
                    shortcutHint = "2",
                    isSelected = selectedTab == MainTab.LIBRARY,
                    isExpanded = isExpanded,
                    onClick = { onTabSelected(MainTab.LIBRARY) },
                    testTag = "nav_tab_library"
                )
                DesktopRailNavItem(
                    title = s.tabUpNext,
                    icon = Icons.Default.PlaylistPlay,
                    shortcutHint = "3",
                    badgeCount = upNextCount.takeIf { it > 0 },
                    isSelected = selectedTab == MainTab.UP_NEXT,
                    isExpanded = isExpanded,
                    onClick = { onTabSelected(MainTab.UP_NEXT) },
                    testTag = "nav_tab_up_next"
                )
                DesktopRailNavItem(
                    title = s.tabVault,
                    icon = Icons.Default.Bookmarks,
                    shortcutHint = "4",
                    badgeCount = vaultCount.takeIf { it > 0 },
                    isSelected = selectedTab == MainTab.COLLECTIONS,
                    isExpanded = isExpanded,
                    onClick = { onTabSelected(MainTab.COLLECTIONS) },
                    testTag = "nav_tab_vault"
                )
                DesktopRailNavItem(
                    title = "Live TV",
                    icon = Icons.Default.LiveTv,
                    shortcutHint = "TV",
                    badgeCount = tvChannelCount.takeIf { it > 0 },
                    isSelected = isTvGuideOpen,
                    isExpanded = isExpanded,
                    onClick = onOpenTvGuide,
                    testTag = "nav_tab_live_tv"
                )
                DesktopRailNavItem(
                    title = s.tabSettings,
                    icon = Icons.Default.Settings,
                    shortcutHint = "5",
                    isSelected = selectedTab == MainTab.SETTINGS && !isTvGuideOpen,
                    isExpanded = isExpanded,
                    onClick = { onTabSelected(MainTab.SETTINGS) },
                    testTag = "nav_tab_settings"
                )
            }

            // Bottom Utility Actions in Rail (Hosts, Sync, Keyboard Hint)
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                val hostInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (connectedServersCount > 0) NeonGreen.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(
                        1.dp,
                        if (connectedServersCount > 0) NeonGreen.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .desktopHoverSurface(
                            hostInteraction,
                            shape = RoundedCornerShape(12.dp),
                            hoverBorderColor = if (connectedServersCount > 0) NeonGreen else themePrimary
                        )
                        .clickable(interactionSource = hostInteraction, indication = null, onClick = onOpenHosts)
                        .testTag("desktop_rail_hosts_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (isExpanded) Arrangement.Start else Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Dns,
                            contentDescription = "PC Hosts",
                            tint = if (connectedServersCount > 0) NeonGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        if (isExpanded) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (connectedServersCount > 0) "$connectedServersCount Host Online" else s.actionConnectServer,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val syncInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .desktopHoverSurface(syncInteraction, shape = RoundedCornerShape(12.dp), enabled = !isSyncing)
                        .clickable(
                            interactionSource = syncInteraction,
                            indication = null,
                            enabled = !isSyncing,
                            onClick = onSyncAll
                        )
                        .testTag("desktop_rail_sync_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (isExpanded) Arrangement.Start else Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = themePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = s.hostSyncNow,
                                tint = themePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (isExpanded) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = s.hostSyncNow,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = themePrimary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1
                            )
                            Text(
                                text = "R",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = themePrimary.copy(alpha = 0.75f)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = isExpanded) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Keyboard,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Ctrl+F • 1-5 • Space • Esc",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopRailNavItem(
    title: String,
    icon: ImageVector,
    shortcutHint: String,
    isSelected: Boolean,
    isExpanded: Boolean,
    onClick: () -> Unit,
    testTag: String,
    badgeCount: Int? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val themePrimary = MaterialTheme.colorScheme.primary
    val themeSecondary = MaterialTheme.colorScheme.secondary

    val bgColor by animateColorAsState(
        targetValue = when {
            isSelected -> themePrimary.copy(alpha = 0.2f)
            isHovered -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
            else -> Color.Transparent
        },
        animationSpec = ExpressiveMotion.effectsFast(),
        label = "rail_item_bg_$testTag"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) themePrimary else if (isHovered) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = ExpressiveMotion.effectsFast(),
        label = "rail_item_fg_$testTag"
    )

    val itemBrush = if (isSelected) {
        Brush.horizontalGradient(
            listOf(themePrimary.copy(alpha = 0.24f), themeSecondary.copy(alpha = 0.14f))
        )
    } else {
        Brush.horizontalGradient(listOf(bgColor, bgColor))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .background(itemBrush)
            .then(
                if (isSelected) {
                    Modifier.border(1.dp, themePrimary.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                } else if (isHovered) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                } else Modifier
            )
            .desktopPointerHand()
            .hoverable(interactionSource = interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = if (isExpanded) 12.dp else 6.dp, vertical = if (isExpanded) 12.dp else 10.dp)
            .testTag(testTag),
        contentAlignment = if (isExpanded) Alignment.CenterStart else Alignment.Center
    ) {
        if (isExpanded) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (badgeCount != null && badgeCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = themePrimary
                    ) {
                        Text(
                            text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = shortcutHint,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor.copy(alpha = 0.55f)
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = contentColor,
                        modifier = Modifier.size(22.dp)
                    )
                    if (badgeCount != null && badgeCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(themePrimary)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = title,
                    fontSize = 10.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
