package com.example.emulator

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class ControllerSlotInfo(
    val deviceId: Int,
    val name: String,
    val playerIndex: Int
)

/**
 * Coordinates hardware Bluetooth / USB wired controllers (with automatic 2-Player slot assignment:
 * Controller #1 -> Player 1, Controller #2 -> Player 2) AND customizable hardware keyboards
 * directly from MainActivity dispatch hooks into the active GameEmulatorOverlay or NetplayGuestOverlay.
 */
object ControllerInputDispatcher {

    interface Target {
        fun onEmulatorButtonState(button: EmuButton, pressed: Boolean, playerIndex: Int = 0)
        fun onCaptureKeyBind(keyCode: Int): Boolean
    }

    @Volatile
    private var activeTarget: Target? = null

    @Volatile
    var isCapturingBind: Boolean = false

    @Volatile
    var swapNintendoAB: Boolean = false

    @Volatile
    var enablePlayer2Keyboard: Boolean = false

    @Volatile
    var keyBinds: Map<EmuButton, Int> = EmuButton.defaultKeyBinds()

    @Volatile
    var player2KeyBinds: Map<EmuButton, Int> = defaultPlayer2KeyBinds()

    private val _connectedControllers = MutableStateFlow<List<String>>(emptyList())
    val connectedControllers: StateFlow<List<String>> = _connectedControllers.asStateFlow()

    private val _connectedControllerSlots = MutableStateFlow<List<ControllerSlotInfo>>(emptyList())
    val connectedControllerSlots: StateFlow<List<ControllerSlotInfo>> = _connectedControllerSlots.asStateFlow()

    // Explicit deviceId -> playerIndex (0 = P1, 1 = P2) assignment map
    private val devicePlayerSlotMap = ConcurrentHashMap<Int, Int>()

    // Tracks analog/hat button state per (deviceId, retroId) so P1 & P2 axes never collide
    private val motionState = ConcurrentHashMap<Long, Boolean>()

