package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ConnectionQualityTier
import com.example.data.model.ConnectionRouteType
import com.example.data.model.HostConnectionHealth
import com.example.data.model.HostServerConfig
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGold
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPurple

private val ConnectionSlowOrange = Color(0xFFF97316)
private val ConnectionOfflineRed = Color(0xFFEF4444)

@Composable
fun connectionTierColor(tier: ConnectionQualityTier): Color = when (tier) {
    ConnectionQualityTier.EXCELLENT -> NeonGreen
    ConnectionQualityTier.GOOD -> NeonCyan
    ConnectionQualityTier.FAIR -> NeonGold
    ConnectionQualityTier.SLOW -> ConnectionSlowOrange
    ConnectionQualityTier.OFFLINE -> ConnectionOfflineRed
    ConnectionQualityTier.CHECKING -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun SignalStrengthBars(
    bars: Int,
    color: Color,
    modifier: Modifier = Modifier,
    isTesting: Boolean = false,
    barWidth: Dp = 3.dp,
    maxBarHeight: Dp = 12.dp
) {
    val pulseAlpha = if (isTesting) {
        val transition = rememberInfiniteTransition(label = "signalPulse")
        val value by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "signalPulseAlpha"
        )
        value
    } else {
        1f
    }

    val inactiveColor = color.copy(alpha = 0.22f)
    Row(
        modifier = modifier.alpha(pulseAlpha),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        for (level in 1..4) {
            val heightFraction = when (level) {
                1 -> 0.36f
                2 -> 0.56f
                3 -> 0.78f
                else -> 1.0f
            }
            val active = level <= bars
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(maxBarHeight * heightFraction)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(if (active) color else inactiveColor)
            )
        }
    }
}

