package com.example.ui.channels

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DiscoveredTunerDevice
import com.example.data.model.HostUsbCoaxTunerDevice
import com.example.data.model.IptvSource
import com.example.data.model.IptvSourceType
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGold
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPurple

@Composable
fun IptvSourcesAndTunersDialog(
    sources: List<IptvSource>,
    discoveredTuners: List<DiscoveredTunerDevice>,
    isDiscoveringTuners: Boolean,
    isBusy: Boolean,
    onScanTuners: () -> Unit,
    onProbeManualTuner: (hostOrUrl: String, onDone: (DiscoveredTunerDevice?, String?) -> Unit) -> Unit,
    onAddTunerDevice: (DiscoveredTunerDevice, onDone: (Boolean, String?) -> Unit) -> Unit,
    onImportFileUri: (Uri) -> Unit,
    onImportRemoteUrl: (name: String, m3uUrl: String, xmltvUrl: String, onDone: (Boolean, String?) -> Unit) -> Unit,
    onRefreshSource: (String) -> Unit,
    onDeleteSource: (String) -> Unit,
    onDismiss: () -> Unit,
    usbCoaxTuners: List<HostUsbCoaxTunerDevice> = emptyList(),
    isScanningUsbCoax: Boolean = false,
    usbCoaxStatus: String? = null,
    onDetectUsbCoaxTuners: () -> Unit = {},
    onScanUsbCoaxToM3u: (deviceId: String, standard: String, country: String, freqMhz: String, channelName: String, onDone: (Boolean, String?) -> Unit) -> Unit = { _, _, _, _, _, cb -> cb(false, null) }
) {
    var sourceNameInput by remember { mutableStateOf("") }
    var m3uUrlInput by remember { mutableStateOf("") }
    var xmltvUrlInput by remember { mutableStateOf("") }
    var manualTunerIp by remember { mutableStateOf("") }
    var selectedUsbDeviceId by remember { mutableStateOf("") }
    var selectedUsbStandard by remember { mutableStateOf("ATSC") }
    var usbCountryInput by remember { mutableStateOf("US") }
    var usbFreqInput by remember { mutableStateOf("") }
    var usbChannelNameInput by remember { mutableStateOf("") }
    var feedbackError by remember { mutableStateOf<String?>(null) }

    val m3uFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            feedbackError = null
            onImportFileUri(uri)
        }
    }

    val xmlFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            feedbackError = null
            onImportFileUri(uri)
        }
    }

    LaunchedEffect(Unit) {
        onScanTuners()
        onDetectUsbCoaxTuners()
    }

    LaunchedEffect(usbCoaxTuners) {
        if (usbCoaxTuners.isNotEmpty() && usbCoaxTuners.none { it.id == selectedUsbDeviceId }) {
            selectedUsbDeviceId = usbCoaxTuners.first().id
            if (usbCoaxTuners.first().defaultStandard.isNotBlank()) {
                selectedUsbStandard = usbCoaxTuners.first().defaultStandard
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 720.dp)
                .testTag("iptv_sources_tuners_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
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
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(NeonCyan.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LiveTv,
                                contentDescription = null,
                                tint = NeonCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "IPTV, M3U8, XML & Tuners",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Import .m3u/.xml files or auto-find HDHomeRun",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("iptv_sources_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close IPTV sources",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!feedbackError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFEF4444).copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = feedbackError.orEmpty(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFCA5A5),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // 1. Automatic HDHomeRun & Network Tuner Discovery
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Router,
                                    contentDescription = null,
                                    tint = NeonGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = "HDHomeRun & Network Tuners",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Auto-discovers SiliconDust HDHomeRun on Wi-Fi/LAN",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    feedbackError = null
                                    onScanTuners()
                                },
                                enabled = !isDiscoveringTuners,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("hdhr_scan_network_btn")
                            ) {
                                if (isDiscoveringTuners) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Scanning", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Find", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (discoveredTuners.isEmpty()) {
                            Text(
                                text = if (isDiscoveringTuners) {
                                    "Broadcasting HDHomeRun UDP (65001) & UPnP discovery on your local network..."
                                } else {
                                    "No HDHomeRun tuners detected automatically yet. Make sure your tuner is powered on the same Wi-Fi, or enter its IP below."
                                },
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            discoveredTuners.forEach { device ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("discovered_tuner_${device.deviceId}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = device.friendlyName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${device.modelNumber} • ${device.tunerCount} Tuners • ${device.ipAddress.ifBlank { device.baseUrl }}",
                                                fontSize = 11.sp,
                                                color = NeonGreen,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Found via ${device.discoveryMethod}",
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(
                                            onClick = {
                                                feedbackError = null
                                                onAddTunerDevice(device) { _, err ->
                                                    if (!err.isNullOrBlank()) feedbackError = err
                                                }
                                            },
                                            enabled = !isBusy,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = NeonGreen,
                                                contentColor = Color(0xFF04120C)
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("add_tuner_btn_${device.deviceId}")
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Import", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                        }
                                    }
                                }
                            }
                        }

                        // Direct HDHomeRun IP fallback
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = manualTunerIp,
                                onValueChange = { manualTunerIp = it },
                                label = { Text("Tuner IP / Host (optional)") },
                                placeholder = { Text("192.168.1.50 or hdhomerun.local") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("hdhr_manual_ip_input")
                            )
                            OutlinedButton(
                                onClick = {
                                    feedbackError = null
                                    if (manualTunerIp.isBlank()) {
                                        feedbackError = "Enter an HDHomeRun IP address or hostname"
                                        return@OutlinedButton
                                    }
                                    onProbeManualTuner(manualTunerIp.trim()) { dev, err ->
                                        if (dev != null) {
                                            manualTunerIp = ""
                                        } else {
                                            feedbackError = err
                                        }
                                    }
                                },
                                enabled = !isDiscoveringTuners,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("hdhr_probe_ip_btn")
                            ) {
                                Text("Probe", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // 1b. USB Coaxial Antenna -> .M3U (Connected Linux / Windows PC Host)
                val usbAccent = Color(0xFF38BDF8)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, usbAccent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("usb_coax_card")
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
                                    text = "USB Coax Antenna → .M3U",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Scan antenna RF static on Linux or Windows host into an .m3u channel list",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    feedbackError = null
                                    onDetectUsbCoaxTuners()
                                },
                                enabled = !isScanningUsbCoax,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("usb_coax_detect_btn")
                            ) {
                                Text(
                                    text = if (isScanningUsbCoax) "Working..." else "Detect USB",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (usbCoaxTuners.isNotEmpty()) {
                            usbCoaxTuners.forEach { dev ->
                                val isSel = dev.id == selectedUsbDeviceId
                                Surface(
                                    onClick = {
                                        selectedUsbDeviceId = dev.id
                                        if (dev.defaultStandard.isNotBlank()) {
                                            selectedUsbStandard = dev.defaultStandard
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSel) usbAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSel) usbAccent else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("usb_coax_device_${dev.id}")
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                        Text(
                                            text = dev.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                dev.kind.takeIf { it.isNotBlank() },
                                                dev.driver.takeIf { it.isNotBlank() },
                                                dev.deviceNode.takeIf { it.isNotBlank() }
                                            ).joinToString(" • "),
                                            fontSize = 10.sp,
                                            color = usbAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        val stdChoices = listOf("ATSC", "QAM", "DVBT", "ANALOG_RF", "FM_RADIO")
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            stdChoices.forEach { std ->
                                val active = selectedUsbStandard == std
                                Surface(
                                    onClick = { selectedUsbStandard = std },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (active) usbAccent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (active) usbAccent else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("usb_coax_std_$std")
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
                                        Text(
                                            text = when (std) {
                                                "ANALOG_RF" -> "Analog"
                                                "FM_RADIO" -> "FM"
                                                else -> std
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = if (active) usbAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        if (selectedUsbStandard == "ANALOG_RF" || selectedUsbStandard == "FM_RADIO") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = usbFreqInput,
                                    onValueChange = { usbFreqInput = it },
                                    label = { Text(if (selectedUsbStandard == "FM_RADIO") "Freq (MHz)" else "RF Ch / Freq") },
                                    placeholder = { Text(if (selectedUsbStandard == "FM_RADIO") "101.1M" else "CH 3") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = usbChannelNameInput,
                                    onValueChange = { usbChannelNameInput = it },
                                    label = { Text("Channel Name") },
                                    placeholder = { Text("USB Coax TV") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.3f)
                                )
                            }
                        }

                        if (!usbCoaxStatus.isNullOrBlank()) {
                            Text(
                                text = usbCoaxStatus,
                                fontSize = 11.sp,
                                color = usbAccent
                            )
                        }

                        Button(
                            onClick = {
                                feedbackError = null
                                onScanUsbCoaxToM3u(
                                    selectedUsbDeviceId,
                                    selectedUsbStandard,
                                    usbCountryInput.ifBlank { "US" },
                                    usbFreqInput.trim(),
                                    usbChannelNameInput.trim()
                                ) { _, err ->
                                    if (!err.isNullOrBlank()) feedbackError = err
                                }
                            },
                            enabled = !isScanningUsbCoax && !isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = usbAccent,
                                contentColor = Color(0xFF041421)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("usb_coax_scan_btn")
                        ) {
                            if (isScanningUsbCoax) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF041421),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Scanning Coax Static...", fontWeight = FontWeight.ExtraBold)
                            } else {
                                Icon(Icons.Default.Router, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan Antenna Static → .M3U & Import", fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                // 2. Import Local .m3u / .m3u8 or .xml File (Zero-Permission Android SAF)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Add Channels from .m3u or .xml File",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pick a local .m3u / .m3u8 channel playlist or an .xml XMLTV EPG / channel lineup file from your device.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    m3uFilePicker.launch(
                                        arrayOf(
                                            "audio/x-mpegurl",
                                            "application/vnd.apple.mpegurl",
                                            "application/x-mpegurl",
                                            "text/plain",
                                            "*/*"
                                        )
                                    )
                                },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("iptv_pick_m3u_file_btn")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(".M3U / .M3U8", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    xmlFilePicker.launch(
                                        arrayOf("text/xml", "application/xml", "text/plain", "*/*")
                                    )
                                },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("iptv_pick_xml_file_btn")
                            ) {
                                Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(".XML Guide", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }

                // 3. Import Remote M3U8 / XMLTV URL
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Or Add M3U8 / XMLTV URL",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = sourceNameInput,
                            onValueChange = { sourceNameInput = it },
                            label = { Text("Playlist Name (optional)") },
                            placeholder = { Text("My IPTV Channels") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("iptv_source_name_input")
                        )
                        OutlinedTextField(
                            value = m3uUrlInput,
                            onValueChange = { m3uUrlInput = it },
                            label = { Text("M3U / M3U8 Playlist URL") },
                            placeholder = { Text("https://example.com/playlist.m3u8") },
                            leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("iptv_m3u_url_input")
                        )
                        OutlinedTextField(
                            value = xmltvUrlInput,
                            onValueChange = { xmltvUrlInput = it },
                            label = { Text("XMLTV Guide URL (.xml, optional)") },
                            placeholder = { Text("https://example.com/epg.xml") },
                            leadingIcon = { Icon(Icons.Default.Code, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("iptv_xml_url_input")
                        )
                        Button(
                            onClick = {
                                feedbackError = null
                                onImportRemoteUrl(
                                    sourceNameInput.trim(),
                                    m3uUrlInput.trim(),
                                    xmltvUrlInput.trim()
                                ) { ok, err ->
                                    if (ok) {
                                        sourceNameInput = ""
                                        m3uUrlInput = ""
                                        xmltvUrlInput = ""
                                    } else {
                                        feedbackError = err
                                    }
                                }
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("iptv_import_url_btn")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Importing...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add IPTV / XML Source", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // 4. Existing Sources List
                if (sources.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text(
                        text = "Active IPTV & Tuner Sources (${sources.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    sources.forEach { src ->
                        val badgeColor = when (src.sourceType) {
                            IptvSourceType.HDHOMERUN -> NeonGreen
                            IptvSourceType.USB_COAX -> Color(0xFF38BDF8)
                            IptvSourceType.XMLTV_FILE, IptvSourceType.XMLTV_URL -> NeonGold
                            else -> NeonCyan
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("iptv_source_row_${src.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = src.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = badgeColor.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = src.sourceType.label,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = badgeColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    val summary = buildList {
                                        if (src.channelCount > 0) add("${src.channelCount} channels")
                                        if (src.epgProgramCount > 0) add("${src.epgProgramCount} EPG shows")
                                        if (src.tunerCount > 0) add("${src.tunerCount} tuners")
                                    }.joinToString(" • ").ifBlank { src.baseUrl.ifBlank { src.m3uUriOrUrl } }
                                    Text(
                                        text = summary,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onRefreshSource(src.id) },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("iptv_source_refresh_${src.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Refresh source",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteSource(src.id) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("iptv_source_delete_${src.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Remove source",
                                        tint = Color(0xFFFCA5A5)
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
