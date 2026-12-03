package com.example.emulator

import android.content.Context
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

enum class EmulationEngineMode(
    val id: String,
    val label: String,
    val shortLabel: String,
    val summary: String
) {
    BASIC(
        id = "BASIC",
        label = "Basic Emulation",
        shortLabel = "Basic",
        summary = "Lightweight 1-tap play using the default core"
    ),
    RETROARCH(
        id = "RETROARCH",
        label = "RetroArch Core Loader",
        shortLabel = "RetroArch",
        summary = "Libretro cores, GLSL CRT shaders, Fast-Forward, Rewind, SRAM & Cheats"
    );

    companion object {
        fun fromId(raw: String?): EmulationEngineMode {
            return entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: RETROARCH
        }
    }
}

enum class LibretroCore(
    val id: String,
    val displayName: String,
    val shortName: String,
    val system: RomSystem,
    val wasmDataFile: String,
    val reportFile: String,
    val description: String
) {
    NESTOPIA(
        id = "nestopia",
        displayName = "Nestopia UE (Libretro)",
        shortName = "Nestopia UE",
        system = RomSystem.NES,
        wasmDataFile = "nestopia-legacy-wasm.data",
        reportFile = "nestopia.json",
        description = "Cycle-accurate NES / Famicom core with high audio & FDS fidelity"
    ),
    FCEUMM(
        id = "fceumm",
        displayName = "FCEUmm (Libretro)",
        shortName = "FCEUmm",
        system = RomSystem.NES,
        wasmDataFile = "fceumm-legacy-wasm.data",
        reportFile = "fceumm.json",
        description = "Fast NES / Famicom core with wide ROM mapper compatibility"
    ),
    SNES9X(
        id = "snes9x",
        displayName = "Snes9x (Libretro)",
        shortName = "Snes9x",
        system = RomSystem.SNES,
        wasmDataFile = "snes9x-legacy-wasm.data",
        reportFile = "snes9x.json",
        description = "Full-speed Super Nintendo / Super Famicom core (.sfc & .smc)"
    );

    companion object {
        fun forSystem(system: RomSystem): List<LibretroCore> = entries.filter { it.system == system }

        fun fromId(id: String?, system: RomSystem): LibretroCore {
            val matched = entries.firstOrNull { it.id.equals(id, ignoreCase = true) && it.system == system }
            if (matched != null) return matched
            return when (system) {
                RomSystem.NES -> NESTOPIA
                RomSystem.SNES -> SNES9X
            }
        }
    }
}

enum class RetroArchShader(val id: String, val label: String) {
    NONE("disabled", "Clean Pixels (Sharp)"),
    CRT_EASYMODE("crt-easymode.glslp", "CRT EasyMode"),
    CRT_APERTURE("crt-aperture.glslp", "CRT Aperture"),
    CRT_GEOM("crt-geom.glslp", "CRT Geom Curved"),
    CRT_MATTIAS("crt-mattias.glslp", "CRT Mattias VHS"),
    SCALE_HQ_2X("2xScaleHQ.glslp", "2xScaleHQ Smooth"),
    SCALE_HQ_4X("4xScaleHQ.glslp", "4xScaleHQ Smooth");

    companion object {
        fun fromId(raw: String?): RetroArchShader {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty()) return NONE
            return entries.firstOrNull { it.id.equals(clean, ignoreCase = true) || it.name.equals(clean, ignoreCase = true) }
                ?: NONE
        }
    }
}

data class CheatCodeEntry(
    val description: String,
    val code: String,
    val enabled: Boolean = true
)

data class RetroArchConfig(
    val engineMode: EmulationEngineMode = EmulationEngineMode.RETROARCH,
    val nesCore: LibretroCore = LibretroCore.NESTOPIA,
    val snesCore: LibretroCore = LibretroCore.SNES9X,
    val shader: RetroArchShader = RetroArchShader.CRT_EASYMODE,
    val fastForwardRatio: String = "3.0",
    val rewindEnabled: Boolean = true,
    val saveSlot: Int = 0
) {
    fun resolveCore(system: RomSystem): LibretroCore {
        return if (engineMode == EmulationEngineMode.BASIC) {
            if (system == RomSystem.SNES) LibretroCore.SNES9X else LibretroCore.FCEUMM
        } else {
            if (system == RomSystem.SNES) snesCore else nesCore
        }
    }
}

