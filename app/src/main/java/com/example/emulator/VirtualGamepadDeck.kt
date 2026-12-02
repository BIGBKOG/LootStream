package com.example.emulator

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs

@Composable
fun VirtualGamepadDeck(
    system: RomSystem,
    compactLandscape: Boolean,
    opacity: Float,
    hapticsEnabled: Boolean,
    onButtonStateChange: (EmuButton, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val dpadSize = if (compactLandscape) 144.dp else 164.dp
    val facePadSize = if (compactLandscape) 156.dp else 174.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(opacity),
        verticalArrangement = if (compactLandscape) Arrangement.SpaceBetween else Arrangement.spacedBy(14.dp)
    ) {
        if (system == RomSystem.SNES) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            ) {
                VirtualPillHoldButton(
                    label = "L",
                    button = EmuButton.L,
                    hapticsEnabled = hapticsEnabled,
                    onButtonStateChange = onButtonStateChange,
                    modifier = Modifier
                        .width(if (compactLandscape) 94.dp else 112.dp)
                        .height(42.dp)
                        .testTag("emu_btn_l")
                )
                VirtualPillHoldButton(
                    label = "R",
                    button = EmuButton.R,
                    hapticsEnabled = hapticsEnabled,
                    onButtonStateChange = onButtonStateChange,
                    modifier = Modifier
                        .width(if (compactLandscape) 94.dp else 112.dp)
                        .height(42.dp)
                        .testTag("emu_btn_r")
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            VirtualSlidingDpad(
                size = dpadSize,
                hapticsEnabled = hapticsEnabled,
                onButtonStateChange = onButtonStateChange
            )

            if (!compactLandscape) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.padding(top = 74.dp)
                ) {
                    VirtualPillHoldButton(
                        label = "SELECT",
                        button = EmuButton.SELECT,
                        hapticsEnabled = hapticsEnabled,
                        onButtonStateChange = onButtonStateChange,
                        modifier = Modifier
                            .height(34.dp)
                            .width(66.dp)
                            .testTag("emu_btn_select")
                    )
                    VirtualPillHoldButton(
                        label = "START",
                        button = EmuButton.START,
                        hapticsEnabled = hapticsEnabled,
                        onButtonStateChange = onButtonStateChange,
                        modifier = Modifier
                            .height(34.dp)
                            .width(66.dp)
                            .testTag("emu_btn_start")
                    )
                }
            }

            VirtualFaceButtonsPad(
                system = system,
                size = facePadSize,
                hapticsEnabled = hapticsEnabled,
                onButtonStateChange = onButtonStateChange
            )
        }

        if (compactLandscape) {
            Row(
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                VirtualPillHoldButton(
                    label = "SELECT",
                    button = EmuButton.SELECT,
                    hapticsEnabled = hapticsEnabled,
                    onButtonStateChange = onButtonStateChange,
                    modifier = Modifier
                        .height(32.dp)
                        .width(74.dp)
                        .testTag("emu_btn_select")
                )
                Spacer(modifier = Modifier.width(16.dp))
                VirtualPillHoldButton(
                    label = "START",
                    button = EmuButton.START,
                    hapticsEnabled = hapticsEnabled,
                    onButtonStateChange = onButtonStateChange,
                    modifier = Modifier
                        .height(32.dp)
                        .width(74.dp)
                        .testTag("emu_btn_start")
                )
            }
        }
    }
}

