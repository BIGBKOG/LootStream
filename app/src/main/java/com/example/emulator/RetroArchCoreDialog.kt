package com.example.emulator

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.MediaItem

private val ArcadeBg = Color(0xFF0E162B)
private val ArcadeSurface = Color(0xFF15203B)
private val ArcadeAccent = Color(0xFF00E5FF)
private val ArcadeGreen = Color(0xFF00FF87)
private val ArcadeAmber = Color(0xFFF59E0B)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GamesRetroArchLoaderBanner(
    config: RetroArchConfig,
    onSelectEngine: (EmulationEngineMode) -> Unit,
    onOpenCoreLoader: () -> Unit,
    onJoinMultiplayerRoom: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isRetro = config.engineMode == EmulationEngineMode.RETROARCH
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isRetro) ArcadeAccent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("games_retroarch_banner")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            ArcadeAccent.copy(alpha = if (isRetro) 0.10f else 0.03f),
                            Color(0xFFAA5CC3).copy(alpha = if (isRetro) 0.09f else 0.02f)
                        )
                    )
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Icon(
                        imageVector = Icons.Default.Memory,
                        contentDescription = "RetroArch Core Loader",
                        tint = if (isRetro) ArcadeAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = if (isRetro) "RetroArch Libretro Loader" else "Basic Emulation Engine",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isRetro) {
                                "${config.nesCore.shortName} • ${config.snesCore.shortName} • ${config.shader.label}"
                            } else {
                                "Fast 1-tap default engine (.zip / .nes / .sfc / .smc)"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (onJoinMultiplayerRoom != null) {
                        OutlinedButton(
                            onClick = onJoinMultiplayerRoom,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFFC084FC).copy(alpha = 0.7f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("games_join_2p_btn")
                        ) {
                            Icon(Icons.Default.Groups, contentDescription = null, tint = Color(0xFFC084FC), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Join 2P", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFC084FC))
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenCoreLoader,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ArcadeAccent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("games_retroarch_config_btn")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = ArcadeAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cores", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ArcadeAccent)
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                EmulationEngineMode.entries.forEach { mode ->
                    val selected = config.engineMode == mode
                    Surface(
                        onClick = { onSelectEngine(mode) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            if (mode == EmulationEngineMode.RETROARCH) ArcadeAccent.copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        } else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        border = BorderStroke(
                            1.dp,
                            if (selected) ArcadeAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("games_engine_${mode.id.lowercase()}_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(
                                text = mode.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (selected) ArcadeAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RetroArchCoreDialog(
    targetItem: MediaItem?,
    config: RetroArchConfig,
    cheats: List<CheatCodeEntry>,
    occupiedSlots: Set<Int>,
    onUpdateEngineMode: (EmulationEngineMode) -> Unit,
    onUpdateNesCore: (LibretroCore) -> Unit,
    onUpdateSnesCore: (LibretroCore) -> Unit,
    onUpdateShader: (RetroArchShader) -> Unit,
    onUpdateFastForwardRatio: (String) -> Unit,
    onUpdateRewind: (Boolean) -> Unit,
    onUpdateSaveSlot: (Int) -> Unit,
    onUpdateCheats: (List<CheatCodeEntry>) -> Unit,
    onLaunchGame: ((MediaItem) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val targetSystem = targetItem?.let { RomSystem.fromString(it.detectedRomSystem) }
    var cheatDescInput by remember { mutableStateOf("") }
    var cheatCodeInput by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ArcadeBg,
            border = BorderStroke(1.dp, ArcadeAccent.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("retroarch_core_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "RetroArch Core Loader",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = targetItem?.title ?: "Configure Libretro cores, shaders & enhancements",
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                // Engine Mode Toggle
                Text("Emulation Engine", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ArcadeAccent)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    EmulationEngineMode.entries.forEach { mode ->
                        val selected = config.engineMode == mode
                        Surface(
                            onClick = { onUpdateEngineMode(mode) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) ArcadeAccent.copy(alpha = 0.18f) else ArcadeSurface,
                            border = BorderStroke(1.dp, if (selected) ArcadeAccent else Color(0xFF283554)),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = mode.shortLabel,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (selected) ArcadeAccent else Color.White
                                )
                                Text(
                                    text = if (mode == EmulationEngineMode.BASIC) "Simple 1-tap play" else "Full Libretro stack",
                                    fontSize = 10.sp,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                        }
                    }
                }

                if (config.engineMode == EmulationEngineMode.RETROARCH) {
                    if (targetSystem == null || targetSystem == RomSystem.NES) {
                        Text("NES / Famicom Libretro Core", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        LibretroCore.forSystem(RomSystem.NES).forEach { core ->
                            CoreOptionRow(
                                core = core,
                                selected = config.nesCore == core,
                                onClick = { onUpdateNesCore(core) }
                            )
                        }
                    }

                    if (targetSystem == null || targetSystem == RomSystem.SNES) {
                        Text("SNES (.sfc / .smc) Libretro Core", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        LibretroCore.forSystem(RomSystem.SNES).forEach { core ->
                            CoreOptionRow(
                                core = core,
                                selected = config.snesCore == core,
                                onClick = { onUpdateSnesCore(core) }
                            )
                        }
                    }

                    Text("GLSL Shader Preset", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RetroArchShader.entries.forEach { shader ->
                            val selected = config.shader == shader
                            Surface(
                                onClick = { onUpdateShader(shader) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) ArcadeAccent.copy(alpha = 0.2f) else ArcadeSurface,
                                border = BorderStroke(1.dp, if (selected) ArcadeAccent else Color(0xFF283554)),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                    Text(
                                        text = shader.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        color = if (selected) ArcadeAccent else Color(0xFFE2E8F0)
                                    )
                                }
                            }
                        }
                    }

                    Text("Fast-Forward Speed & Rewind", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("2.0" to "2x", "3.0" to "3x", "4.0" to "4x", "0" to "Max").forEach { (ratio, label) ->
                            val selected = config.fastForwardRatio == ratio
                            Surface(
                                onClick = { onUpdateFastForwardRatio(ratio) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) ArcadeAmber.copy(alpha = 0.22f) else ArcadeSurface,
                                border = BorderStroke(1.dp, if (selected) ArcadeAmber else Color(0xFF283554)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) ArcadeAmber else Color.White
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ArcadeSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable Rewind Buffer", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Text("Step backward through frames using the Rewind HUD button", fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                            Switch(
                                checked = config.rewindEnabled,
                                onCheckedChange = onUpdateRewind,
                                colors = SwitchDefaults.colors(checkedThumbColor = ArcadeBg, checkedTrackColor = ArcadeGreen)
                            )
                        }
                    }

                    SaveSlotRow(
                        activeSlot = config.saveSlot,
                        occupiedSlots = occupiedSlots,
                        onSelectSlot = onUpdateSaveSlot
                    )

                    if (targetItem != null) {
                        CheatsEditorSection(
                            cheats = cheats,
                            descInput = cheatDescInput,
                            codeInput = cheatCodeInput,
                            onDescChange = { cheatDescInput = it },
                            onCodeChange = { cheatCodeInput = it },
                            onAddCheat = {
                                val trimmedCode = cheatCodeInput.trim()
                                if (trimmedCode.isNotEmpty()) {
                                    val updated = cheats + CheatCodeEntry(
                                        description = cheatDescInput.trim().ifBlank { "Custom Cheat" },
                                        code = trimmedCode,
                                        enabled = true
                                    )
                                    onUpdateCheats(updated)
                                    cheatDescInput = ""
                                    cheatCodeInput = ""
                                }
                            },
                            onToggleCheat = { idx ->
                                val updated = cheats.mapIndexed { i, entry ->
                                    if (i == idx) entry.copy(enabled = !entry.enabled) else entry
                                }
                                onUpdateCheats(updated)
                            },
                            onRemoveCheat = { idx ->
                                onUpdateCheats(cheats.filterIndexed { i, _ -> i != idx })
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Close", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    if (targetItem != null && onLaunchGame != null) {
                        Button(
                            onClick = {
                                onDismiss()
                                onLaunchGame(targetItem)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ArcadeAccent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1.4f)
                                .height(48.dp)
                                .testTag("retroarch_dialog_launch_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFF04101C))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (config.engineMode == EmulationEngineMode.RETROARCH) "Launch RetroArch" else "Launch Basic",
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF04101C)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RetroArchInGameQuickMenuDialog(
    system: RomSystem,
    activeCore: LibretroCore,
    activeShader: RetroArchShader,
    activeSlot: Int,
    occupiedSlots: Set<Int>,
    hasSram: Boolean,
    fastForwardRatio: String,
    isFastForwardActive: Boolean,
    isRewindActive: Boolean,
    cheats: List<CheatCodeEntry>,
    onSelectCore: (LibretroCore) -> Unit,
    onSelectShader: (RetroArchShader) -> Unit,
    onSelectSlot: (Int) -> Unit,
    onSaveToSlot: (Int) -> Unit,
    onLoadFromSlot: (Int) -> Unit,
    onToggleFastForward: () -> Unit,
    onChangeFfRatio: (String) -> Unit,
    onToggleRewind: () -> Unit,
    onOpenNativeQuickMenu: () -> Unit,
    onUpdateCheats: (List<CheatCodeEntry>) -> Unit,
    onDismiss: () -> Unit
) {
    var cheatDesc by remember { mutableStateOf("") }
    var cheatCode by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ArcadeBg,
            border = BorderStroke(1.dp, ArcadeAccent.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("retroarch_ingame_menu")
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("RetroArch Quick Menu", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Text(
                            text = "${activeCore.displayName} • Battery SRAM: ${if (hasSram) "Saved (.srm)" else "Auto-Sync"}",
                            fontSize = 11.sp,
                            color = if (hasSram) ArcadeGreen else Color(0xFF94A3B8)
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close menu", tint = Color.White)
                    }
                }

                // Multi-Slot State Manager
                SaveSlotRow(
                    activeSlot = activeSlot,
                    occupiedSlots = occupiedSlots,
                    onSelectSlot = onSelectSlot
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSaveToSlot(activeSlot) },
                        colors = ButtonDefaults.buttonColors(containerColor = ArcadeGreen),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Save Slot ${activeSlot + 1}", fontWeight = FontWeight.ExtraBold, color = Color(0xFF04101C))
                    }
                    OutlinedButton(
                        onClick = { onLoadFromSlot(activeSlot) },
                        enabled = occupiedSlots.contains(activeSlot),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Load Slot ${activeSlot + 1}", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }

                // Live Speed / Rewind Controls
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onToggleFastForward,
                        border = BorderStroke(1.dp, if (isFastForwardActive) ArcadeAmber else Color(0xFF334155)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.FastForward, contentDescription = null, tint = if (isFastForwardActive) ArcadeAmber else Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isFastForwardActive) "FF On ($fastForwardRatio×)" else "Fast Forward", fontSize = 12.sp, color = Color.White)
                    }
                    OutlinedButton(
                        onClick = onToggleRewind,
                        border = BorderStroke(1.dp, if (isRewindActive) ArcadeAccent else Color(0xFF334155)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(if (isRewindActive) "Rewind Active" else "Rewind Hold", fontSize = 12.sp, color = if (isRewindActive) ArcadeAccent else Color.White)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("2.0" to "2x", "3.0" to "3x", "4.0" to "4x", "0" to "Max").forEach { (ratio, label) ->
                        val sel = fastForwardRatio == ratio
                        Surface(
                            onClick = { onChangeFfRatio(ratio) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) ArcadeAmber.copy(alpha = 0.2f) else ArcadeSurface,
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) ArcadeAmber else Color.White)
                            }
                        }
                    }
                }

                // Switch Core for NES
                if (LibretroCore.forSystem(system).size > 1) {
                    Text("Switch Libretro Core (Reboots ROM)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    LibretroCore.forSystem(system).forEach { core ->
                        CoreOptionRow(
                            core = core,
                            selected = activeCore == core,
                            onClick = { onSelectCore(core) }
                        )
                    }
                }

                // Live GLSL Shader
                Text("Live GLSL Shader", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                RetroArchShader.entries.forEach { sh ->
                    val sel = activeShader == sh
                    Surface(
                        onClick = { onSelectShader(sh) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) ArcadeAccent.copy(alpha = 0.16f) else ArcadeSurface,
                        border = BorderStroke(1.dp, if (sel) ArcadeAccent else Color(0xFF263456)),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Text(sh.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) ArcadeAccent else Color.White)
                            if (sel) Text("ACTIVE", fontSize = 10.sp, fontWeight = FontWeight.Black, color = ArcadeAccent)
                        }
                    }
                }

                // Cheats Manager
                CheatsEditorSection(
                    cheats = cheats,
                    descInput = cheatDesc,
                    codeInput = cheatCode,
                    onDescChange = { cheatDesc = it },
                    onCodeChange = { cheatCode = it },
                    onAddCheat = {
                        val trimmed = cheatCode.trim()
                        if (trimmed.isNotEmpty()) {
                            onUpdateCheats(
                                cheats + CheatCodeEntry(
                                    description = cheatDesc.trim().ifBlank { "Custom Cheat" },
                                    code = trimmed,
                                    enabled = true
                                )
                            )
                            cheatDesc = ""
                            cheatCode = ""
                        }
                    },
                    onToggleCheat = { idx ->
                        onUpdateCheats(cheats.mapIndexed { i, c -> if (i == idx) c.copy(enabled = !c.enabled) else c })
                    },
                    onRemoveCheat = { idx ->
                        onUpdateCheats(cheats.filterIndexed { i, _ -> i != idx })
                    }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenNativeQuickMenu()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Libretro Core Menu", fontSize = 12.sp, color = Color.White)
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = ArcadeAccent),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Resume Game", fontWeight = FontWeight.ExtraBold, color = Color(0xFF04101C))
                    }
                }
            }
        }
    }
}

@Composable
private fun CoreOptionRow(
    core: LibretroCore,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) ArcadeAccent.copy(alpha = 0.14f) else ArcadeSurface,
        border = BorderStroke(1.dp, if (selected) ArcadeAccent else Color(0xFF283554)),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("libretro_core_option_${core.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = core.displayName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) ArcadeAccent else Color.White
                )
                Text(
                    text = core.description,
                    fontSize = 11.sp,
                    color = Color(0xFF94A3B8)
                )
            }
            if (selected) {
                Surface(shape = RoundedCornerShape(8.dp), color = ArcadeAccent.copy(alpha = 0.2f)) {
                    Text(
                        text = "SELECTED",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ArcadeAccent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SaveSlotRow(
    activeSlot: Int,
    occupiedSlots: Set<Int>,
    onSelectSlot: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Save State Slot", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            (0..3).forEach { slot ->
                val selected = activeSlot == slot
                val hasData = occupiedSlots.contains(slot)
                Surface(
                    onClick = { onSelectSlot(slot) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) ArcadeAccent.copy(alpha = 0.18f) else ArcadeSurface,
                    border = BorderStroke(1.dp, if (selected) ArcadeAccent else Color(0xFF283554)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Slot ${slot + 1}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) ArcadeAccent else Color.White
                        )
                        if (hasData) {
                            Text("SAVED", fontSize = 9.sp, fontWeight = FontWeight.Black, color = ArcadeGreen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheatsEditorSection(
    cheats: List<CheatCodeEntry>,
    descInput: String,
    codeInput: String,
    onDescChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onAddCheat: () -> Unit,
    onToggleCheat: (Int) -> Unit,
    onRemoveCheat: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Game Genie / Pro Action Replay Cheats", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = descInput,
                onValueChange = onDescChange,
                placeholder = { Text("Label", fontSize = 11.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ArcadeAccent,
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = codeInput,
                onValueChange = onCodeChange,
                placeholder = { Text("Code (e.g. SXIOPO)", fontSize = 11.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ArcadeAccent,
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.weight(1.2f)
            )
            Surface(
                onClick = onAddCheat,
                shape = RoundedCornerShape(10.dp),
                color = ArcadeAccent,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Add, contentDescription = "Add cheat", tint = Color(0xFF04101C))
                }
            }
        }

        cheats.forEachIndexed { idx, ch ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ArcadeSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Checkbox(
                        checked = ch.enabled,
                        onCheckedChange = { onToggleCheat(idx) },
                        colors = CheckboxDefaults.colors(checkedColor = ArcadeAccent, checkmarkColor = Color(0xFF04101C))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ch.description, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(ch.code, fontSize = 11.sp, color = ArcadeAccent)
                    }
                    IconButton(onClick = { onRemoveCheat(idx) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete cheat", tint = Color(0xFFF87171))
                    }
                }
            }
        }
    }
}
