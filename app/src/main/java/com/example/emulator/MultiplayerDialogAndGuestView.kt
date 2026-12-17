package com.example.emulator

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.HostServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun EmulatorMultiplayerDialog(
    gameTitle: String,
    system: RomSystem,
    server: HostServerConfig?,
    connectedPhonePlayers: List<ConnectedPhoneClient>,
    qrTargetPlayer: Int,
    qrControllerUrl: String,
    qrBitmap: ImageBitmap?,
    controllerSlots: List<ControllerSlotInfo>,
    enableP2Keyboard: Boolean,
    netplayHostSession: NetplayHostSession?,
    netplayGuestName: String,
    netplayHasGuest: Boolean,
    isCreatingNetplayRoom: Boolean,
    netplayError: String?,
    onSelectQrTargetPlayer: (Int) -> Unit,
    onSwapControllers: () -> Unit,
    onAssignController: (deviceId: Int, playerIndex: Int) -> Unit,
    onToggleP2Keyboard: (Boolean) -> Unit,
    onStartHostNetplayRoom: () -> Unit,
    onStopHostNetplayRoom: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var copiedNote by remember { mutableStateOf(false) }

    LaunchedEffect(copiedNote) {
        if (copiedNote) {
            delay(1800L)
            copiedNote = false
        }
    }

    val p1Phones = connectedPhonePlayers.count { it.playerIndex == 0 }
    val p2Phones = connectedPhonePlayers.count { it.playerIndex == 1 }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0F172A),
            border = BorderStroke(1.2.dp, Color(0x66C084FC)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 18.dp)
                .testTag("emu_multiplayer_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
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
                        Icon(Icons.Default.Groups, contentDescription = null, tint = Color(0xFFC084FC))
                        Column {
                            Text(
                                text = "2-Player ${system.label} Multiplayer",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = gameTitle,
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("emu_mp_close_button")) {
                        Icon(Icons.Default.Close, contentDescription = "Close 2-Player menu", tint = Color(0xFF94A3B8))
                    }
                }

                // Mode Tabs: QR Phone P2 | Online/Tailscale Room | Local Gamepads
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MpTabChip(
                        label = "QR Phone P2",
                        icon = Icons.Default.QrCode2,
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f).testTag("mp_tab_qr")
                    )
                    MpTabChip(
                        label = "Online Room",
                        icon = Icons.Default.Public,
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f).testTag("mp_tab_netplay")
                    )
                    MpTabChip(
                        label = "Gamepads",
                        icon = Icons.Default.Gamepad,
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        modifier = Modifier.weight(1f).testTag("mp_tab_pads")
                    )
                }

                when (selectedTab) {
                    0 -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF16213A),
                            border = BorderStroke(1.dp, Color(0x4438BDF8)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Text(
                                    text = "Scan on Friend's Phone (Same Wi-Fi · No App Needed)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF00E5FF),
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Friend scans this QR code to control Player ${qrTargetPlayer + 1}. They can also tap 'Screen' on their phone to mirror the game!",
                                    fontSize = 11.sp,
                                    color = Color(0xFFCBD5E1),
                                    textAlign = TextAlign.Center,
                                    lineHeight = 15.sp
                                )

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { onSelectQrTargetPlayer(1) },
                                        border = BorderStroke(
                                            1.2.dp,
                                            if (qrTargetPlayer == 1) Color(0xFFC084FC) else Color(0x4464748B)
                                        ),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (qrTargetPlayer == 1) Color(0x33C084FC) else Color.Transparent
                                        ),
                                        modifier = Modifier.height(48.dp).testTag("mp_qr_slot_p2")
                                    ) {
                                        Text(
                                            text = "QR for Player 2",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (qrTargetPlayer == 1) Color(0xFFE9D5FF) else Color(0xFFCBD5E1)
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onSelectQrTargetPlayer(0) },
                                        border = BorderStroke(
                                            1.2.dp,
                                            if (qrTargetPlayer == 0) Color(0xFF00E5FF) else Color(0x4464748B)
                                        ),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (qrTargetPlayer == 0) Color(0x3300E5FF) else Color.Transparent
                                        ),
                                        modifier = Modifier.height(48.dp).testTag("mp_qr_slot_p1")
                                    ) {
                                        Text(
                                            text = "QR for Player 1",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (qrTargetPlayer == 0) Color(0xFF00E5FF) else Color(0xFFCBD5E1)
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color.White,
                                    modifier = Modifier
                                        .sizeIn(maxWidth = 180.dp, maxHeight = 180.dp)
                                        .aspectRatio(1f)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxSize().padding(8.dp)
                                    ) {
                                        if (qrBitmap != null) {
                                            Image(
                                                bitmap = qrBitmap,
                                                contentDescription = "QR code for Player ${qrTargetPlayer + 1} phone controller",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            CircularProgressIndicator(
                                                color = Color(0xFF0F172A),
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    PlayerStatusBadge(
                                        label = "P1 Phone",
                                        active = p1Phones > 0,
                                        accent = Color(0xFF00E5FF),
                                        detail = if (p1Phones > 0) "Connected ($p1Phones)" else "Local / Touch",
                                        modifier = Modifier.weight(1f)
                                    )
                                    PlayerStatusBadge(
                                        label = "P2 Phone",
                                        active = p2Phones > 0,
                                        accent = Color(0xFFC084FC),
                                        detail = if (p2Phones > 0) "Connected ($p2Phones)" else "Scan QR to join",
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                if (qrControllerUrl.isNotBlank()) {
                                    Text(
                                        text = qrControllerUrl,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF94A3B8),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF16213A),
                            border = BorderStroke(
                                1.dp,
                                if (netplayHostSession != null) Color(0x8800FF87) else Color(0x44C084FC)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Text(
                                    text = "Cross-Device 2P Room (Wi-Fi & Tailscale)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Host this ${system.label} game through your LootStream server so Player 2 can join from another Android phone, tablet, or PC browser anywhere on your Wi-Fi or Tailscale network.",
                                    fontSize = 11.sp,
                                    color = Color(0xFFCBD5E1),
                                    textAlign = TextAlign.Center,
                                    lineHeight = 15.sp
                                )

                                if (server == null) {
                                    Text(
                                        text = "Connect to a LootStream Linux or Windows Host server to create an Online/Tailscale 2P room. You can still use QR Phone P2 or 2 Bluetooth controllers offline!",
                                        fontSize = 11.sp,
                                        color = Color(0xFFFBBF24),
                                        textAlign = TextAlign.Center
                                    )
                                } else if (netplayHostSession == null) {
                                    if (!netplayError.isNullOrBlank()) {
                                        Text(
                                            text = netplayError,
                                            fontSize = 11.sp,
                                            color = Color(0xFFF87171),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    Button(
                                        onClick = onStartHostNetplayRoom,
                                        enabled = !isCreatingNetplayRoom,
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("mp_host_room_button")
                                    ) {
                                        if (isCreatingNetplayRoom) {
                                            CircularProgressIndicator(
                                                color = Color(0xFF1A062E),
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = "Host 2-Player Room",
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF1A062E)
                                        )
                                    }
                                } else {
                                    val codeFormatted = netplayHostSession.room.roomCode.let {
                                        if (it.length == 6) "${it.substring(0, 3)}-${it.substring(3)}" else it
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color(0xFF090F1E),
                                        border = BorderStroke(1.5.dp, Color(0xFF00E5FF)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(14.dp)
                                        ) {
                                            Text(
                                                text = "ROOM CODE",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF94A3B8),
                                                letterSpacing = 1.2.sp
                                            )
                                            Text(
                                                text = codeFormatted,
                                                fontSize = 28.sp,
                                                fontWeight = FontWeight.Black,
                                                fontFamily = FontFamily.Monospace,
                                                color = Color(0xFF00E5FF),
                                                letterSpacing = 3.sp,
                                                modifier = Modifier.testTag("mp_active_room_code")
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(if (netplayHasGuest) Color(0xFF00FF87) else Color(0xFFF59E0B))
                                                )
                                                Text(
                                                    text = if (netplayHasGuest) {
                                                        "Player 2 Joined: ${netplayGuestName.ifBlank { "Player 2" }}"
                                                    } else {
                                                        "Waiting for Player 2 to join..."
                                                    },
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (netplayHasGuest) Color(0xFF00FF87) else Color(0xFFFBBF24)
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(
                                                    ClipData.newPlainText("LootStream 2P Room", netplayHostSession.room.roomCode)
                                                )
                                                copiedNote = true
                                            },
                                            modifier = Modifier.weight(1f).height(48.dp).testTag("mp_copy_code_button")
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (copiedNote) "Copied!" else "Copy Code", fontSize = 12.sp)
                                        }
                                        Button(
                                            onClick = onStopHostNetplayRoom,
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                                            modifier = Modifier.weight(1f).height(48.dp).testTag("mp_stop_room_button")
                                        ) {
                                            Text("Close Room", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF16213A),
                            border = BorderStroke(1.dp, Color(0x4438BDF8)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Text(
                                    text = "Bluetooth / USB Dual Controllers",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                                if (controllerSlots.isEmpty()) {
                                    Text(
                                        text = "Connect 2 Bluetooth or USB controllers (Xbox, PlayStation, 8BitDo, Switch Pro). Controller #1 auto-assigns to Player 1 and Controller #2 auto-assigns to Player 2.",
                                        fontSize = 11.sp,
                                        color = Color(0xFFCBD5E1),
                                        lineHeight = 15.sp
                                    )
                                } else {
                                    for (slot in controllerSlots) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF0B1220))
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = slot.name,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                OutlinedButton(
                                                    onClick = { onAssignController(slot.deviceId, 0) },
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (slot.playerIndex == 0) Color(0xFF00E5FF) else Color(0x4464748B)
                                                    ),
                                                    modifier = Modifier.height(48.dp)
                                                ) {
                                                    Text(
                                                        "P1",
                                                        fontWeight = FontWeight.Black,
                                                        color = if (slot.playerIndex == 0) Color(0xFF00E5FF) else Color(0xFF94A3B8)
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = { onAssignController(slot.deviceId, 1) },
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (slot.playerIndex == 1) Color(0xFFC084FC) else Color(0x4464748B)
                                                    ),
                                                    modifier = Modifier.height(48.dp)
                                                ) {
                                                    Text(
                                                        "P2",
                                                        fontWeight = FontWeight.Black,
                                                        color = if (slot.playerIndex == 1) Color(0xFFC084FC) else Color(0xFF94A3B8)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onSwapControllers,
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("mp_swap_controllers_button")
                                    ) {
                                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Swap P1 / P2 Controllers", fontWeight = FontWeight.Bold)
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF0B1220))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = "Split Keyboard Player 2",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "P2 uses I/J/K/L + O/U/P/Y + N(Select)/M(Start)",
                                            fontSize = 10.sp,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                    Switch(
                                        checked = enableP2Keyboard,
                                        onCheckedChange = onToggleP2Keyboard,
                                        modifier = Modifier.testTag("mp_p2_keyboard_switch")
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Back to Game", fontWeight = FontWeight.ExtraBold, color = Color(0xFF04101C))
                }
            }
        }
    }
}

@Composable
private fun MpTabChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) Color(0x33C084FC) else Color(0xFF16213A),
        border = BorderStroke(1.dp, if (selected) Color(0xFFC084FC) else Color(0x33475569)),
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color(0xFFE9D5FF) else Color(0xFF94A3B8),
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) Color.White else Color(0xFFCBD5E1),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlayerStatusBadge(
    label: String,
    active: Boolean,
    accent: Color,
    detail: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) accent.copy(alpha = 0.16f) else Color(0xFF0B1220),
        border = BorderStroke(1.dp, if (active) accent else Color(0x33475569)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Black, color = accent)
            Text(
                text = detail,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) Color.White else Color(0xFF94A3B8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun JoinNetplayRoomDialog(
    server: HostServerConfig?,
    onJoined: (NetplayGuestSession) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var roomCodeInput by remember { mutableStateOf("") }
    var guestNameInput by remember {
        mutableStateOf("${Build.MODEL}".trim().ifBlank { "Player 2" })
    }
    var rooms by remember { mutableStateOf<List<NetplayRoomInfo>>(emptyList()) }
    var isLoadingRooms by remember { mutableStateOf(false) }
    var isJoining by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun refreshRooms() {
        val srv = server ?: return
        scope.launch {
            isLoadingRooms = true
            errorMsg = null
            NetplayHostClient.listRooms(context, srv)
                .onSuccess { rooms = it }
                .onFailure { errorMsg = it.message ?: "Could not check open rooms" }
            isLoadingRooms = false
        }
    }

    LaunchedEffect(server?.id) {
        refreshRooms()
    }

    fun attemptJoin(code: String) {
        val srv = server ?: return
        val clean = code.filter { it.isLetterOrDigit() }.uppercase()
        if (clean.length < 4) {
            errorMsg = "Enter the 6-character Room Code from Player 1."
            return
        }
        scope.launch {
            isJoining = true
            errorMsg = null
            NetplayHostClient.joinRoom(context, srv, clean, guestNameInput)
                .onSuccess { session ->
                    onJoined(session)
                }
                .onFailure { err ->
                    errorMsg = err.message ?: "Failed to join room"
                }
            isJoining = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0F172A),
            border = BorderStroke(1.2.dp, Color(0x66C084FC)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 20.dp)
                .testTag("join_netplay_room_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Groups, contentDescription = null, tint = Color(0xFFC084FC))
                        Text(
                            text = "Join 2-Player NES / SNES",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = Color.White
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                    }
                }

                if (server == null) {
                    Text(
                        text = "Connect to a LootStream Linux or Windows Host server first to join an active 2-Player room over Wi-Fi or Tailscale.",
                        fontSize = 12.sp,
                        color = Color(0xFFFBBF24)
                    )
                } else {
                    OutlinedTextField(
                        value = roomCodeInput,
                        onValueChange = { roomCodeInput = it.uppercase().take(8) },
                        label = { Text("6-Character Room Code (e.g. K7M4Q2)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFC084FC),
                            unfocusedBorderColor = Color(0xFF334155),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("join_room_code_input")
                    )

                    OutlinedTextField(
                        value = guestNameInput,
                        onValueChange = { guestNameInput = it.take(32) },
                        label = { Text("Your Player 2 Name") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF00E5FF),
                            unfocusedBorderColor = Color(0xFF334155),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("join_player_name_input")
                    )

                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg.orEmpty(), fontSize = 12.sp, color = Color(0xFFF87171))
                    }

                    Button(
                        onClick = { attemptJoin(roomCodeInput) },
                        enabled = !isJoining && roomCodeInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC)),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("join_room_submit_button")
                    ) {
                        if (isJoining) {
                            CircularProgressIndicator(
                                color = Color(0xFF1A062E),
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Join as Player 2", fontWeight = FontWeight.ExtraBold, color = Color(0xFF1A062E))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Open Rooms on ${server.name}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFCBD5E1)
                        )
                        IconButton(onClick = { refreshRooms() }, modifier = Modifier.testTag("refresh_netplay_rooms_button")) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh rooms", tint = Color(0xFF00E5FF))
                        }
                    }

                    if (isLoadingRooms) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            CircularProgressIndicator(color = Color(0xFF00E5FF), modifier = Modifier.size(24.dp))
                        }
                    } else if (rooms.isEmpty()) {
                        Text(
                            text = "No open 2-Player rooms right now. Ask Player 1 to launch an NES or SNES game and tap the 2P button to host a room.",
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8)
                        )
                    } else {
                        for (room in rooms) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF16213A),
                                border = BorderStroke(1.dp, Color(0x5500E5FF)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { attemptJoin(room.roomCode) }
                                    .testTag("netplay_room_card_${room.roomCode}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (room.system == "snes") Color(0xFF6D28D9) else Color(0xFFDC2626)
                                            ) {
                                                Text(
                                                    text = room.system.uppercase(),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                text = room.title,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = "Code ${room.roomCode} • Host: ${room.hostName} • ${room.playerCount}/2 Players",
                                            fontSize = 11.sp,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                    Text(
                                        text = "JOIN",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFF00E5FF),
                                        modifier = Modifier.padding(start = 10.dp)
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

@Composable
fun NetplayGuestOverlay(
    session: NetplayGuestSession,
    server: HostServerConfig,
    hapticsEnabled: Boolean,
    touchOpacity: Float,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val system = remember(session.room.system) { RomSystem.fromString(session.room.system) }
    var latestFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    var lastFrameSeq by remember { mutableLongStateOf(0L) }
    var hostAlive by remember { mutableStateOf(true) }
    var showTouchControls by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("Connected as Player 2") }
    val connectedControllers by ControllerInputDispatcher.connectedControllers.collectAsState()

    fun handleExit() {
        scope.launch {
            NetplayHostClient.leaveRoom(
                context = context,
                server = server,
                baseUrl = session.baseUrl,
                roomCode = session.room.roomCode,
                roomToken = session.guestToken
            )
            onClose()
        }
    }

    BackHandler { handleExit() }

    fun dispatchGuestButton(button: EmuButton, pressed: Boolean) {
        scope.launch {
            NetplayHostClient.sendGuestInputs(
                context = context,
                server = server,
                session = session,
                events = listOf(button.retroId to pressed)
            )
        }
    }

    // Route connected Bluetooth/USB controller or keyboard directly as Player 2
    DisposableEffect(session.room.roomCode) {
        ControllerInputDispatcher.startMonitoring(context)
        val target = object : ControllerInputDispatcher.Target {
            override fun onEmulatorButtonState(button: EmuButton, pressed: Boolean, playerIndex: Int) {
                dispatchGuestButton(button, pressed)
            }

            override fun onCaptureKeyBind(keyCode: Int): Boolean = false
        }
        ControllerInputDispatcher.attachTarget(target)
        onDispose {
            ControllerInputDispatcher.detachTarget(target)
        }
    }

    // Stream live NES/SNES frames from Player 1 via the LootStream host
    LaunchedEffect(session.room.roomCode, session.guestToken) {
        var seq = 0L
        var emptyTicks = 0
        while (isActive) {
            val res = NetplayHostClient.fetchFrame(context, server, session, seq)
            if (res.statusCode == 200 && res.jpegBytes != null && res.jpegBytes.isNotEmpty()) {
                seq = res.frameSeq
                lastFrameSeq = seq
                emptyTicks = 0
                val bmp = withContext(Dispatchers.Default) {
                    runCatching {
                        BitmapFactory.decodeByteArray(res.jpegBytes, 0, res.jpegBytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
                if (bmp != null) {
                    latestFrame = bmp
                    statusText = "Live 2P Stream • Room ${session.room.roomCode}"
                }
                delay(45L)
            } else if (res.statusCode == 404) {
                hostAlive = false
                statusText = "Host closed the 2P room"
                break
            } else {
                emptyTicks++
                delay(if (emptyTicks > 10) 140L else 60L)
            }
        }
    }

    // Periodic heartbeat so host knows Player 2 is still connected
    LaunchedEffect(session.room.roomCode, session.guestToken) {
        while (isActive && hostAlive) {
            delay(3500L)
            val poll = NetplayHostClient.pollRoom(
                context = context,
                server = server,
                baseUrl = session.baseUrl,
                roomCode = session.room.roomCode,
                roomToken = session.guestToken,
                sinceInputSeq = 0L
            )
            if (poll != null && !poll.hostAlive) {
                hostAlive = false
                statusText = "Player 1 ended the game"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050811))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("netplay_guest_overlay")
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize()
        ) {
            // Top HUD
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xDD0B1120))
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                IconButton(onClick = { handleExit() }, modifier = Modifier.testTag("netplay_guest_exit_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Leave 2P Room", tint = Color.White)
                }
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = Color(0xFF9333EA)
                ) {
                    Text(
                        text = "P2",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = if (system == RomSystem.NES) Color(0xFFDC2626) else Color(0xFF6D28D9)
                ) {
                    Text(
                        text = system.label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = session.room.title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (connectedControllers.isNotEmpty()) {
                            "$statusText • ${connectedControllers.first()}"
                        } else statusText,
                        fontSize = 10.sp,
                        color = if (hostAlive) Color(0xFF00FF87) else Color(0xFFF87171),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { showTouchControls = !showTouchControls }) {
                    Icon(
                        if (showTouchControls) Icons.Default.TouchApp else Icons.Default.Gamepad,
                        contentDescription = "Toggle on-screen controls",
                        tint = if (showTouchControls) Color(0xFF00E5FF) else Color(0xFF94A3B8)
                    )
                }
            }

            // Live streamed NES/SNES viewport
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (showTouchControls) 0.48f else 1f)
                    .background(Color.Black)
                    .padding(4.dp)
            ) {
                val frame = latestFrame
                if (frame != null) {
                    Image(
                        bitmap = frame,
                        contentDescription = "Live 2-Player game screen",
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(color = Color(0xFFC084FC), modifier = Modifier.size(30.dp))
                        Text(
                            text = if (hostAlive) "Syncing live video from ${session.room.hostName}..." else "Room ended by host",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            // Player 2 Virtual Gamepad Deck
            if (showTouchControls) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.52f)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    VirtualGamepadDeck(
                        system = system,
                        compactLandscape = false,
                        opacity = touchOpacity,
                        hapticsEnabled = hapticsEnabled,
                        onButtonStateChange = ::dispatchGuestButton
                    )
                }
            }
        }
    }
}
