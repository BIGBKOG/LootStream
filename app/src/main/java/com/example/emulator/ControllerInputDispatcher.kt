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

/**
 * Coordinates hardware Bluetooth / USB wired controllers AND customizable hardware keyboards
 * directly from MainActivity dispatch hooks into the active GameEmulatorOverlay.
 */
object ControllerInputDispatcher {

    interface Target {
        fun onEmulatorButtonState(button: EmuButton, pressed: Boolean)
        fun onCaptureKeyBind(keyCode: Int): Boolean
    }

    @Volatile
    private var activeTarget: Target? = null

    @Volatile
    var isCapturingBind: Boolean = false

    @Volatile
    var swapNintendoAB: Boolean = false

    @Volatile
    var keyBinds: Map<EmuButton, Int> = EmuButton.defaultKeyBinds()

    private val _connectedControllers = MutableStateFlow<List<String>>(emptyList())
    val connectedControllers: StateFlow<List<String>> = _connectedControllers.asStateFlow()

    // Tracks analog/hat button state so MotionEvent only fires deltas
    private val motionState = ConcurrentHashMap<Int, Boolean>()

    private var registeredManager: InputManager? = null
    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refreshConnectedControllers(registeredManager)
        override fun onInputDeviceRemoved(deviceId: Int) = refreshConnectedControllers(registeredManager)
        override fun onInputDeviceChanged(deviceId: Int) = refreshConnectedControllers(registeredManager)
    }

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

    private fun refreshConnectedControllers(manager: InputManager?) {
        if (manager == null) return
        val names = mutableListOf<String>()
        for (id in manager.inputDeviceIds) {
            val dev = manager.getInputDevice(id) ?: continue
            val src = dev.sources
            val isController = (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            if (isController && !dev.isVirtual) {
                val clean = dev.name.trim().ifBlank { "External Controller" }
                if (!names.contains(clean)) names.add(clean)
            }
        }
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

        // 1. Hardware Bluetooth / USB controller buttons
        if (isGamepadSource(event.source)) {
            val mappedGamepad = mapGamepadKeyCode(keyCode)
            if (mappedGamepad != null) {
                if (event.repeatCount == 0 || !pressed) {
                    target.onEmulatorButtonState(mappedGamepad, pressed)
                }
                return true
            }
        }

        // 2. Hardware Keyboard binds
        val matchedButtons = keyBinds.filterValues { it == keyCode }.keys
        if (matchedButtons.isNotEmpty()) {
            if (event.repeatCount == 0 || !pressed) {
                for (btn in matchedButtons) {
                    target.onEmulatorButtonState(btn, pressed)
                }
            }
            return true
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

        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val stickX = getCenteredAxis(event, MotionEvent.AXIS_X)
        val stickY = getCenteredAxis(event, MotionEvent.AXIS_Y)

        val x = if (abs(hatX) > 0.35f) hatX else stickX
        val y = if (abs(hatY) > 0.35f) hatY else stickY

        updateMotionButton(target, EmuButton.LEFT, x < -0.42f)
        updateMotionButton(target, EmuButton.RIGHT, x > 0.42f)
        updateMotionButton(target, EmuButton.UP, y < -0.42f)
        updateMotionButton(target, EmuButton.DOWN, y > 0.42f)

        val lTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_BRAKE)
        )
        val rTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_GAS)
        )
        updateMotionButton(target, EmuButton.L, lTrig > 0.45f)
        updateMotionButton(target, EmuButton.R, rTrig > 0.45f)
        return true
    }

    private fun updateMotionButton(target: Target, button: EmuButton, pressed: Boolean) {
        val prev = motionState[button.retroId] ?: false
        if (prev != pressed) {
            motionState[button.retroId] = pressed
            target.onEmulatorButtonState(button, pressed)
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