@Composable
fun ConnectionQualityPill(
    health: HostConnectionHealth?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compactForPlayer: Boolean = false,
    testTagName: String = "connection_quality_pill"
) {
    val tier = health?.tier ?: ConnectionQualityTier.CHECKING
    val accent = connectionTierColor(tier)
    val isTesting = health?.isTesting == true || tier == ConnectionQualityTier.CHECKING
    val interactionSource = remember { MutableInteractionSource() }

    if (compactForPlayer) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0x99111827),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
            modifier = modifier
                .height(48.dp)
                .tvFocusRing(interactionSource, shape = RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
                .testTag(testTagName)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 10.dp)
            ) {
                if (tier == ConnectionQualityTier.OFFLINE) {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = "Host connection offline",
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                } else {
                    SignalStrengthBars(
                        bars = health?.signalBars ?: 2,
                        color = accent,
                        isTesting = isTesting,
                        barWidth = 2.5.dp,
                        maxBarHeight = 11.dp
                    )
                }
                Text(
                    text = health?.playerBadgeText ?: "Checking...",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }

    val routeIcon = when (health?.routeType) {
        ConnectionRouteType.LOCAL_LAN -> Icons.Default.Wifi
        ConnectionRouteType.TAILSCALE -> Icons.Default.Cloud
        ConnectionRouteType.REMOTE -> Icons.Default.Public
        else -> Icons.Default.Speed
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .desktopPointerHand()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag(testTagName)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (tier == ConnectionQualityTier.OFFLINE) {
                Icon(
                    imageVector = Icons.Default.WifiOff,
                    contentDescription = "Host offline",
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                SignalStrengthBars(
                    bars = health?.signalBars ?: 2,
                    color = accent,
                    isTesting = isTesting,
                    barWidth = 2.5.dp,
                    maxBarHeight = 11.dp
                )
            }
            Icon(
                imageVector = routeIcon,
                contentDescription = health?.routeFullLabel ?: "Host connection",
                tint = accent,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = health?.let { "${it.tierLabel} • ${it.compactBadgeText}" } ?: "Checking host link...",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ConnectionHealthDialog(
    servers: List<HostServerConfig>,
    healthByServer: Map<String, HostConnectionHealth>,
    isRunningSpeedTest: Boolean,
    onRunSpeedTestAll: () -> Unit,
    onRunSpeedTestServer: (String) -> Unit,
    onOpenHostServers: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .testTag("connection_health_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(NeonCyan.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = null,
                                tint = NeonCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Host Connection Health",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Live Wi-Fi & Tailscale speed and latency",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("connection_health_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close connection diagnostics",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (servers.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "No host servers connected yet.",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Connect a Windows or Linux LootStream Host to measure live Wi-Fi and Tailscale streaming speed.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenHostServers()
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("connection_health_connect_host_btn")
                            ) {
                                Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Connect PC Host", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    servers.forEach { srv ->
                        val health = healthByServer[srv.id] ?: HostConnectionHealth(
                            serverId = srv.id,
                            serverName = srv.name,
                            activeUrl = srv.serverUrl
                        )
                        ServerConnectionHealthCard(
                            server = srv,
                            health = health,
                            isGlobalTesting = isRunningSpeedTest,
                            onRetest = { onRunSpeedTestServer(srv.id) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onRunSpeedTestAll,
                            enabled = !isRunningSpeedTest,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("connection_health_retest_all_btn")
                        ) {
                            if (isRunningSpeedTest) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Testing...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Run Speed Test", fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenHostServers()
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("connection_health_manage_hosts_btn")
                        ) {
                            Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Hosts", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerConnectionHealthCard(
    server: HostServerConfig,
    health: HostConnectionHealth,
    isGlobalTesting: Boolean,
    onRetest: () -> Unit
) {
    val tierColor = connectionTierColor(health.tier)
    val routeBadgeColor = when (health.routeType) {
        ConnectionRouteType.LOCAL_LAN -> NeonGreen
        ConnectionRouteType.TAILSCALE -> NeonPurple
        ConnectionRouteType.REMOTE -> NeonCyan
        ConnectionRouteType.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val routeIcon = when (health.routeType) {
        ConnectionRouteType.LOCAL_LAN -> Icons.Default.Wifi
        ConnectionRouteType.TAILSCALE -> Icons.Default.Cloud
        ConnectionRouteType.REMOTE -> Icons.Default.Public
        ConnectionRouteType.UNKNOWN -> Icons.Default.Dns
    }
    val isBusy = health.isTesting || isGlobalTesting

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, tierColor.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("connection_health_card_${server.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = server.name,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = health.activeUrl.ifBlank { server.serverUrl },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = tierColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, tierColor.copy(alpha = 0.5f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        SignalStrengthBars(
                            bars = health.signalBars,
                            color = tierColor,
                            isTesting = isBusy,
                            barWidth = 3.dp,
                            maxBarHeight = 12.dp
                        )
                        Text(
                            text = health.tierLabel.uppercase(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = tierColor
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = routeBadgeColor.copy(alpha = 0.14f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = routeIcon,
                            contentDescription = null,
                            tint = routeBadgeColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = health.routeFullLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = routeBadgeColor
                        )
                    }
                }

                Text(
                    text = if (isBusy) "Testing..." else "Retest",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isBusy) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !isBusy, onClick = onRetest)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("connection_health_retest_${server.id}")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ConnectionMetricTile(
                    label = "PING",
                    value = health.pingMs?.let { "${it} ms" } ?: "--",
                    accent = tierColor,
                    modifier = Modifier.weight(1f)
                )
                ConnectionMetricTile(
                    label = "JITTER",
                    value = health.jitterMs?.let { "${it} ms" } ?: "--",
                    accent = NeonCyan,
                    modifier = Modifier.weight(1f)
                )
                ConnectionMetricTile(
                    label = "SPEED",
                    value = health.formattedSpeed ?: "--",
                    accent = NeonGreen,
                    modifier = Modifier.weight(1f)
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = health.streamingAdvice,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ConnectionMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