@Composable
private fun VirtualSlidingDpad(
    size: Dp,
    hapticsEnabled: Boolean,
    onButtonStateChange: (EmuButton, Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val latestCallback by rememberUpdatedState(onButtonStateChange)
    val latestHaptics by rememberUpdatedState(hapticsEnabled)
    val pressedState = remember {
        mutableStateMapOf(
            EmuButton.UP to false,
            EmuButton.DOWN to false,
            EmuButton.LEFT to false,
            EmuButton.RIGHT to false
        )
    }

    fun applyDirs(active: Set<EmuButton>) {
        var anyChangedToPressed = false
        for (dir in listOf(EmuButton.UP, EmuButton.DOWN, EmuButton.LEFT, EmuButton.RIGHT)) {
            val now = dir in active
            val prev = pressedState[dir] == true
            if (now != prev) {
                pressedState[dir] = now
                latestCallback(dir, now)
                if (now) anyChangedToPressed = true
            }
        }
        if (anyChangedToPressed && latestHaptics) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0x660F172A))
            .border(1.5.dp, Color(0x5538BDF8), CircleShape)
            .testTag("emu_virtual_dpad")
            .pointerInput(Unit) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        val w = this.size.width.toFloat().coerceAtLeast(1f)
                        val h = this.size.height.toFloat().coerceAtLeast(1f)
                        val cx = w / 2f
                        val cy = h / 2f
                        val deadzone = minOf(w, h) * 0.13f

                        val activeDirs = mutableSetOf<EmuButton>()
                        for (change in event.changes) {
                            if (change.pressed) {
                                change.consume()
                                val dx = change.position.x - cx
                                val dy = change.position.y - cy
                                if (dx < -deadzone && abs(dx) >= abs(dy) * 0.45f) activeDirs.add(EmuButton.LEFT)
                                if (dx > deadzone && abs(dx) >= abs(dy) * 0.45f) activeDirs.add(EmuButton.RIGHT)
                                if (dy < -deadzone && abs(dy) >= abs(dx) * 0.45f) activeDirs.add(EmuButton.UP)
                                if (dy > deadzone && abs(dy) >= abs(dx) * 0.45f) activeDirs.add(EmuButton.DOWN)
                            }
                        }
                        applyDirs(activeDirs)
                        if (event.changes.none { it.pressed }) {
                            break
                        }
                    }
                }
            }
    ) {
        val upOn = pressedState[EmuButton.UP] == true
        val downOn = pressedState[EmuButton.DOWN] == true
        val leftOn = pressedState[EmuButton.LEFT] == true
        val rightOn = pressedState[EmuButton.RIGHT] == true

        Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            val armW = this.size.width * 0.34f
            val armH = this.size.height * 0.34f
            val halfW = this.size.width / 2f
            val halfH = this.size.height / 2f

            // Cross base
            drawRoundRect(
                color = Color(0xCC1E293B),
                topLeft = Offset(halfW - armW / 2f, 0f),
                size = Size(armW, this.size.height),
                cornerRadius = CornerRadius(14f, 14f)
            )
            drawRoundRect(
                color = Color(0xCC1E293B),
                topLeft = Offset(0f, halfH - armH / 2f),
                size = Size(this.size.width, armH),
                cornerRadius = CornerRadius(14f, 14f)
            )

            // Active directional highlights
            if (upOn) {
                drawRoundRect(
                    color = Color(0xFF00E5FF),
                    topLeft = Offset(halfW - armW / 2f + 4f, 4f),
                    size = Size(armW - 8f, halfH - armH * 0.35f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }
            if (downOn) {
                drawRoundRect(
                    color = Color(0xFF00E5FF),
                    topLeft = Offset(halfW - armW / 2f + 4f, halfH + armH * 0.35f - 4f),
                    size = Size(armW - 8f, halfH - armH * 0.35f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }
            if (leftOn) {
                drawRoundRect(
                    color = Color(0xFF00E5FF),
                    topLeft = Offset(4f, halfH - armH / 2f + 4f),
                    size = Size(halfW - armW * 0.35f, armH - 8f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }
            if (rightOn) {
                drawRoundRect(
                    color = Color(0xFF00E5FF),
                    topLeft = Offset(halfW + armW * 0.35f - 4f, halfH - armH / 2f + 4f),
                    size = Size(halfW - armW * 0.35f, armH - 8f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }

            // Center pivot dimple
            drawCircle(
                color = Color(0xFF0B1220),
                radius = armW * 0.3f,
                center = Offset(halfW, halfH)
            )
        }
    }
}

private data class FaceButtonLayout(
    val button: EmuButton,
    val centerFraction: Offset,
    val radiusFraction: Float,
    val baseColor: Color,
    val activeColor: Color
)

@Composable
private fun VirtualFaceButtonsPad(
    system: RomSystem,
    size: Dp,
    hapticsEnabled: Boolean,
    onButtonStateChange: (EmuButton, Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val latestCallback by rememberUpdatedState(onButtonStateChange)
    val latestHaptics by rememberUpdatedState(hapticsEnabled)

    val buttons = remember(system) {
        if (system == RomSystem.NES) {
            listOf(
                FaceButtonLayout(EmuButton.B, Offset(0.30f, 0.58f), 0.22f, Color(0xFFDC2626), Color(0xFFF87171)),
                FaceButtonLayout(EmuButton.A, Offset(0.70f, 0.42f), 0.22f, Color(0xFFDC2626), Color(0xFFF87171))
            )
        } else {
            listOf(
                FaceButtonLayout(EmuButton.X, Offset(0.50f, 0.22f), 0.17f, Color(0xFF4F46E5), Color(0xFF818CF8)),
                FaceButtonLayout(EmuButton.Y, Offset(0.22f, 0.50f), 0.17f, Color(0xFF4F46E5), Color(0xFF818CF8)),
                FaceButtonLayout(EmuButton.A, Offset(0.78f, 0.50f), 0.17f, Color(0xFF7C3AED), Color(0xFFC084FC)),
                FaceButtonLayout(EmuButton.B, Offset(0.50f, 0.78f), 0.17f, Color(0xFF7C3AED), Color(0xFFC084FC))
            )
        }
    }

    val pressedState = remember(system) { mutableStateMapOf<EmuButton, Boolean>() }
    val boxSizePx = remember { androidx.compose.runtime.mutableStateOf(Size(1f, 1f)) }

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0x550F172A))
            .border(1.dp, Color(0x44A855F7), RoundedCornerShape(28.dp))
            .onSizeChanged { s ->
                boxSizePx.value = Size(s.width.toFloat().coerceAtLeast(1f), s.height.toFloat().coerceAtLeast(1f))
            }
            .testTag("emu_virtual_face_pad")
            .pointerInput(system) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        val w = boxSizePx.value.width
                        val h = boxSizePx.value.height
                        val minDim = minOf(w, h)
                        val activeButtons = mutableSetOf<EmuButton>()

                        for (change in event.changes) {
                            if (change.pressed) {
                                change.consume()
                                for (btn in buttons) {
                                    val bx = btn.centerFraction.x * w
                                    val by = btn.centerFraction.y * h
                                    val hitR = btn.radiusFraction * minDim * 1.48f
                                    val dx = change.position.x - bx
                                    val dy = change.position.y - by
                                    if (dx * dx + dy * dy <= hitR * hitR) {
                                        activeButtons.add(btn.button)
                                    }
                                }
                            }
                        }

                        var newlyPressed = false
                        for (btn in buttons) {
                            val isNow = btn.button in activeButtons
                            val was = pressedState[btn.button] == true
                            if (isNow != was) {
                                pressedState[btn.button] = isNow
                                latestCallback(btn.button, isNow)
                                if (isNow) newlyPressed = true
                            }
                        }
                        if (newlyPressed && latestHaptics) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        if (event.changes.none { it.pressed }) {
                            break
                        }
                    }
                }
            }
    ) {
        val btnCircleSize = if (system == RomSystem.NES) size * 0.40f else size * 0.31f
        for (cfg in buttons) {
            val isPressed = pressedState[cfg.button] == true
            val alignOffsetX = (cfg.centerFraction.x - 0.5f) * size.value
            val alignOffsetY = (cfg.centerFraction.y - 0.5f) * size.value
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(
                        start = if (alignOffsetX > 0f) (alignOffsetX * 2f).dp else 0.dp,
                        end = if (alignOffsetX < 0f) (-alignOffsetX * 2f).dp else 0.dp,
                        top = if (alignOffsetY > 0f) (alignOffsetY * 2f).dp else 0.dp,
                        bottom = if (alignOffsetY < 0f) (-alignOffsetY * 2f).dp else 0.dp
                    )
                    .size(btnCircleSize)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            if (isPressed) listOf(cfg.activeColor, cfg.baseColor)
                            else listOf(cfg.baseColor, cfg.baseColor.copy(alpha = 0.78f))
                        )
                    )
                    .border(
                        width = if (isPressed) 2.5.dp else 1.5.dp,
                        color = if (isPressed) Color.White else Color.White.copy(alpha = 0.35f),
                        shape = CircleShape
                    )
            ) {
                Text(
                    text = cfg.button.shortLabel,
                    fontSize = if (system == RomSystem.NES) 18.sp else 15.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun VirtualPillHoldButton(
    label: String,
    button: EmuButton,
    hapticsEnabled: Boolean,
    onButtonStateChange: (EmuButton, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val latestCallback by rememberUpdatedState(onButtonStateChange)
    val latestHaptics by rememberUpdatedState(hapticsEnabled)
    val isPressedState = remember { androidx.compose.runtime.mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isPressedState.value) Color(0xFF00E5FF).copy(alpha = 0.42f) else Color(0xAA1E293B),
        border = BorderStroke(
            1.2.dp,
            if (isPressedState.value) Color(0xFF00E5FF) else Color(0x6694A3B8)
        ),
        modifier = modifier.pointerInput(button) {
            awaitEachGesture {
                while (true) {
                    val event = awaitPointerEvent()
                    val nowPressed = event.changes.any { it.pressed }
                    event.changes.forEach { if (it.pressed) it.consume() }
                    if (nowPressed != isPressedState.value) {
                        isPressedState.value = nowPressed
                        latestCallback(button, nowPressed)
                        if (nowPressed && latestHaptics) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    if (!nowPressed) break
                }
            }
        }
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = 0.6.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmulatorControlsConfigDialog(
    system: RomSystem,
    connectedControllers: List<String>,
    keyBinds: Map<EmuButton, Int>,
    capturingButton: EmuButton?,
    showTouchControls: Boolean,
    hapticsEnabled: Boolean,
    swapNintendoAB: Boolean,
    touchOpacity: Float,
    onStartCapture: (EmuButton?) -> Unit,
    onResetDefaultBinds: () -> Unit,
    onApplyWasdPreset: () -> Unit,
    onToggleShowTouch: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleSwapAB: (Boolean) -> Unit,
    onChangeTouchOpacity: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0F172A),
            border = BorderStroke(1.dp, Color(0x4438BDF8)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 20.dp)
                .testTag("emu_controls_dialog")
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
                        Icon(Icons.Default.Gamepad, contentDescription = null, tint = Color(0xFF00E5FF))
                        Text(
                            text = "Controllers & Key Binds",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = Color.White
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                    }
                }

                // Connected Bluetooth / USB Controllers
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF16213A),
                    border = BorderStroke(
                        1.dp,
                        if (connectedControllers.isNotEmpty()) Color(0x6600FF87) else Color(0x3364748B)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (connectedControllers.isNotEmpty()) {
                                "Bluetooth / USB Controllers Active (${connectedControllers.size})"
                            } else {
                                "Bluetooth & USB Wired Controllers Ready"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (connectedControllers.isNotEmpty()) Color(0xFF00FF87) else Color(0xFF94A3B8)
                        )
                        Text(
                            text = if (connectedControllers.isNotEmpty()) {
                                connectedControllers.joinToString(" • ")
                            } else {
                                "Connect any Xbox, PlayStation, 8BitDo, Backbone, or USB OTG gamepad — auto-detected instantly."
                            },
                            fontSize = 11.sp,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }

                // Toggles
                SettingSwitchRow(
                    title = "Show On-Screen Controller",
                    subtitle = "Display multi-touch pad over game screen",
                    checked = showTouchControls,
                    onCheckedChange = onToggleShowTouch
                )
                SettingSwitchRow(
                    title = "Swap Face A/B on Gamepad",
                    subtitle = "Nintendo diamond mapping (South=B, East=A)",
                    checked = swapNintendoAB,
                    onCheckedChange = onToggleSwapAB
                )
                SettingSwitchRow(
                    title = "Haptic Vibration on Press",
                    subtitle = "Tactile click feedback on virtual buttons",
                    checked = hapticsEnabled,
                    onCheckedChange = onToggleHaptics
                )

                Column {
                    Text(
                        text = "Touch Pad Opacity (${(touchOpacity * 100).toInt()}%)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFCBD5E1)
                    )
                    Slider(
                        value = touchOpacity,
                        onValueChange = onChangeTouchOpacity,
                        valueRange = 0.35f..1.0f
                    )
                }

                // Keyboard Bindings
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Keyboard, contentDescription = null, tint = Color(0xFFA855F7), modifier = Modifier.size(18.dp))
                    Text(
                        text = "Hardware Keyboard Binds (${system.label})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                }
                Text(
                    text = if (capturingButton != null) {
                        "Press any key on your keyboard for ${capturingButton.label}..."
                    } else {
                        "Tap any button below, then press a key on a connected USB/Bluetooth keyboard."
                    },
                    fontSize = 11.sp,
                    color = if (capturingButton != null) Color(0xFF00E5FF) else Color(0xFF94A3B8)
                )

                val visibleButtons = remember(system) {
                    EmuButton.entries.filter { system == RomSystem.SNES || !it.snesOnly }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    for (btn in visibleButtons) {
                        val isWaiting = capturingButton == btn
                        val keyLabel = if (isWaiting) "Press key..." else EmuButton.formatKeyCodeLabel(
                            keyBinds[btn] ?: btn.defaultKeyCode
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isWaiting) Color(0x3300E5FF) else Color(0xFF16213A),
                            border = BorderStroke(1.dp, if (isWaiting) Color(0xFF00E5FF) else Color(0x33475569)),
                            modifier = Modifier
                                .fillMaxWidth(0.47f)
                                .clickable { onStartCapture(if (isWaiting) null else btn) }
                                .padding(0.dp)
                                .testTag("keybind_cell_${btn.name.lowercase()}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = btn.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFCBD5E1)
                                )
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = Color(0xFF0B1220),
                                    border = BorderStroke(1.dp, Color(0x5538BDF8))
                                ) {
                                    Text(
                                        text = keyLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isWaiting) Color(0xFF00E5FF) else Color.White,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onResetDefaultBinds,
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Arrows + ZX", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onApplyWasdPreset,
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text("WASD + JK", fontSize = 12.sp)
                    }
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text("Done", fontWeight = FontWeight.ExtraBold, color = Color(0xFF04101C))
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF16213A))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(subtitle, fontSize = 10.sp, color = Color(0xFF94A3B8))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
