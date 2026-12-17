package com.example.emulator

import android.util.Base64
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.remote.LootStreamHostClient
import com.example.preferences.AppPreferences
import com.example.ui.density.detectIsTelevisionDevice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@Composable
fun GameEmulatorOverlay(
    item: MediaItem,
    server: HostServerConfig?,
    preferences: AppPreferences,
    initialEngineOverride: EmulationEngineMode? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var loadedRom by remember(item.id) { mutableStateOf<LoadedRomData?>(null) }
    var loadError by remember(item.id) { mutableStateOf<String?>(null) }
    var isCoreReady by remember(item.id) { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var toastBanner by remember { mutableStateOf<String?>(null) }

    // Engine & RetroArch Core Loader state
    var engineMode by remember(item.id) {
        mutableStateOf(initialEngineOverride ?: EmulationEngineMode.fromId(preferences.emulatorEngineMode))
    }
    var activeShader by remember(item.id) {
        mutableStateOf(RetroArchShader.fromId(preferences.emulatorShader))
    }
    var fastForwardRatio by remember(item.id) {
        mutableStateOf(preferences.emulatorFastForwardRatio)
    }
    var rewindEnabled by remember(item.id) {
        mutableStateOf(preferences.emulatorRewindEnabled)
    }
    var activeSlot by remember(item.id) {
        mutableIntStateOf(preferences.emulatorSaveSlot)
    }
    var selectedCoreOverride by remember(item.id) {
        mutableStateOf<LibretroCore?>(null)
    }
    var occupiedSlots by remember(item.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var hasSramFile by remember(item.id) { mutableStateOf(false) }
    var initialSramBase64 by remember(item.id) { mutableStateOf("") }
    var initialAutoSaveStateBase64 by remember(item.id) { mutableStateOf("") }
    var isAutoSavingOnExit by remember(item.id) { mutableStateOf(false) }
    var pendingExitDeferred by remember { mutableStateOf<CompletableDeferred<Pair<ByteArray?, ByteArray?>>?>(null) }
    var cheats by remember(item.id) { mutableStateOf(EmulatorSaveStore.loadCheats(context, item.id)) }
    var isFastForwardActive by remember(item.id) { mutableStateOf(false) }
    var isRewindActive by remember(item.id) { mutableStateOf(false) }
    var showRetroArchMenu by remember { mutableStateOf(false) }

    // Controller / Input & TV Phone QR Pad state
    val isTelevisionDevice = remember(context) { detectIsTelevisionDevice(context) }
    var showControlsDialog by remember { mutableStateOf(false) }
    var capturingButton by remember { mutableStateOf<EmuButton?>(null) }
    var showTouchControls by remember(item.id, isTelevisionDevice) {
        mutableStateOf(if (isTelevisionDevice) false else preferences.emulatorShowTouchControls)
    }
    var showPhoneQrCard by remember(item.id, isTelevisionDevice) {
        mutableStateOf(isTelevisionDevice)
    }
    var showMultiplayerDialog by remember(item.id) { mutableStateOf(false) }
    var qrTargetPlayer by remember(item.id, isTelevisionDevice) {
        mutableIntStateOf(if (isTelevisionDevice) 0 else 1)
    }
    var qrControllerUrl by remember(item.id) { mutableStateOf("") }
    var qrImageBitmap by remember(item.id) { mutableStateOf<ImageBitmap?>(null) }
    var connectedPhoneCount by remember(item.id) { mutableIntStateOf(0) }
    var connectedPhonePlayers by remember(item.id) { mutableStateOf<List<ConnectedPhoneClient>>(emptyList()) }
    var enableP2Keyboard by remember { mutableStateOf(false) }
    var netplayHostSession by remember(item.id) { mutableStateOf<NetplayHostSession?>(null) }
    var netplayHasGuest by remember(item.id) { mutableStateOf(false) }
    var netplayGuestName by remember(item.id) { mutableStateOf("") }
    var isCreatingNetplayRoom by remember(item.id) { mutableStateOf(false) }
    var netplayError by remember(item.id) { mutableStateOf<String?>(null) }
    val latestCapturedFrameRef = remember(item.id) { AtomicReference<ByteArray?>(null) }
    val lastNetplayInputSeqRef = remember(item.id) { AtomicLong(0L) }
    var saveSyncStatusNote by remember(item.id) { mutableStateOf("") }
    var hapticsEnabled by remember { mutableStateOf(preferences.emulatorHapticsEnabled) }
    var swapNintendoAB by remember { mutableStateOf(preferences.emulatorSwapNintendoAB) }
    var touchOpacity by remember { mutableFloatStateOf(preferences.emulatorTouchOpacity) }
    var keyBinds by remember {
        mutableStateOf(EmuButton.parseKeyBindsJson(preferences.emulatorKeyBindsJson))
    }

    val connectedControllers by ControllerInputDispatcher.connectedControllers.collectAsState()
    val controllerSlots by ControllerInputDispatcher.connectedControllerSlots.collectAsState()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(keyBinds, swapNintendoAB, capturingButton, enableP2Keyboard) {
        ControllerInputDispatcher.keyBinds = keyBinds
        ControllerInputDispatcher.swapNintendoAB = swapNintendoAB
        ControllerInputDispatcher.isCapturingBind = capturingButton != null
        ControllerInputDispatcher.enablePlayer2Keyboard = enableP2Keyboard
    }

    LaunchedEffect(item.id, server?.serverUrl) {
        loadedRom = null
        loadError = null
        isCoreReady = false
        initialAutoSaveStateBase64 = ""
        saveSyncStatusNote = ""
        val res = RomStreamLoader.loadRomForPlay(context, item, server)
        res.onSuccess { rom ->
            val remoteId = item.remoteItemId ?: item.id
            val reconciled = withTimeoutOrNull(3200L) {
                GameSaveSyncManager.reconcileGameSaves(
                    context = context,
                    server = server,
                    localItemId = item.id,
                    remoteItemId = remoteId,
                    system = rom.system,
                    title = item.title,
                    coreId = resolvedCoreIdHint(rom.system, engineMode, preferences)
                )
            } ?: ReconciledGameSaves(
                autoStateBase64 = EmulatorSaveStore.loadAutoSaveStateBytes(context, item.id, rom.system)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
                    .orEmpty(),
                sramBase64 = EmulatorSaveStore.loadSramBytes(context, item.id, rom.system)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
                    .orEmpty()
            )

            occupiedSlots = EmulatorSaveStore.getOccupiedSlots(context, item.id, rom.system)
            hasSramFile = reconciled.sramBase64.isNotEmpty()
            initialSramBase64 = reconciled.sramBase64
            initialAutoSaveStateBase64 = reconciled.autoStateBase64
            saveSyncStatusNote = when {
                reconciled.downloadedCount > 0 -> "Synced latest save from cloud"
                reconciled.uploadedCount > 0 -> "Uploaded newer local save"
                server != null -> "Save sync ready"
                else -> "Local device saves"
            }
            loadedRom = rom
        }.onFailure { err ->
            loadError = err.message ?: "Unable to stream ROM cartridge"
        }
    }

    LaunchedEffect(toastBanner) {
        if (toastBanner != null) {
            delay(2600L)
            toastBanner = null
        }
    }

    LaunchedEffect(item.id, isCoreReady) {
        if (!isCoreReady) return@LaunchedEffect
        while (true) {
            delay(30_000L)
            if (!isAutoSavingOnExit) {
                webViewRef?.evaluateJavascript("window.__lsCaptureAutoSave && window.__lsCaptureAutoSave(false);", null)
            }
        }
    }

    DisposableEffect(item.id) {
        ControllerInputDispatcher.startMonitoring(context)
        val target = object : ControllerInputDispatcher.Target {
            override fun onEmulatorButtonState(button: EmuButton, pressed: Boolean, playerIndex: Int) {
                val wv = webViewRef ?: return
                val valInt = if (pressed) 1 else 0
                val port = playerIndex.coerceIn(0, 1)
                wv.post {
                    wv.evaluateJavascript("window.__lsSim && window.__lsSim(${button.retroId}, $valInt, $port);", null)
                }
            }

            override fun onCaptureKeyBind(keyCode: Int): Boolean {
                val targetBtn = capturingButton ?: return false
                val updated = keyBinds.toMutableMap()
                updated[targetBtn] = keyCode
                keyBinds = updated
                preferences.emulatorKeyBindsJson = EmuButton.serializeKeyBindsJson(updated)
                capturingButton = null
                return true
            }
        }
        ControllerInputDispatcher.attachTarget(target)
        onDispose {
            ControllerInputDispatcher.detachTarget(target)
        }
    }

    fun sendButtonInput(button: EmuButton, pressed: Boolean) {
        val wv = webViewRef ?: return
        val valInt = if (pressed) 1 else 0
        wv.evaluateJavascript("window.__lsSim && window.__lsSim(${button.retroId}, $valInt, 0);", null)
    }

    val activeRom = loadedRom
    val effectiveSystem = activeRom?.system ?: RomSystem.fromString(item.detectedRomSystem)
    val resolvedCore = remember(effectiveSystem, engineMode, selectedCoreOverride) {
        val forced = selectedCoreOverride
        if (forced != null && forced.system == effectiveSystem) {
            forced
        } else if (engineMode == EmulationEngineMode.BASIC) {
            if (effectiveSystem == RomSystem.SNES) LibretroCore.SNES9X else LibretroCore.FCEUMM
        } else {
            val savedId = if (effectiveSystem == RomSystem.SNES) preferences.emulatorSnesCore else preferences.emulatorNesCore
            LibretroCore.fromId(savedId, effectiveSystem)
        }
    }

    val isRetroArch = engineMode == EmulationEngineMode.RETROARCH
    val gameSyncKey = remember(item.title, effectiveSystem) {
        EmulatorSaveStore.computeGameSyncKey(item.title, effectiveSystem)
    }

    // Start LAN Phone QR Controller Bridge whenever playing in TV mode, QR card is open, or 2P dialog is open
    val shouldRunPhoneBridge = activeRom != null && (isTelevisionDevice || showPhoneQrCard || showMultiplayerDialog || connectedPhoneCount > 0)
    val bridgeServer = remember(item.id, activeRom?.system?.id, shouldRunPhoneBridge) {
        if (!shouldRunPhoneBridge) null
        else RemoteGamepadBridgeServer(
            gameTitle = item.title,
            system = activeRom!!.system,
            defaultPlayerIndex = if (isTelevisionDevice) 0 else 1,
            onButtonState = { playerIdx, retroId, pressed ->
                val wv = webViewRef ?: return@RemoteGamepadBridgeServer
                val valInt = if (pressed) 1 else 0
                val port = playerIdx.coerceIn(0, 1)
                wv.post {
                    wv.evaluateJavascript("window.__lsSim && window.__lsSim($retroId, $valInt, $port);", null)
                }
            },
            onRemoteAction = { action ->
                if (action == "save") {
                    webViewRef?.post {
                        webViewRef?.evaluateJavascript("window.__lsCaptureAutoSave && window.__lsCaptureAutoSave(false);", null)
                    }
                    toastBanner = "Phone requested Save Sync..."
                }
            }
        )
    }

    DisposableEffect(bridgeServer) {
        if (bridgeServer == null) {
            qrControllerUrl = ""
            qrImageBitmap = null
            connectedPhoneCount = 0
            connectedPhonePlayers = emptyList()
            onDispose {}
        } else {
            val job = coroutineScope.launch {
                withContext(Dispatchers.IO) {
                    runCatching { bridgeServer.start() }
                }
                val url = bridgeServer.controllerUrlForPlayer(qrTargetPlayer)
                qrControllerUrl = url
                if (url.isNotBlank()) {
                    qrImageBitmap = withContext(Dispatchers.IO) {
                        QrCodeGenerator.generateQrImageBitmap(url, 340)
                    }
                }
            }
            val countJob = coroutineScope.launch {
                bridgeServer.connectedClientsCount.collect { cnt ->
                    connectedPhoneCount = cnt
                }
            }
            val playersJob = coroutineScope.launch {
                bridgeServer.connectedPlayers.collect { list ->
                    connectedPhonePlayers = list
                }
            }
            onDispose {
                job.cancel()
                countJob.cancel()
                playersJob.cancel()
                bridgeServer.stop()
            }
        }
    }

    LaunchedEffect(bridgeServer, qrTargetPlayer) {
        val srv = bridgeServer ?: return@LaunchedEffect
        val url = srv.controllerUrlForPlayer(qrTargetPlayer)
        if (url.isNotBlank()) {
            qrControllerUrl = url
            qrImageBitmap = withContext(Dispatchers.IO) {
                QrCodeGenerator.generateQrImageBitmap(url, 340)
            }
        }
    }

    // Periodic frame capture when a QR Phone Player or Online/Tailscale Netplay Room needs live video
    val needsVideoCapture = isCoreReady && (connectedPhoneCount > 0 || netplayHostSession != null)
    LaunchedEffect(needsVideoCapture, webViewRef) {
        if (!needsVideoCapture) return@LaunchedEffect
        while (isActive) {
            webViewRef?.evaluateJavascript("window.__lsCaptureFrame && window.__lsCaptureFrame(288, 0.58);", null)
            delay(70L)
        }
    }

    // Online / Tailscale Netplay Host Relay loop: uploads live frames + polls P2 button presses
    LaunchedEffect(netplayHostSession, server?.id) {
        val sess = netplayHostSession ?: return@LaunchedEffect
        val srv = server ?: return@LaunchedEffect
        lastNetplayInputSeqRef.set(0L)

        fun applyEvents(events: List<NetplayInputEvent>) {
            if (events.isEmpty()) return
            val wv = webViewRef ?: return
            val js = buildString {
                for (ev in events) {
                    if (ev.seq > lastNetplayInputSeqRef.get()) {
                        lastNetplayInputSeqRef.set(ev.seq)
                    }
                    val valInt = if (ev.down) 1 else 0
                    append("window.__lsSim && window.__lsSim(${ev.btn}, $valInt, ${ev.player});")
                }
            }
            if (js.isNotEmpty()) {
                wv.post { wv.evaluateJavascript(js, null) }
            }
        }

        val frameJob = launch {
            while (isActive) {
                val frame = latestCapturedFrameRef.getAndSet(null)
                if (frame != null && frame.isNotEmpty()) {
                    val res = NetplayHostClient.pushFrame(
                        context = context,
                        server = srv,
                        session = sess,
                        jpegBytes = frame,
                        sinceInputSeq = lastNetplayInputSeqRef.get()
                    )
                    if (res != null) {
                        if (res.hasGuest && !netplayHasGuest) {
                            toastBanner = "Player 2 joined: ${res.guestName.ifBlank { "Player 2" }}"
                        }
                        netplayHasGuest = res.hasGuest
                        netplayGuestName = res.guestName
                        applyEvents(res.events)
                    }
                }
                delay(75L)
            }
        }

        val inputJob = launch {
            while (isActive) {
                val poll = NetplayHostClient.pollRoom(
                    context = context,
                    server = srv,
                    baseUrl = sess.baseUrl,
                    roomCode = sess.room.roomCode,
                    roomToken = sess.hostToken,
                    sinceInputSeq = lastNetplayInputSeqRef.get()
                )
                if (poll != null && poll.ok) {
                    if (poll.hasGuest && !netplayHasGuest) {
                        toastBanner = "Player 2 joined: ${poll.guestName.ifBlank { "Player 2" }}"
                    }
                    netplayHasGuest = poll.hasGuest
                    netplayGuestName = poll.guestName
                    applyEvents(poll.events)
                }
                delay(42L)
            }
        }

        frameJob.join()
        inputJob.join()
    }

    DisposableEffect(item.id) {
        onDispose {
            val activeSess = netplayHostSession
            if (activeSess != null && server != null) {
                coroutineScope.launch {
                    NetplayHostClient.leaveRoom(
                        context = context,
                        server = server,
                        baseUrl = activeSess.baseUrl,
                        roomCode = activeSess.room.roomCode,
                        roomToken = activeSess.hostToken
                    )
                }
            }
        }
    }

    fun triggerExitWithAutoSave() {
        if (isAutoSavingOnExit) return
        val activeSess = netplayHostSession
        if (activeSess != null && server != null) {
            netplayHostSession = null
            coroutineScope.launch {
                NetplayHostClient.leaveRoom(
                    context = context,
                    server = server,
                    baseUrl = activeSess.baseUrl,
                    roomCode = activeSess.room.roomCode,
                    roomToken = activeSess.hostToken
                )
            }
        }
        val rom = activeRom
        val wv = webViewRef
        if (rom == null || !isCoreReady || wv == null) {
            onClose()
            return
        }
        isAutoSavingOnExit = true
        coroutineScope.launch {
            val deferred = CompletableDeferred<Pair<ByteArray?, ByteArray?>>()
            pendingExitDeferred = deferred
            wv.post {
                wv.evaluateJavascript("window.__lsCaptureAutoSave && window.__lsCaptureAutoSave(true);", null)
            }
            val captured = withTimeoutOrNull(2200L) { deferred.await() }
            pendingExitDeferred = null
            if (captured != null) {
                val (stateBytes, sramBytes) = captured
                val nowTs = System.currentTimeMillis()
                if (stateBytes != null && stateBytes.isNotEmpty()) {
                    EmulatorSaveStore.saveAutoSaveStateBytes(context, item.id, rom.system, stateBytes, nowTs)
                }
                if (sramBytes != null && sramBytes.isNotEmpty()) {
                    EmulatorSaveStore.saveSramBytes(context, item.id, rom.system, sramBytes, nowTs)
                }
                if (server != null && ((stateBytes != null && stateBytes.isNotEmpty()) || (sramBytes != null && sramBytes.isNotEmpty()))) {
                    withTimeoutOrNull(3000L) {
                        val uploaded = LootStreamHostClient.uploadGameSavesBundle(
                            context = context,
                            server = server,
                            remoteItemId = item.remoteItemId ?: item.id,
                            syncKey = gameSyncKey,
                            title = item.title,
                            system = rom.system.id,
                            coreId = resolvedCore.id,
                            stateBytes = stateBytes,
                            stateUpdatedAt = nowTs,
                            sramBytes = sramBytes,
                            sramUpdatedAt = nowTs
                        )
                        if (uploaded) {
                            EmulatorSaveStore.markSyncedToHost(context, item.id, rom.system, nowTs)
                        }
                    }
                }
            }
            onClose()
        }
    }

    BackHandler { triggerExitWithAutoSave() }

    Surface(
        color = Color(0xFF050811),
        modifier = modifier
            .fillMaxSize()
            .testTag("game_emulator_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0A1022), Color(0xFF050811))))
                .statusBarsPadding()
        ) {
            EmulatorTopHudBar(
                title = item.title,
                system = effectiveSystem,
                activeCore = resolvedCore,
                isRetroArch = isRetroArch,
                connectedControllers = connectedControllers,
                connectedPhoneCount = connectedPhoneCount,
                isMultiplayerActive = netplayHostSession != null ||
                    connectedPhonePlayers.any { it.playerIndex == 1 } ||
                    controllerSlots.any { it.playerIndex == 1 } ||
                    enableP2Keyboard,
                netplayRoomCode = netplayHostSession?.room?.roomCode.orEmpty(),
                saveSyncStatusNote = saveSyncStatusNote,
                showTouchControls = showTouchControls,
                showPhoneQrCard = showPhoneQrCard,
                isMuted = isMuted,
                isCoreReady = isCoreReady,
                hasSaveFile = occupiedSlots.contains(activeSlot),
                isFastForwardActive = isFastForwardActive,
                isRewindActive = isRewindActive,
                onBack = { triggerExitWithAutoSave() },
                onToggleTouch = {
                    val next = !showTouchControls
                    showTouchControls = next
                    if (!isTelevisionDevice) {
                        preferences.emulatorShowTouchControls = next
                    }
                },
                onTogglePhoneQr = { showPhoneQrCard = !showPhoneQrCard },
                onOpenMultiplayer = { showMultiplayerDialog = true },
                onOpenControls = { showControlsDialog = true },
                onOpenRetroArchMenu = { showRetroArchMenu = true },
                onToggleFastForward = {
                    isFastForwardActive = !isFastForwardActive
                    webViewRef?.evaluateJavascript(
                        "window.__lsToggleFastForward && window.__lsToggleFastForward($isFastForwardActive, $fastForwardRatio);",
                        null
                    )
                    toastBanner = if (isFastForwardActive) "Fast-Forward ${fastForwardRatio}x" else "Normal speed"
                },
                onToggleRewind = {
                    isRewindActive = !isRewindActive
                    webViewRef?.evaluateJavascript(
                        "window.__lsToggleRewind && window.__lsToggleRewind($isRewindActive);",
                        null
                    )
                    toastBanner = if (isRewindActive) "Rewinding..." else "Rewind released"
                },
                onToggleMute = {
                    isMuted = !isMuted
                    webViewRef?.evaluateJavascript("window.__lsSetMuted && window.__lsSetMuted($isMuted);", null)
                },
                onSaveState = {
                    webViewRef?.evaluateJavascript("window.__lsSaveState && window.__lsSaveState($activeSlot);", null)
                },
                onLoadState = {
                    val rom = activeRom ?: return@EmulatorTopHudBar
                    val bytes = EmulatorSaveStore.loadStateBytes(context, item.id, rom.system, activeSlot)
                    if (bytes == null) {
                        toastBanner = "Slot ${activeSlot + 1} is empty"
                    } else {
                        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                        webViewRef?.evaluateJavascript("window.__lsLoadState && window.__lsLoadState('$b64');", null)
                        toastBanner = "Loaded Slot ${activeSlot + 1}"
                    }
                },
                onReset = {
                    webViewRef?.evaluateJavascript("window.__lsReset && window.__lsReset();", null)
                    toastBanner = "Console reset"
                }
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            ) {
                val isLandscape = maxWidth > maxHeight

                if (loadError != null) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Could Not Load ROM", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFF87171))
                            Text(loadError.orEmpty(), fontSize = 13.sp, color = Color(0xFFCBD5E1))
                            Button(onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF))) {
                                Text("Back to Library", color = Color(0xFF04101C), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else if (activeRom == null) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(color = Color(0xFF00E5FF))
                            Text(
                                text = if (item.sourceType == com.example.data.model.MediaSourceType.PC_HOST) {
                                    "Streaming ${effectiveSystem.label} ROM for ${resolvedCore.shortName}..."
                                } else {
                                    "Unpacking ${effectiveSystem.label} ROM for ${resolvedCore.shortName}..."
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                    }
                } else {
                    val stageModifier = if (isLandscape) {
                        Modifier
                            .align(Alignment.Center)
                            .fillMaxHeight()
                            .aspectRatio(4f / 3f, matchHeightConstraintsFirst = true)
                            .background(Color.Black)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .background(Color.Black)
                    }

                    val canvasContent: @Composable () -> Unit = {
                        Box(contentAlignment = Alignment.Center, modifier = stageModifier) {
                            key(resolvedCore.id, engineMode.id) {
                                RetroArchWebViewCanvas(
                                    itemId = item.id,
                                    rom = activeRom,
                                    activeCore = resolvedCore,
                                    engineMode = engineMode,
                                    shader = activeShader,
                                    fastForwardRatio = fastForwardRatio,
                                    rewindEnabled = rewindEnabled,
                                    initialSramBase64 = initialSramBase64,
                                    initialAutoSaveStateBase64 = initialAutoSaveStateBase64,
                                    initialCheats = cheats,
                                    onWebViewCreated = { webViewRef = it },
                                    onCoreReady = { resumedAutoSave ->
                                        isCoreReady = true
                                        if (resumedAutoSave) {
                                            toastBanner = saveSyncStatusNote.ifBlank { "Resumed synced save" }
                                        }
                                    },
                                    onBootError = { msg -> toastBanner = msg },
                                    onSaveStateReceived = { slot, bytes ->
                                        val nowTs = System.currentTimeMillis()
                                        val ok = EmulatorSaveStore.saveStateBytes(context, item.id, activeRom.system, bytes, slot, nowTs)
                                        if (ok) {
                                            occupiedSlots = EmulatorSaveStore.getOccupiedSlots(context, item.id, activeRom.system)
                                            if (server != null) {
                                                coroutineScope.launch {
                                                    val synced = LootStreamHostClient.uploadGameSavesBundle(
                                                        context = context,
                                                        server = server,
                                                        remoteItemId = item.remoteItemId ?: item.id,
                                                        syncKey = gameSyncKey,
                                                        title = item.title,
                                                        system = activeRom.system.id,
                                                        coreId = resolvedCore.id,
                                                        slots = mapOf(slot to (bytes to nowTs))
                                                    )
                                                    if (synced) {
                                                        EmulatorSaveStore.markSyncedToHost(context, item.id, activeRom.system, nowTs)
                                                        saveSyncStatusNote = "Slot ${slot + 1} synced"
                                                    }
                                                }
                                            }
                                        }
                                        toastBanner = if (ok) {
                                            if (server != null) "Saved & synced Slot ${slot + 1}" else "Saved to Slot ${slot + 1}"
                                        } else "Save failed"
                                    },
                                    onSramReceived = { bytes ->
                                        val nowTs = System.currentTimeMillis()
                                        if (EmulatorSaveStore.saveSramBytes(context, item.id, activeRom.system, bytes, nowTs)) {
                                            hasSramFile = true
                                            if (server != null) {
                                                coroutineScope.launch {
                                                    val synced = LootStreamHostClient.uploadGameSavesBundle(
                                                        context = context,
                                                        server = server,
                                                        remoteItemId = item.remoteItemId ?: item.id,
                                                        syncKey = gameSyncKey,
                                                        title = item.title,
                                                        system = activeRom.system.id,
                                                        coreId = resolvedCore.id,
                                                        sramBytes = bytes,
                                                        sramUpdatedAt = nowTs
                                                    )
                                                    if (synced) {
                                                        EmulatorSaveStore.markSyncedToHost(context, item.id, activeRom.system, nowTs)
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    onAutoSaveCaptured = { isExit, stateBytes, sramBytes ->
                                        if (isExit) {
                                            pendingExitDeferred?.complete(stateBytes to sramBytes)
                                        } else {
                                            coroutineScope.launch {
                                                val nowTs = System.currentTimeMillis()
                                                if (stateBytes != null && stateBytes.isNotEmpty()) {
                                                    EmulatorSaveStore.saveAutoSaveStateBytes(context, item.id, activeRom.system, stateBytes, nowTs)
                                                }
                                                if (sramBytes != null && sramBytes.isNotEmpty()) {
                                                    EmulatorSaveStore.saveSramBytes(context, item.id, activeRom.system, sramBytes, nowTs)
                                                }
                                                if (server != null && ((stateBytes != null && stateBytes.isNotEmpty()) || (sramBytes != null && sramBytes.isNotEmpty()))) {
                                                    val synced = LootStreamHostClient.uploadGameSavesBundle(
                                                        context = context,
                                                        server = server,
                                                        remoteItemId = item.remoteItemId ?: item.id,
                                                        syncKey = gameSyncKey,
                                                        title = item.title,
                                                        system = activeRom.system.id,
                                                        coreId = resolvedCore.id,
                                                        stateBytes = stateBytes,
                                                        stateUpdatedAt = nowTs,
                                                        sramBytes = sramBytes,
                                                        sramUpdatedAt = nowTs
                                                    )
                                                    if (synced) {
                                                        EmulatorSaveStore.markSyncedToHost(context, item.id, activeRom.system, nowTs)
                                                        saveSyncStatusNote = "Cloud auto-saved"
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    onVideoFrame = { jpegBytes ->
                                        bridgeServer?.updateLatestFrameJpeg(jpegBytes)
                                        if (netplayHostSession != null) {
                                            latestCapturedFrameRef.set(jpegBytes)
                                        }
                                    }
                                )
                            }
                            if (!isCoreReady) {
                                BootingOverlay(resolvedCore)
                            }
                        }
                    }

                    if (isLandscape) {
                        Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                            if (showPhoneQrCard) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    ) {
                                        canvasContent()
                                    }
                                    PhoneControllerQrPanel(
                                        system = activeRom.system,
                                        qrBitmap = qrImageBitmap,
                                        controllerUrl = qrControllerUrl,
                                        connectedPhoneCount = connectedPhoneCount,
                                        saveSyncStatusNote = saveSyncStatusNote,
                                        onHide = { showPhoneQrCard = false },
                                        modifier = Modifier
                                            .width(268.dp)
                                            .fillMaxHeight()
                                    )
                                }
                            } else {
                                canvasContent()
                            }
                            if (showTouchControls) {
                                VirtualGamepadDeck(
                                    system = activeRom.system,
                                    compactLandscape = true,
                                    opacity = touchOpacity,
                                    hapticsEnabled = hapticsEnabled,
                                    onButtonStateChange = ::sendButtonInput,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .padding(bottom = 12.dp)
                        ) {
                            canvasContent()
                            if (showTouchControls) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    VirtualGamepadDeck(
                                        system = activeRom.system,
                                        compactLandscape = false,
                                        opacity = touchOpacity,
                                        hapticsEnabled = hapticsEnabled,
                                        onButtonStateChange = ::sendButtonInput
                                    )
                                }
                            } else {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color(0xFF131D35),
                                        border = BorderStroke(1.dp, Color(0x4438BDF8)),
                                        modifier = Modifier.clickable {
                                            showTouchControls = true
                                            preferences.emulatorShowTouchControls = true
                                        }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                        ) {
                                            Icon(Icons.Default.TouchApp, contentDescription = null, tint = Color(0xFF00E5FF))
                                            Text(
                                                text = if (connectedControllers.isNotEmpty()) {
                                                    "Playing with ${connectedControllers.first()} • Tap to show on-screen pad"
                                                } else {
                                                    "Tap to show On-Screen Controller"
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isAutoSavingOnExit) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xAA050811))
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xF00F172A),
                            border = BorderStroke(1.dp, Color(0xAA00E5FF))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = Color(0xFF00E5FF),
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.4.dp
                                )
                                Text(
                                    text = if (server != null) "Auto-saving to host cache..." else "Auto-saving progress...",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                } else if (toastBanner != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xEE0F172A),
                        border = BorderStroke(1.dp, Color(0x8800E5FF)),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                    ) {
                        Text(
                            text = toastBanner.orEmpty(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF00E5FF),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }

    if (showControlsDialog) {
        EmulatorControlsConfigDialog(
            system = effectiveSystem,
            connectedControllers = connectedControllers,
            keyBinds = keyBinds,
            capturingButton = capturingButton,
            showTouchControls = showTouchControls,
            hapticsEnabled = hapticsEnabled,
            swapNintendoAB = swapNintendoAB,
            touchOpacity = touchOpacity,
            onStartCapture = { capturingButton = it },
            onResetDefaultBinds = {
                keyBinds = EmuButton.defaultKeyBinds()
                preferences.emulatorKeyBindsJson = EmuButton.serializeKeyBindsJson(keyBinds)
                capturingButton = null
            },
            onApplyWasdPreset = {
                keyBinds = EmuButton.wasdKeyBinds()
                preferences.emulatorKeyBindsJson = EmuButton.serializeKeyBindsJson(keyBinds)
                capturingButton = null
            },
            onToggleShowTouch = {
                showTouchControls = it
                preferences.emulatorShowTouchControls = it
            },
            onToggleHaptics = {
                hapticsEnabled = it
                preferences.emulatorHapticsEnabled = it
            },
            onToggleSwapAB = {
                swapNintendoAB = it
                preferences.emulatorSwapNintendoAB = it
            },
            onChangeTouchOpacity = {
                touchOpacity = it
                preferences.emulatorTouchOpacity = it
            },
            onDismiss = {
                capturingButton = null
                showControlsDialog = false
            }
        )
    }

    if (showRetroArchMenu) {
        RetroArchInGameQuickMenuDialog(
            system = effectiveSystem,
            activeCore = resolvedCore,
            activeShader = activeShader,
            activeSlot = activeSlot,
            occupiedSlots = occupiedSlots,
            hasSram = hasSramFile,
            fastForwardRatio = fastForwardRatio,
            isFastForwardActive = isFastForwardActive,
            isRewindActive = isRewindActive,
            cheats = cheats,
            onSelectCore = { core ->
                selectedCoreOverride = core
                if (core.system == RomSystem.NES) preferences.emulatorNesCore = core.id
                else preferences.emulatorSnesCore = core.id
                isCoreReady = false
                showRetroArchMenu = false
                toastBanner = "Reloading with ${core.shortName}..."
            },
            onSelectShader = { shader ->
                activeShader = shader
                preferences.emulatorShader = shader.id
                webViewRef?.evaluateJavascript("window.__lsSetShader && window.__lsSetShader('${shader.id}');", null)
                toastBanner = "Shader: ${shader.label}"
            },
            onSelectSlot = { slot ->
                activeSlot = slot
                preferences.emulatorSaveSlot = slot
            },
            onSaveToSlot = { slot ->
                activeSlot = slot
                preferences.emulatorSaveSlot = slot
                webViewRef?.evaluateJavascript("window.__lsSaveState && window.__lsSaveState($slot);", null)
                showRetroArchMenu = false
            },
            onLoadFromSlot = { slot ->
                val rom = activeRom ?: return@RetroArchInGameQuickMenuDialog
                val bytes = EmulatorSaveStore.loadStateBytes(context, item.id, rom.system, slot)
                if (bytes != null) {
                    val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    webViewRef?.evaluateJavascript("window.__lsLoadState && window.__lsLoadState('$b64');", null)
                    toastBanner = "Loaded Slot ${slot + 1}"
                    showRetroArchMenu = false
                }
            },
            onToggleFastForward = {
                isFastForwardActive = !isFastForwardActive
                webViewRef?.evaluateJavascript(
                    "window.__lsToggleFastForward && window.__lsToggleFastForward($isFastForwardActive, $fastForwardRatio);",
                    null
                )
            },
            onChangeFfRatio = { ratio ->
                fastForwardRatio = ratio
                preferences.emulatorFastForwardRatio = ratio
                webViewRef?.evaluateJavascript(
                    "window.__lsToggleFastForward && window.__lsToggleFastForward($isFastForwardActive, $ratio);",
                    null
                )
            },
            onToggleRewind = {
                isRewindActive = !isRewindActive
                webViewRef?.evaluateJavascript("window.__lsToggleRewind && window.__lsToggleRewind($isRewindActive);", null)
            },
            onOpenNativeQuickMenu = {
                webViewRef?.evaluateJavascript("window.__lsToggleMenu && window.__lsToggleMenu(true);", null)
            },
            onUpdateCheats = { updated ->
                cheats = updated
                EmulatorSaveStore.saveCheats(context, item.id, updated)
                val literal = cheatsToJsArrayLiteral(updated)
                webViewRef?.evaluateJavascript("window.__lsApplyCheats && window.__lsApplyCheats($literal);", null)
            },
            onDismiss = { showRetroArchMenu = false }
        )
    }

    if (showMultiplayerDialog) {
        EmulatorMultiplayerDialog(
            gameTitle = item.title,
            system = effectiveSystem,
            server = server,
            connectedPhonePlayers = connectedPhonePlayers,
            qrTargetPlayer = qrTargetPlayer,
            qrControllerUrl = qrControllerUrl,
            qrBitmap = qrImageBitmap,
            controllerSlots = controllerSlots,
            enableP2Keyboard = enableP2Keyboard,
            netplayHostSession = netplayHostSession,
            netplayGuestName = netplayGuestName,
            netplayHasGuest = netplayHasGuest,
            isCreatingNetplayRoom = isCreatingNetplayRoom,
            netplayError = netplayError,
            onSelectQrTargetPlayer = { qrTargetPlayer = it },
            onSwapControllers = { ControllerInputDispatcher.swapControllerPlayers() },
            onAssignController = { devId, pIdx -> ControllerInputDispatcher.assignControllerToPlayer(devId, pIdx) },
            onToggleP2Keyboard = { enableP2Keyboard = it },
            onStartHostNetplayRoom = {
                val srv = server ?: return@EmulatorMultiplayerDialog
                coroutineScope.launch {
                    isCreatingNetplayRoom = true
                    netplayError = null
                    NetplayHostClient.createRoom(
                        context = context,
                        server = srv,
                        itemId = item.remoteItemId ?: item.id,
                        title = item.title,
                        system = effectiveSystem.id,
                        coreId = resolvedCore.id,
                        hostName = "${android.os.Build.MODEL}".trim().ifBlank { "Player 1" }
                    ).onSuccess { created ->
                        netplayHostSession = created
                        netplayHasGuest = false
                        netplayGuestName = ""
                        toastBanner = "2P Room ${created.room.roomCode} Ready!"
                    }.onFailure { err ->
                        netplayError = err.message ?: "Unable to create 2P room"
                    }
                    isCreatingNetplayRoom = false
                }
            },
            onStopHostNetplayRoom = {
                val activeSess = netplayHostSession
                netplayHostSession = null
                netplayHasGuest = false
                netplayGuestName = ""
                if (activeSess != null && server != null) {
                    coroutineScope.launch {
                        NetplayHostClient.leaveRoom(
                            context = context,
                            server = server,
                            baseUrl = activeSess.baseUrl,
                            roomCode = activeSess.room.roomCode,
                            roomToken = activeSess.hostToken
                        )
                    }
                }
            },
            onDismiss = { showMultiplayerDialog = false }
        )
    }
}

@Composable
private fun BootingOverlay(core: LibretroCore) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xBB050811))
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(color = Color(0xFF00E5FF), modifier = Modifier.size(30.dp))
            Text(
                text = "Booting ${core.displayName}...",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

@Composable
private fun PhoneControllerQrPanel(
    system: RomSystem,
    qrBitmap: ImageBitmap?,
    controllerUrl: String,
    connectedPhoneCount: Int,
    saveSyncStatusNote: String,
    onHide: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xEC0F172A),
        border = BorderStroke(
            width = 1.5.dp,
            color = if (connectedPhoneCount > 0) Color(0x8800FF87) else Color(0x8800E5FF)
        ),
        modifier = modifier.testTag("phone_controller_qr_panel")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "PHONE CONTROLLER",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF00E5FF),
                        letterSpacing = 0.8.sp
                    )
                }
                Text(
                    text = "Scan QR to play ${system.label} on your phone while watching on TV",
                    fontSize = 11.sp,
                    color = Color(0xFFCBD5E1),
                    textAlign = TextAlign.Center,
                    lineHeight = 15.sp
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(vertical = 6.dp)
                    .sizeIn(maxWidth = 168.dp, maxHeight = 168.dp)
                    .aspectRatio(1f)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(8.dp)) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "Scan QR code to open phone controller",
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

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (connectedPhoneCount > 0) Color(0x2200FF87) else Color(0x22F59E0B),
                    border = BorderStroke(
                        1.dp,
                        if (connectedPhoneCount > 0) Color(0x8800FF87) else Color(0x88F59E0B)
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (connectedPhoneCount > 0) Color(0xFF00FF87) else Color(0xFFF59E0B))
                        )
                        Text(
                            text = if (connectedPhoneCount > 0) {
                                "$connectedPhoneCount Phone Connected"
                            } else {
                                "Waiting for phone scan..."
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (connectedPhoneCount > 0) Color(0xFF00FF87) else Color(0xFFFBBF24)
                        )
                    }
                }

                if (controllerUrl.isNotBlank()) {
                    Text(
                        text = controllerUrl.substringBefore("&"),
                        fontSize = 10.sp,
                        color = Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                if (saveSyncStatusNote.isNotBlank()) {
                    Text(
                        text = saveSyncStatusNote,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF38BDF8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = onHide,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                    modifier = Modifier.fillMaxWidth().testTag("hide_phone_qr_button")
                ) {
                    Text(
                        text = if (connectedPhoneCount > 0) "Minimize QR (Expand Game)" else "Hide QR Panel",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

private fun resolvedCoreIdHint(
    system: RomSystem,
    engineMode: EmulationEngineMode,
    preferences: AppPreferences
): String {
    return if (engineMode == EmulationEngineMode.BASIC) {
        if (system == RomSystem.SNES) LibretroCore.SNES9X.id else LibretroCore.FCEUMM.id
    } else {
        if (system == RomSystem.SNES) preferences.emulatorSnesCore else preferences.emulatorNesCore
    }
}

@Composable
private fun EmulatorTopHudBar(
    title: String,
    system: RomSystem,
    activeCore: LibretroCore,
    isRetroArch: Boolean,
    connectedControllers: List<String>,
    connectedPhoneCount: Int,
    isMultiplayerActive: Boolean,
    netplayRoomCode: String,
    saveSyncStatusNote: String,
    showTouchControls: Boolean,
    showPhoneQrCard: Boolean,
    isMuted: Boolean,
    isCoreReady: Boolean,
    hasSaveFile: Boolean,
    isFastForwardActive: Boolean,
    isRewindActive: Boolean,
    onBack: () -> Unit,
    onToggleTouch: () -> Unit,
    onTogglePhoneQr: () -> Unit,
    onOpenMultiplayer: () -> Unit,
    onOpenControls: () -> Unit,
    onOpenRetroArchMenu: () -> Unit,
    onToggleFastForward: () -> Unit,
    onToggleRewind: () -> Unit,
    onToggleMute: () -> Unit,
    onSaveState: () -> Unit,
    onLoadState: () -> Unit,
    onReset: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xDD0B1120))
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("emu_close_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close emulator", tint = Color.White)
        }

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

        Spacer(modifier = Modifier.width(6.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(if (isRetroArch) activeCore.shortName else "Basic (${activeCore.shortName})")
                    if (connectedPhoneCount > 0) append(" • Phone Pad Connected")
                    else if (connectedControllers.isNotEmpty()) append(" • ${connectedControllers.first()}")
                    else if (saveSyncStatusNote.isNotBlank()) append(" • $saveSyncStatusNote")
                },
                fontSize = 10.sp,
                color = if (connectedPhoneCount > 0) Color(0xFF00FF87) else if (isRetroArch) Color(0xFF00E5FF) else Color(0xFF94A3B8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isRetroArch) {
            IconButton(onClick = onToggleFastForward, enabled = isCoreReady, modifier = Modifier.testTag("emu_ff_button")) {
                Icon(
                    Icons.Default.FastForward,
                    contentDescription = "Fast forward",
                    tint = if (isFastForwardActive) Color(0xFFF59E0B) else if (isCoreReady) Color.White else Color(0xFF475569),
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(onClick = onToggleRewind, enabled = isCoreReady, modifier = Modifier.testTag("emu_rewind_button")) {
                Icon(
                    Icons.Default.FastRewind,
                    contentDescription = "Rewind",
                    tint = if (isRewindActive) Color(0xFF00E5FF) else if (isCoreReady) Color.White else Color(0xFF475569),
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(onClick = onOpenRetroArchMenu, modifier = Modifier.testTag("emu_retroarch_menu_button")) {
                Icon(
                    Icons.Default.Memory,
                    contentDescription = "RetroArch Quick Menu",
                    tint = Color(0xFF00E5FF),
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        IconButton(onClick = onOpenMultiplayer, modifier = Modifier.testTag("emu_multiplayer_button")) {
            Icon(
                Icons.Default.Groups,
                contentDescription = "2-Player Multiplayer",
                tint = if (isMultiplayerActive) Color(0xFF00FF87) else Color(0xFFC084FC),
                modifier = Modifier.size(20.dp)
            )
        }

        IconButton(onClick = onTogglePhoneQr, modifier = Modifier.testTag("emu_qr_controller_button")) {
            Icon(
                Icons.Default.QrCode2,
                contentDescription = "Phone QR Controller",
                tint = if (connectedPhoneCount > 0) Color(0xFF00FF87) else if (showPhoneQrCard) Color(0xFF00E5FF) else Color(0xFF94A3B8),
                modifier = Modifier.size(19.dp)
            )
        }

        IconButton(onClick = onToggleTouch, modifier = Modifier.testTag("emu_toggle_touch")) {
            Icon(
                if (showTouchControls) Icons.Default.TouchApp else Icons.Default.Gamepad,
                contentDescription = "Toggle on-screen controller",
                tint = if (showTouchControls) Color(0xFF00E5FF) else Color(0xFF94A3B8),
                modifier = Modifier.size(19.dp)
            )
        }

        IconButton(onClick = onOpenControls, modifier = Modifier.testTag("emu_open_controls")) {
            Icon(Icons.Default.Tune, contentDescription = "Key binds & controller settings", tint = Color.White, modifier = Modifier.size(19.dp))
        }

        IconButton(onClick = onToggleMute, modifier = Modifier.testTag("emu_mute_button")) {
            Icon(
                if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (isMuted) "Unmute" else "Mute",
                tint = if (isMuted) Color(0xFFF87171) else Color.White,
                modifier = Modifier.size(19.dp)
            )
        }

        IconButton(onClick = onSaveState, enabled = isCoreReady, modifier = Modifier.testTag("emu_save_state")) {
            Icon(Icons.Default.Save, contentDescription = "Save state", tint = if (isCoreReady) Color(0xFF00FF87) else Color(0xFF475569), modifier = Modifier.size(19.dp))
        }

        IconButton(onClick = onLoadState, enabled = isCoreReady && hasSaveFile, modifier = Modifier.testTag("emu_load_state")) {
            Icon(
                Icons.Default.Download,
                contentDescription = "Load state",
                tint = if (isCoreReady && hasSaveFile) Color(0xFF38BDF8) else Color(0xFF475569),
                modifier = Modifier.size(19.dp)
            )
        }

        IconButton(onClick = onReset, enabled = isCoreReady, modifier = Modifier.testTag("emu_reset_button")) {
            Icon(Icons.Default.Refresh, contentDescription = "Reset console", tint = if (isCoreReady) Color.White else Color(0xFF475569), modifier = Modifier.size(19.dp))
        }
    }
}
