package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.HostConnectionHealth
import com.example.data.model.HostServerConfig
import com.example.data.model.HostTranscodeCapabilities
import com.example.data.remote.DiscoveredHost
import com.example.i18n.LocalAppStrings
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPurple

private const val TAILSCALE_PACKAGE_NAME = "com.tailscale.ipn"

private fun isTailscaleInstalled(context: Context): Boolean {
    return runCatching {
        context.packageManager.getLaunchIntentForPackage(TAILSCALE_PACKAGE_NAME) != null
    }.getOrDefault(false)
}

private fun openTailscaleOrPlayStore(context: Context) {
    val launchIntent = runCatching {
        context.packageManager.getLaunchIntentForPackage(TAILSCALE_PACKAGE_NAME)
    }.getOrNull()
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launchIntent) }
        return
    }
    val marketIntent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("market://details?id=$TAILSCALE_PACKAGE_NAME")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(marketIntent) }.isFailure) {
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$TAILSCALE_PACKAGE_NAME")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(webIntent) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HostServerDialog(
    servers: List<HostServerConfig>,
    serverOnlineStatus: Map<String, Boolean> = emptyMap(),
    serverConnectionHealth: Map<String, HostConnectionHealth> = emptyMap(),
    hostTranscodeCapabilities: Map<String, HostTranscodeCapabilities> = emptyMap(),
    discoveredHosts: List<DiscoveredHost>,
    isDiscoveringHosts: Boolean,
    isSyncing: Boolean,
    initialTailscaleEnabled: Boolean = false,
    initialRemoteUrl: String = "",
    unifiedHostCount: Int = servers.count { it.isActive },
    unifyMultiHostLibrary: Boolean = true,
    dedupeUnifiedTitles: Boolean = true,
    onToggleUnifyMultiHost: (Boolean) -> Unit = {},
    onToggleDedupeUnified: (Boolean) -> Unit = {},
    onTailscaleToggleChanged: (Boolean) -> Unit = {},
    onRemoteUrlChanged: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onDiscoverHosts: () -> Unit,
    onProbeServersStatus: () -> Unit = {},
    onRunSpeedTest: (String) -> Unit = {},
    onConnectQuickCode: (code: String, preferredUrl: String?, remoteUrl: String?, onDone: (Boolean, String?) -> Unit) -> Unit,
    onConnectQrPayload: (rawQr: String, onDone: (Boolean, String?) -> Unit) -> Unit,
    onConnect: (url: String, remoteUrl: String, pin: String, onDone: (Boolean, String?) -> Unit) -> Unit,
    onSyncServer: (String) -> Unit,
    onRemoveServer: (String) -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var quickCodeInput by remember { mutableStateOf("") }
    var selectedDiscoveredUrl by remember { mutableStateOf<String?>(null) }
    var urlInput by remember { mutableStateOf("http://192.168.1.") }
    var remoteUrlInput by remember(initialRemoteUrl) { mutableStateOf(initialRemoteUrl) }
    var tailscaleEnabled by remember(initialTailscaleEnabled) { mutableStateOf(initialTailscaleEnabled) }
    val tailscaleAppInstalled = remember(context) { isTailscaleInstalled(context) }
    val hasCameraHardware = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    var pinInput by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    var showManualForm by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onDiscoverHosts()
        onProbeServersStatus()
    }

    LaunchedEffect(discoveredHosts) {
        if (selectedDiscoveredUrl == null && discoveredHosts.isNotEmpty()) {
            selectedDiscoveredUrl = discoveredHosts.first().primaryUrl
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .heightIn(max = 760.dp)
                .testTag("host_server_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeonPurple.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Computer,
                            contentDescription = null,
                            tint = NeonPurple
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.hostDialogTitle,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Wi-Fi QR Code, 6-Digit Easy Login & Tailscale Remote",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = s.cancelAction)
                    }
                }

                // 1. Primary Easy Wi-Fi Login Card (QR + Auto-Discovery + 6-Digit Code)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.32f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (hasCameraHardware) {
                            Button(
                                onClick = {
                                    localError = null
                                    showQrScanner = true
                                },
                                enabled = !isSyncing,
                                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("scan_host_qr_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.QrCodeScanner,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = s.hostScanQrBtn,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = NeonCyan.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tv_no_camera_hint")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Wifi,
                                        contentDescription = null,
                                        tint = NeonCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "TV / Camera-free mode: select your host below and enter the 6-digit Easy Login code.",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Wifi,
                                contentDescription = null,
                                tint = NeonGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = s.hostNearbyTitle,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDiscoverHosts,
                                enabled = !isDiscoveringHosts,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("discover_hosts_refresh_btn")
                            ) {
                                if (isDiscoveringHosts) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = s.hostNearbyTitle,
                                        tint = NeonCyan
                                    )
                                }
                            }
                        }

                        if (isDiscoveringHosts && discoveredHosts.isEmpty()) {
                            Text(
                                text = s.hostScanningWifi,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (discoveredHosts.isEmpty()) {
                            Text(
                                text = s.hostNoNearbyFound,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                discoveredHosts.forEach { host ->
                                    val isSelected = selectedDiscoveredUrl == host.primaryUrl
                                    val alreadyPaired = servers.any { it.id == host.serverId }
                                    val metaSuffix = buildList {
                                        add(host.routeLabel)
                                        if (host.itemCount > 0) add("${host.itemCount} items")
                                        if (alreadyPaired) add("Paired")
                                    }.joinToString(" • ")
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            selectedDiscoveredUrl = host.primaryUrl
                                            urlInput = host.primaryUrl
                                            if (host.tailscaleUrl.isNotBlank()) {
                                                remoteUrlInput = host.tailscaleUrl
                                                onRemoteUrlChanged(host.tailscaleUrl)
                                            }
                                            localError = null
                                        },
                                        label = {
                                            Column {
                                                Text(
                                                    text = "${host.serverName} (${host.hostPlatform})",
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = metaSuffix,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (host.routeLabel.contains("Tailscale", true)) Icons.Default.Cloud else Icons.Default.Computer,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = NeonGreen.copy(alpha = 0.2f),
                                            selectedLabelColor = NeonGreen
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = quickCodeInput,
                            onValueChange = {
                                quickCodeInput = it.filter { ch -> ch.isDigit() }.take(6)
                                localError = null
                            },
                            label = { Text(s.hostQuickCodeLabel) },
                            placeholder = { Text(s.hostQuickCodeHint) },
                            leadingIcon = { Icon(Icons.Default.Pin, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 4.sp
                            ),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quick_code_input")
                        )

                        OutlinedTextField(
                            value = remoteUrlInput,
                            onValueChange = {
                                remoteUrlInput = it
                                onRemoteUrlChanged(it)
                                localError = null
                            },
                            label = { Text(s.hostRemoteIpLabel) },
                            placeholder = { Text(s.hostRemoteIpHint) },
                            leadingIcon = { Icon(Icons.Default.Cloud, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("host_remote_url_input")
                        )

                        Button(
                            onClick = {
                                val cleaned = quickCodeInput.filter { it.isDigit() }
                                if (cleaned.length != 6) {
                                    localError = s.hostQuickCodeHint
                                    return@Button
                                }
                                onConnectQuickCode(
                                    cleaned,
                                    selectedDiscoveredUrl,
                                    remoteUrlInput.trim().ifBlank { null }
                                ) { ok, err ->
                                    if (ok) {
                                        localError = null
                                        quickCodeInput = ""
                                    } else {
                                        localError = err
                                    }
                                }
                            },
                            enabled = !isSyncing,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("quick_code_submit_btn")
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(s.hostQuickCodeBtn, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // 1b. Remote Access (Tailscale) Switch & App Launcher
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(
                        1.dp,
                        if (tailscaleEnabled) NeonGreen.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = null,
                                tint = if (tailscaleEnabled) NeonGreen else NeonCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.hostRemoteAccessTitle,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = s.hostRemoteAccessSubtitle,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = tailscaleEnabled,
                                onCheckedChange = { enabled ->
                                    tailscaleEnabled = enabled
                                    onTailscaleToggleChanged(enabled)
                                    if (enabled) {
                                        openTailscaleOrPlayStore(context)
                                    }
                                },
                                modifier = Modifier.testTag("tailscale_remote_switch")
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (!tailscaleEnabled) {
                                    tailscaleEnabled = true
                                    onTailscaleToggleChanged(true)
                                }
                                openTailscaleOrPlayStore(context)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("tailscale_launch_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (tailscaleAppInstalled) s.hostTailscaleOpenBtn else s.hostTailscaleInstallBtn,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                localError?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // 2. Collapsible Manual IP / Static PIN fallback
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showManualForm = !showManualForm }
                        .testTag("manual_host_toggle_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = s.hostManualToggle,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (showManualForm) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = s.hostManualToggle,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                AnimatedVisibility(visible = showManualForm) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = {
                                urlInput = it
                                localError = null
                            },
                            label = { Text(s.hostUrlLabel) },
                            placeholder = { Text(s.hostUrlHint) },
                            leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("host_url_input")
                        )

                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = {
                                pinInput = it.filter { ch -> ch.isDigit() }.take(8)
                                localError = null
                            },
                            label = { Text(s.hostPinLabel) },
                            placeholder = { Text(s.hostPinHint) },
                            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("host_pin_input")
                        )

                        OutlinedButton(
                            onClick = {
                                val trimmedLocal = urlInput.trim().let {
                                    if (it == "http://192.168.1.") "" else it
                                }
                                val trimmedRemote = remoteUrlInput.trim()
                                val validLocal = trimmedLocal.isNotBlank() && !trimmedLocal.endsWith(".")
                                val validRemote = trimmedRemote.isNotBlank() && !trimmedRemote.endsWith(".")
                                if (!validLocal && !validRemote) {
                                    localError = s.hostUrlHint
                                    return@OutlinedButton
                                }
                                onConnect(
                                    if (validLocal) trimmedLocal else "",
                                    if (validRemote) trimmedRemote else "",
                                    pinInput.trim()
                                ) { ok, err ->
                                    if (ok) {
                                        localError = null
                                        pinInput = ""
                                    } else {
                                        localError = err
                                    }
                                }
                            },
                            enabled = !isSyncing,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("host_connect_submit_btn")
                        ) {
                            Text(s.hostConnectBtn, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // 3. Unified Multi-Host Library Controls
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
                    border = BorderStroke(
                        1.dp,
                        if (unifyMultiHostLibrary && unifiedHostCount > 1) NeonGreen.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("host_unified_library_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = null,
                                tint = if (unifyMultiHostLibrary) NeonGreen else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${s.unifiedLibraryTitle} ($unifiedHostCount)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = s.unifiedLibraryDesc,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = unifyMultiHostLibrary,
                                onCheckedChange = onToggleUnifyMultiHost,
                                modifier = Modifier.testTag("switch_host_unify_library")
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.unifiedDedupeTitle,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = s.unifiedDedupeDesc,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = dedupeUnifiedTitles,
                                enabled = unifyMultiHostLibrary,
                                onCheckedChange = onToggleDedupeUnified,
                                modifier = Modifier.testTag("switch_host_dedupe_titles")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = s.hostConnectedServers,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary
                )

                if (servers.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = s.hostNoServers,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        servers.forEach { srv ->
                            val onlineState = serverOnlineStatus[srv.id]
                            val dotColor = when (onlineState) {
                                true -> NeonGreen
                                false -> Color(0xFFEF4444)
                                null -> MaterialTheme.colorScheme.outline
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                border = BorderStroke(
                                    1.dp,
                                    if (onlineState == false) Color(0xFFEF4444).copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("host_server_card_${srv.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = srv.name,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (onlineState != null) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (onlineState) {
                                                        NeonGreen.copy(alpha = 0.18f)
                                                    } else {
                                                        Color(0xFFEF4444).copy(alpha = 0.18f)
                                                    }
                                                ) {
                                                    Text(
                                                        text = if (onlineState) s.hostStatusOnline else s.hostStatusOffline,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (onlineState) NeonGreen else Color(0xFFFCA5A5),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${srv.hostPlatform} • ${srv.serverUrl} • ${srv.itemCount} items",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val gpuCaps = hostTranscodeCapabilities[srv.id]
                                        if (gpuCaps != null) {
                                            Text(
                                                text = "Hardware GPU • ${gpuCaps.summaryBadge}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (gpuCaps.hasAnyHardwareGpu) NeonGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (srv.remoteUrl.isNotBlank() && srv.remoteUrl != srv.serverUrl) {
                                            Text(
                                                text = "Tailscale • ${srv.remoteUrl}",
                                                fontSize = 11.sp,
                                                color = NeonCyan,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val health = serverConnectionHealth[srv.id]
                                        if (health != null) {
                                            val healthColor = connectionTierColor(health.tier)
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                SignalStrengthBars(
                                                    bars = health.signalBars,
                                                    color = healthColor,
                                                    isTesting = health.isTesting,
                                                    barWidth = 2.dp,
                                                    maxBarHeight = 9.dp
                                                )
                                                Text(
                                                    text = "${health.tierLabel} • ${health.compactBadgeText}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = healthColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = { onRunSpeedTest(srv.id) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("host_speed_test_btn_${srv.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Speed,
                                            contentDescription = "Test connection speed",
                                            tint = NeonCyan
                                        )
                                    }
                                    IconButton(
                                        onClick = { onSyncServer(srv.id) },
                                        enabled = !isSyncing,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Sync,
                                            contentDescription = s.hostSyncNow,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRemoveServer(srv.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = s.hostDisconnect,
                                            tint = MaterialTheme.colorScheme.error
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

    if (showQrScanner) {
        QrScannerDialog(
            onQrScanned = { rawQr ->
                showQrScanner = false
                onConnectQrPayload(rawQr) { ok, err ->
                    if (ok) {
                        localError = null
                    } else {
                        localError = err
                    }
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }
}