enum class RomSystem(
    val id: String,
    val label: String,
    val coreName: String,
    val wasmDataFile: String,
    val romExt: String
) {
    NES(
        id = "nes",
        label = "NES",
        coreName = "fceumm",
        wasmDataFile = "fceumm-legacy-wasm.data",
        romExt = "nes"
    ),
    SNES(
        id = "snes",
        label = "SNES",
        coreName = "snes9x",
        wasmDataFile = "snes9x-legacy-wasm.data",
        romExt = "sfc"
    );

    companion object {
        fun fromString(raw: String?): RomSystem {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "snes", "sfc", "smc" -> SNES
                else -> NES
            }
        }
    }
}

/**
 * Libretro RetroPad button IDs expected by EmulatorJS `gameManager.simulateInput(0, retroId, 1|0)`.
 */
enum class EmuButton(
    val retroId: Int,
    val label: String,
    val shortLabel: String,
    val defaultKeyCode: Int,
    val snesOnly: Boolean = false
) {
    UP(4, "D-Pad Up", "▲", KeyEvent.KEYCODE_DPAD_UP),
    DOWN(5, "D-Pad Down", "▼", KeyEvent.KEYCODE_DPAD_DOWN),
    LEFT(6, "D-Pad Left", "◀", KeyEvent.KEYCODE_DPAD_LEFT),
    RIGHT(7, "D-Pad Right", "▶", KeyEvent.KEYCODE_DPAD_RIGHT),
    A(8, "A Button", "A", KeyEvent.KEYCODE_Z),
    B(0, "B Button", "B", KeyEvent.KEYCODE_X),
    X(9, "X Button", "X", KeyEvent.KEYCODE_A, snesOnly = true),
    Y(1, "Y Button", "Y", KeyEvent.KEYCODE_S, snesOnly = true),
    L(10, "L Shoulder", "L", KeyEvent.KEYCODE_Q, snesOnly = true),
    R(11, "R Shoulder", "R", KeyEvent.KEYCODE_E, snesOnly = true),
    SELECT(2, "Select", "SEL", KeyEvent.KEYCODE_SHIFT_LEFT),
    START(3, "Start", "START", KeyEvent.KEYCODE_ENTER);

    companion object {
        fun defaultKeyBinds(): Map<EmuButton, Int> = entries.associateWith { it.defaultKeyCode }

        fun wasdKeyBinds(): Map<EmuButton, Int> = mapOf(
            UP to KeyEvent.KEYCODE_W,
            DOWN to KeyEvent.KEYCODE_S,
            LEFT to KeyEvent.KEYCODE_A,
            RIGHT to KeyEvent.KEYCODE_D,
            A to KeyEvent.KEYCODE_K,
            B to KeyEvent.KEYCODE_J,
            X to KeyEvent.KEYCODE_I,
            Y to KeyEvent.KEYCODE_U,
            L to KeyEvent.KEYCODE_Q,
            R to KeyEvent.KEYCODE_E,
            SELECT to KeyEvent.KEYCODE_SHIFT_RIGHT,
            START to KeyEvent.KEYCODE_ENTER
        )

        fun parseKeyBindsJson(rawJson: String): Map<EmuButton, Int> {
            val base = defaultKeyBinds().toMutableMap()
            if (rawJson.isBlank()) return base
            runCatching {
                val json = JSONObject(rawJson)
                for (btn in entries) {
                    if (json.has(btn.name)) {
                        val code = json.optInt(btn.name, btn.defaultKeyCode)
                        if (code > 0) base[btn] = code
                    }
                }
            }
            return base
        }

        fun serializeKeyBindsJson(binds: Map<EmuButton, Int>): String {
            val json = JSONObject()
            for (btn in entries) {
                json.put(btn.name, binds[btn] ?: btn.defaultKeyCode)
            }
            return json.toString()
        }

        fun formatKeyCodeLabel(keyCode: Int): String {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> "↑ Up"
                KeyEvent.KEYCODE_DPAD_DOWN -> "↓ Down"
                KeyEvent.KEYCODE_DPAD_LEFT -> "← Left"
                KeyEvent.KEYCODE_DPAD_RIGHT -> "→ Right"
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "Enter"
                KeyEvent.KEYCODE_SPACE -> "Space"
                KeyEvent.KEYCODE_SHIFT_LEFT -> "L-Shift"
                KeyEvent.KEYCODE_SHIFT_RIGHT -> "R-Shift"
                KeyEvent.KEYCODE_CTRL_LEFT -> "L-Ctrl"
                KeyEvent.KEYCODE_CTRL_RIGHT -> "R-Ctrl"
                KeyEvent.KEYCODE_TAB -> "Tab"
                else -> KeyEvent.keyCodeToString(keyCode)
                    .removePrefix("KEYCODE_")
                    .replace('_', ' ')
            }
        }
    }
}