    private var registeredManager: InputManager? = null
    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refreshConnectedControllers(registeredManager)
        override fun onInputDeviceRemoved(deviceId: Int) {
            devicePlayerSlotMap.remove(deviceId)
            clearMotionStateForDevice(deviceId)
            refreshConnectedControllers(registeredManager)
        }
        override fun onInputDeviceChanged(deviceId: Int) = refreshConnectedControllers(registeredManager)
    }

    fun defaultPlayer2KeyBinds(): Map<EmuButton, Int> = mapOf(
        EmuButton.UP to KeyEvent.KEYCODE_I,
        EmuButton.DOWN to KeyEvent.KEYCODE_K,
        EmuButton.LEFT to KeyEvent.KEYCODE_J,
        EmuButton.RIGHT to KeyEvent.KEYCODE_L,
        EmuButton.A to KeyEvent.KEYCODE_O,
        EmuButton.B to KeyEvent.KEYCODE_U,
        EmuButton.X to KeyEvent.KEYCODE_P,
        EmuButton.Y to KeyEvent.KEYCODE_Y,
        EmuButton.L to KeyEvent.KEYCODE_7,
        EmuButton.R to KeyEvent.KEYCODE_8,
        EmuButton.SELECT to KeyEvent.KEYCODE_N,
        EmuButton.START to KeyEvent.KEYCODE_M
    )

    fun startMonitoring(context: Context) {
        if (registeredManager != null) {
            refreshConnectedControllers(registeredManager)
            return
        }
        val manager = context.applicationContext.getSystemService(Context.INPUT_SERVICE) as? InputManager ?: return
        registeredManager = manager
        manager.registerInputDeviceListener(deviceListener, null)
        refreshConnectedControllers(manager)
    }

    fun attachTarget(target: Target) {
        activeTarget = target
        motionState.clear()
        refreshConnectedControllers(registeredManager)
    }

    fun detachTarget(target: Target) {
        if (activeTarget === target) {
            activeTarget = null
            isCapturingBind = false
            motionState.clear()
        }
    }

    fun assignControllerToPlayer(deviceId: Int, playerIndex: Int) {
        val clamped = playerIndex.coerceIn(0, 1)
        devicePlayerSlotMap[deviceId] = clamped
        val current = _connectedControllerSlots.value
        if (current.isNotEmpty()) {
            _connectedControllerSlots.value = current.map { slot ->
                if (slot.deviceId == deviceId) slot.copy(playerIndex = clamped) else slot
            }
        }
    }

    fun swapControllerPlayers() {
        val current = _connectedControllerSlots.value
        if (current.isEmpty()) return
        val updated = current.map { slot ->
            val flipped = if (slot.playerIndex == 0) 1 else 0
            devicePlayerSlotMap[slot.deviceId] = flipped
            slot.copy(playerIndex = flipped)
        }
        _connectedControllerSlots.value = updated
    }

    internal fun resolvePlayerIndexForDevice(deviceId: Int): Int {
        devicePlayerSlotMap[deviceId]?.let { return it }
        val usedByOthers = devicePlayerSlotMap.values.toSet()
        val assigned = if (0 !in usedByOthers) 0 else if (1 !in usedByOthers) 1 else 0
        devicePlayerSlotMap[deviceId] = assigned
        return assigned
    }

    internal fun resetAssignmentsForTesting() {
        devicePlayerSlotMap.clear()
        motionState.clear()
        _connectedControllerSlots.value = emptyList()
        _connectedControllers.value = emptyList()
    }

    private fun clearMotionStateForDevice(deviceId: Int) {
        val prefix = deviceId.toLong() shl 16
        val keysToRemove = motionState.keys.filter { (it and (-1L shl 16)) == prefix }
        for (k in keysToRemove) {
            motionState.remove(k)
        }
    }

    private fun refreshConnectedControllers(manager: InputManager?) {
        if (manager == null) return
        val activeIds = mutableSetOf<Int>()
        val slots = mutableListOf<ControllerSlotInfo>()
        val names = mutableListOf<String>()
        for (id in manager.inputDeviceIds) {
            val dev = manager.getInputDevice(id) ?: continue
            val src = dev.sources
            val isController = (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            if (isController && !dev.isVirtual) {
                activeIds.add(id)
                val clean = dev.name.trim().ifBlank { "External Controller" }
                val slotIdx = resolvePlayerIndexForDevice(id)
                slots.add(ControllerSlotInfo(deviceId = id, name = clean, playerIndex = slotIdx))
                names.add("P${slotIdx + 1}: $clean")
            }
        }
        // Prune disconnected device IDs
        val stale = devicePlayerSlotMap.keys.filter { it !in activeIds }
        for (id in stale) {
            devicePlayerSlotMap.remove(id)
        }
        _connectedControllerSlots.value = slots
        _connectedControllers.value = names
    }

    private fun isGamepadSource(source: Int): Boolean {
        return (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    private fun mapGamepadKeyCode(keyCode: Int): EmuButton? {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> EmuButton.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> EmuButton.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> EmuButton.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> EmuButton.RIGHT
            KeyEvent.KEYCODE_BUTTON_A -> if (swapNintendoAB) EmuButton.B else EmuButton.A
            KeyEvent.KEYCODE_BUTTON_B -> if (swapNintendoAB) EmuButton.A else EmuButton.B
            KeyEvent.KEYCODE_BUTTON_X -> if (swapNintendoAB) EmuButton.Y else EmuButton.X
            KeyEvent.KEYCODE_BUTTON_Y -> if (swapNintendoAB) EmuButton.X else EmuButton.Y
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2 -> EmuButton.L
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2 -> EmuButton.R
            KeyEvent.KEYCODE_BUTTON_START -> EmuButton.START
            KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_MODE -> EmuButton.SELECT
            else -> null
        }
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        val target = activeTarget ?: return false
        val keyCode = event.keyCode
        // Never hijack volume or hardware back key
        if (keyCode == KeyEvent.KEYCODE_BACK ||
            keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        ) {
            return false
        }

        if (isCapturingBind) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                return target.onCaptureKeyBind(keyCode)
            }
            return true
        }

        val pressed = when (event.action) {
            KeyEvent.ACTION_DOWN -> true
            KeyEvent.ACTION_UP -> false
            else -> return false
        }

        // 1. Hardware Bluetooth / USB controller buttons (routed by assigned P1/P2 slot)
        if (isGamepadSource(event.source)) {
            val mappedGamepad = mapGamepadKeyCode(keyCode)
            if (mappedGamepad != null) {
                val playerIdx = resolvePlayerIndexForDevice(event.deviceId)
                if (event.repeatCount == 0 || !pressed) {
                    target.onEmulatorButtonState(mappedGamepad, pressed, playerIdx)
                }
                return true
            }
        }

        // 2. Hardware Keyboard binds (Player 1)
        val matchedButtons = keyBinds.filterValues { it == keyCode }.keys
        if (matchedButtons.isNotEmpty()) {
            if (event.repeatCount == 0 || !pressed) {
                for (btn in matchedButtons) {
                    target.onEmulatorButtonState(btn, pressed, 0)
                }
            }
            return true
        }

        // 3. Hardware Keyboard binds (Player 2 when local 2P keyboard is enabled)
        if (enablePlayer2Keyboard) {
            val matchedP2 = player2KeyBinds.filterValues { it == keyCode }.keys
            if (matchedP2.isNotEmpty()) {
                if (event.repeatCount == 0 || !pressed) {
                    for (btn in matchedP2) {
                        target.onEmulatorButtonState(btn, pressed, 1)
                    }
                }
                return true
            }
        }

        return false
    }

    fun handleGenericMotionEvent(event: MotionEvent): Boolean {
        val target = activeTarget ?: return false
        if ((event.source and InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK &&
            (event.source and InputDevice.SOURCE_DPAD) != InputDevice.SOURCE_DPAD &&
            (event.source and InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD
        ) {
            return false
        }
        if (event.action != MotionEvent.ACTION_MOVE) return false

        val deviceId = event.deviceId
        val playerIdx = resolvePlayerIndexForDevice(deviceId)

        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val stickX = getCenteredAxis(event, MotionEvent.AXIS_X)
        val stickY = getCenteredAxis(event, MotionEvent.AXIS_Y)

        val x = if (abs(hatX) > 0.35f) hatX else stickX
        val y = if (abs(hatY) > 0.35f) hatY else stickY

        updateMotionButton(target, deviceId, playerIdx, EmuButton.LEFT, x < -0.42f)
        updateMotionButton(target, deviceId, playerIdx, EmuButton.RIGHT, x > 0.42f)
        updateMotionButton(target, deviceId, playerIdx, EmuButton.UP, y < -0.42f)
        updateMotionButton(target, deviceId, playerIdx, EmuButton.DOWN, y > 0.42f)

        val lTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_BRAKE)
        )
        val rTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_GAS)
        )
        updateMotionButton(target, deviceId, playerIdx, EmuButton.L, lTrig > 0.45f)
        updateMotionButton(target, deviceId, playerIdx, EmuButton.R, rTrig > 0.45f)
        return true
    }

    private fun updateMotionButton(
        target: Target,
        deviceId: Int,
        playerIndex: Int,
        button: EmuButton,
        pressed: Boolean
    ) {
        val key = (deviceId.toLong() shl 16) or (button.retroId.toLong() and 0xFFFFL)
        val prev = motionState[key] ?: false
        if (prev != pressed) {
            motionState[key] = pressed
            target.onEmulatorButtonState(button, pressed, playerIndex)
        }
    }

    private fun getCenteredAxis(event: MotionEvent, axis: Int): Float {
        val device = event.device
        val range = device?.getMotionRange(axis, event.source)
        val value = event.getAxisValue(axis)
        if (range != null && abs(value) <= range.flat.coerceAtLeast(0.18f)) {
            return 0f
        }
        return value
    }
}