object EmulatorSaveStore {
    private fun sanitizeId(itemId: String): String {
        return itemId.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80)
    }

    private fun stateFile(context: Context, itemId: String, system: RomSystem, slot: Int): File {
        val dir = File(context.filesDir, "savestates").apply { mkdirs() }
        val safeId = sanitizeId(itemId)
        return File(dir, "${safeId}_${system.id}_slot$slot.state")
    }

    private fun sramFile(context: Context, itemId: String, system: RomSystem): File {
        val dir = File(context.filesDir, "sram").apply { mkdirs() }
        val safeId = sanitizeId(itemId)
        return File(dir, "${safeId}_${system.id}.srm")
    }

    private fun cheatsFile(context: Context, itemId: String): File {
        val dir = File(context.filesDir, "cheats").apply { mkdirs() }
        val safeId = sanitizeId(itemId)
        return File(dir, "${safeId}.json")
    }

    fun hasSavedState(context: Context, itemId: String, system: RomSystem, slot: Int = 0): Boolean {
        val f = stateFile(context, itemId, system, slot)
        return f.exists() && f.length() > 0L
    }

    fun getOccupiedSlots(context: Context, itemId: String, system: RomSystem): Set<Int> {
        return (0..3).filter { hasSavedState(context, itemId, system, it) }.toSet()
    }

    fun saveStateBytes(context: Context, itemId: String, system: RomSystem, bytes: ByteArray, slot: Int = 0): Boolean {
        return runCatching {
            stateFile(context, itemId, system, slot).writeBytes(bytes)
            true
        }.getOrDefault(false)
    }

    fun loadStateBytes(context: Context, itemId: String, system: RomSystem, slot: Int = 0): ByteArray? {
        return runCatching {
            val f = stateFile(context, itemId, system, slot)
            if (f.exists() && f.length() > 0L) f.readBytes() else null
        }.getOrNull()
    }

    private fun autoSaveFile(context: Context, itemId: String, system: RomSystem): File {
        val dir = File(context.filesDir, "autosaves").apply { mkdirs() }
        val safeId = sanitizeId(itemId)
        return File(dir, "${safeId}_${system.id}_autosave.state")
    }

    fun saveAutoSaveStateBytes(context: Context, itemId: String, system: RomSystem, bytes: ByteArray): Boolean {
        return runCatching {
            autoSaveFile(context, itemId, system).writeBytes(bytes)
            true
        }.getOrDefault(false)
    }

    fun loadAutoSaveStateBytes(context: Context, itemId: String, system: RomSystem): ByteArray? {
        return runCatching {
            val f = autoSaveFile(context, itemId, system)
            if (f.exists() && f.length() > 0L) f.readBytes() else null
        }.getOrNull()
    }

    fun hasSram(context: Context, itemId: String, system: RomSystem): Boolean {
        val f = sramFile(context, itemId, system)
        return f.exists() && f.length() > 0L
    }

    fun saveSramBytes(context: Context, itemId: String, system: RomSystem, bytes: ByteArray): Boolean {
        return runCatching {
            sramFile(context, itemId, system).writeBytes(bytes)
            true
        }.getOrDefault(false)
    }

    fun loadSramBytes(context: Context, itemId: String, system: RomSystem): ByteArray? {
        return runCatching {
            val f = sramFile(context, itemId, system)
            if (f.exists() && f.length() > 0L) f.readBytes() else null
        }.getOrNull()
    }

    fun loadCheats(context: Context, itemId: String): List<CheatCodeEntry> {
        return runCatching {
            val f = cheatsFile(context, itemId)
            if (!f.exists()) return emptyList()
            val arr = JSONArray(f.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val code = obj.optString("code", "").trim()
                    if (code.isNotEmpty()) {
                        add(
                            CheatCodeEntry(
                                description = obj.optString("description", "Cheat Code"),
                                code = code,
                                enabled = obj.optBoolean("enabled", true)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCheats(context: Context, itemId: String, cheats: List<CheatCodeEntry>): Boolean {
        return runCatching {
            val arr = JSONArray()
            cheats.forEach { ch ->
                arr.put(
                    JSONObject().apply {
                        put("description", ch.description)
                        put("code", ch.code)
                        put("enabled", ch.enabled)
                    }
                )
            }
            cheatsFile(context, itemId).writeText(arr.toString())
            true
        }.getOrDefault(false)
    }
}
