package com.example.emulator

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class ConnectedPhoneClient(
    val clientId: String,
    val playerIndex: Int,
    val lastSeenMs: Long
)

internal class RemoteGamepadBridgeServer(
    private val gameTitle: String,
    private val system: RomSystem,
    private val defaultPlayerIndex: Int = 1,
    private val onButtonState: (playerIndex: Int, retroId: Int, pressed: Boolean) -> Unit,
    private val onRemoteAction: (action: String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val activeClients = ConcurrentHashMap<String, ConnectedPhoneClient>()
    private val latestFrameJpeg = AtomicReference<ByteArray?>(null)
    private val latestFrameTimestamp = AtomicReference<Long>(0L)

    private val _connectedClientsCount = MutableStateFlow(0)
    val connectedClientsCount: StateFlow<Int> = _connectedClientsCount.asStateFlow()

    private val _connectedPlayers = MutableStateFlow<List<ConnectedPhoneClient>>(emptyList())
    val connectedPlayers: StateFlow<List<ConnectedPhoneClient>> = _connectedPlayers.asStateFlow()

    val sessionId: String = buildSessionToken()
    var listenPort: Int = 0
        private set
    var controllerUrl: String = ""
        private set

    fun start(): String {
        if (running.get() && controllerUrl.isNotBlank()) return controllerUrl
        val ss = ServerSocket(0)
        serverSocket = ss
        listenPort = ss.localPort
        val ip = resolveLocalLanIpv4()
        val pNum = (defaultPlayerIndex.coerceIn(0, 1)) + 1
        controllerUrl = "http://$ip:$listenPort/controller?s=$sessionId&sys=${system.id}&p=$pNum"
        running.set(true)

        executor.execute {
            while (running.get()) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                executor.execute { handleClient(client) }
            }
        }
        return controllerUrl
    }

    fun controllerUrlForPlayer(playerIndex: Int): String {
        val base = controllerUrl.substringBefore("&p=")
        if (base.isBlank()) return ""
        val pNum = playerIndex.coerceIn(0, 1) + 1
        return "$base&p=$pNum"
    }

    fun updateLatestFrameJpeg(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        latestFrameJpeg.set(bytes)
        latestFrameTimestamp.set(System.currentTimeMillis())
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { executor.shutdownNow() }
        activeClients.clear()
        latestFrameJpeg.set(null)
        _connectedPlayers.value = emptyList()
        _connectedClientsCount.value = 0
    }

    private fun refreshClientCount() {
        val cutoff = System.currentTimeMillis() - 12_000L
        activeClients.entries.removeIf { it.value.lastSeenMs < cutoff }
        val list = activeClients.values.sortedBy { it.playerIndex }
        _connectedPlayers.value = list
        _connectedClientsCount.value = list.size
    }

    private fun markClientActive(clientKey: String, playerIndex: Int) {
        if (clientKey.isNotBlank()) {
            val clamped = playerIndex.coerceIn(0, 1)
            activeClients[clientKey] = ConnectedPhoneClient(
                clientId = clientKey,
                playerIndex = clamped,
                lastSeenMs = System.currentTimeMillis()
            )
            refreshClientCount()
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.soTimeout = 4000
                val input = BufferedInputStream(sock.getInputStream())
                val headerBytes = ByteArrayOutputStream()
                var match = 0
                while (headerBytes.size() < 16_384) {
                    val b = input.read()
                    if (b == -1) break
                    headerBytes.write(b)
                    match = when (match) {
                        0 -> if (b == '\r'.code) 1 else 0
                        1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                        2 -> if (b == '\r'.code) 3 else 0
                        3 -> if (b == '\n'.code) 4 else if (b == '\r'.code) 1 else 0
                        else -> 0
                    }
                    if (match == 4) break
                }
                val rawHeader = headerBytes.toString(Charsets.UTF_8.name())
                val lines = rawHeader.split("\r\n")
                if (lines.isEmpty()) return
                val requestLineParts = lines.first().split(" ")
                if (requestLineParts.size < 2) return
                val method = requestLineParts[0].uppercase()
                val rawTarget = requestLineParts[1]
                val path = rawTarget.substringBefore("?")
                val query = parseQueryString(rawTarget.substringAfter("?", ""))

                var contentLength = 0
                for (i in 1 until lines.size) {
                    val line = lines[i]
                    val colon = line.indexOf(':')
                    if (colon > 0 && line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                        contentLength = line.substring(colon + 1).trim().toIntOrNull()?.coerceIn(0, 65_536) ?: 0
                    }
                }
                val body = if (contentLength > 0) {
                    val buf = ByteArray(contentLength)
                    var readTotal = 0
                    while (readTotal < contentLength) {
                        val n = input.read(buf, readTotal, contentLength - readTotal)
                        if (n <= 0) break
                        readTotal += n
                    }
                    String(buf, 0, readTotal, Charsets.UTF_8)
                } else ""

                val remoteIp = sock.inetAddress?.hostAddress ?: "phone"

                when {
                    method == "OPTIONS" -> writeHttp(sock, 204, "text/plain", ByteArray(0))
                    method == "GET" && (path == "/" || path == "/controller" || path == "/gamepad") -> {
                        val token = query["s"].orEmpty()
                        if (token != sessionId) {
                            writeJson(sock, 403, JSONObject().put("error", "Invalid session token"))
                            return
                        }
                        val requestedPlayer = ((query["p"]?.toIntOrNull() ?: (defaultPlayerIndex + 1)) - 1).coerceIn(0, 1)
                        markClientActive(query["cid"]?.ifBlank { remoteIp } ?: remoteIp, requestedPlayer)
                        val html = buildPhoneControllerHtml(gameTitle, system, sessionId, requestedPlayer)
                        writeHttp(sock, 200, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
                    }
                    method == "GET" && path == "/frame.jpg" -> {
                        val token = query["s"].orEmpty()
                        if (token != sessionId) {
                            writeJson(sock, 403, JSONObject().put("error", "Invalid session token"))
                            return
                        }
                        val jpeg = latestFrameJpeg.get()
                        if (jpeg != null && jpeg.isNotEmpty()) {
                            writeHttp(sock, 200, "image/jpeg", jpeg)
                        } else {
                            writeHttp(sock, 204, "image/jpeg", ByteArray(0))
                        }
                    }
                    method == "GET" && path == "/ping" -> {
                        val token = query["s"].orEmpty()
                        if (token != sessionId) {
                            writeJson(sock, 403, JSONObject().put("error", "Invalid session token"))
                            return
                        }
                        val pIdx = query["player"]?.toIntOrNull()?.coerceIn(0, 1) ?: defaultPlayerIndex.coerceIn(0, 1)
                        markClientActive(query["cid"]?.ifBlank { remoteIp } ?: remoteIp, pIdx)
                        val p1Count = activeClients.values.count { it.playerIndex == 0 }
                        val p2Count = activeClients.values.count { it.playerIndex == 1 }
                        writeJson(
                            sock,
                            200,
                            JSONObject()
                                .put("ok", true)
                                .put("title", gameTitle)
                                .put("system", system.id)
                                .put("clients", _connectedClientsCount.value)
                                .put("p1Count", p1Count)
                                .put("p2Count", p2Count)
                                .put("hasVideo", latestFrameJpeg.get() != null)
                        )
                    }
                    method == "POST" && path == "/input" -> {
                        val obj = runCatching { JSONObject(body) }.getOrNull()
                        if (obj == null || obj.optString("s") != sessionId) {
                            writeJson(sock, 403, JSONObject().put("error", "Unauthorized session"))
                            return
                        }
                        val topPlayer = obj.optInt("player", defaultPlayerIndex).coerceIn(0, 1)
                        markClientActive(obj.optString("cid").ifBlank { remoteIp }, topPlayer)
                        val events: JSONArray? = obj.optJSONArray("events")
                        if (events != null) {
                            for (i in 0 until events.length()) {
                                val ev = events.optJSONObject(i) ?: continue
                                val btnId = ev.optInt("btn", -1)
                                val pressed = ev.optBoolean("down", false)
                                val evPlayer = ev.optInt("player", topPlayer).coerceIn(0, 1)
                                if (btnId in 0..15) onButtonState(evPlayer, btnId, pressed)
                            }
                        } else {
                            val btnId = obj.optInt("btn", -1)
                            val pressed = obj.optBoolean("down", false)
                            if (btnId in 0..15) onButtonState(topPlayer, btnId, pressed)
                        }
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    method == "POST" && path == "/action" -> {
                        val obj = runCatching { JSONObject(body) }.getOrNull()
                        if (obj == null || obj.optString("s") != sessionId) {
                            writeJson(sock, 403, JSONObject().put("error", "Unauthorized session"))
                            return
                        }
                        val topPlayer = obj.optInt("player", defaultPlayerIndex).coerceIn(0, 1)
                        markClientActive(obj.optString("cid").ifBlank { remoteIp }, topPlayer)
                        val action = obj.optString("action", "")
                        if (action.isNotBlank()) onRemoteAction(action)
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    else -> writeJson(sock, 404, JSONObject().put("error", "Not found"))
                }
            }
        }
    }

    private fun writeJson(sock: Socket, status: Int, json: JSONObject) {
        writeHttp(sock, status, "application/json; charset=utf-8", json.toString().toByteArray(Charsets.UTF_8))
    }

    private fun writeHttp(sock: Socket, status: Int, contentType: String, payload: ByteArray) {
        val statusText = when (status) {
            200 -> "OK"
            204 -> "No Content"
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "OK"
        }
        val headers = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${payload.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out = sock.getOutputStream()
        out.write(headers.toByteArray(Charsets.US_ASCII))
        if (payload.isNotEmpty()) out.write(payload)
        out.flush()
    }

    companion object {
        private fun buildSessionToken(): String {
            val rnd = SecureRandom()
            val bytes = ByteArray(8)
            rnd.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        private fun parseQueryString(qs: String): Map<String, String> {
            if (qs.isBlank()) return emptyMap()
            return qs.split("&").mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) null
                else {
                    val k = part.substring(0, eq)
                    val rawV = part.substring(eq + 1)
                    val v = runCatching { URLDecoder.decode(rawV, "UTF-8") }.getOrDefault(rawV)
                    k to v
                }
            }.toMap()
        }

        fun resolveLocalLanIpv4(): String {
            val candidates = mutableListOf<Pair<Int, String>>()
            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
                while (ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                    val name = iface.name.lowercase()
                    if (name.contains("tun") || name.contains("rmnet") || name.contains("dummy")) continue
                    val priority = when {
                        name.startsWith("wlan") -> 0
                        name.startsWith("eth") -> 1
                        else -> 2
                    }
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            candidates.add(priority to (addr.hostAddress ?: ""))
                        }
                    }
                }
            }
            return candidates.sortedBy { it.first }.firstOrNull { it.second.isNotBlank() }?.second ?: "127.0.0.1"
        }

        internal fun buildPhoneControllerHtml(
            title: String,
            system: RomSystem,
            sessionId: String,
            initialPlayerIndex: Int = 1
        ): String = com.example.emulator.buildPhoneControllerHtml(
            gameTitle = title,
            system = system,
            sessionId = sessionId,
            initialPlayerIndex = initialPlayerIndex
        )
    }
}

private fun buildPhoneControllerHtml(
    gameTitle: String,
    system: RomSystem,
    sessionId: String,
    initialPlayerIndex: Int
): String {
    val safeTitle = gameTitle
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
    val isSnes = system == RomSystem.SNES
    val pInit = initialPlayerIndex.coerceIn(0, 1)
    val shoulderHtml = if (isSnes) {
        """
        <div class="shoulders">
          <button class="pill-btn shoulder" data-btn="10">L</button>
          <button class="pill-btn shoulder" data-btn="11">R</button>
        </div>
        """.trimIndent()
    } else ""

    val faceButtonsHtml = if (isSnes) {
        """
        <div class="face-pad snes" id="face-pad">
          <div class="face-btn btn-x" data-btn="9">X</div>
          <div class="face-btn btn-y" data-btn="1">Y</div>
          <div class="face-btn btn-a" data-btn="8">A</div>
          <div class="face-btn btn-b" data-btn="0">B</div>
        </div>
        """.trimIndent()
    } else {
        """
        <div class="face-pad nes" id="face-pad">
          <div class="face-btn nes-b" data-btn="0">B</div>
          <div class="face-btn nes-a" data-btn="8">A</div>
        </div>
        """.trimIndent()
    }

    return """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover" />
<title>LootStream 2P Controller</title>
<style>
  * { box-sizing: border-box; user-select: none; -webkit-user-select: none; -webkit-touch-callout: none; }
  html, body {
    margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden;
    background: radial-gradient(circle at top, #13203d 0%, #070b14 70%);
    color: #fff; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    touch-action: none;
  }
  .deck {
    display: flex; flex-direction: column; justify-content: space-between;
    width: 100%; height: 100%; padding: max(8px, env(safe-area-inset-top)) max(12px, env(safe-area-inset-right)) max(10px, env(safe-area-inset-bottom)) max(12px, env(safe-area-inset-left));
    gap: 6px;
  }
  .topbar {
    display: flex; align-items: center; justify-content: space-between; gap: 8px;
    background: rgba(15, 23, 42, 0.88); border: 1px solid rgba(56, 189, 248, 0.35);
    border-radius: 14px; padding: 6px 10px; flex-wrap: wrap;
  }
  .title-wrap { display: flex; align-items: center; gap: 7px; min-width: 0; flex: 1; }
  .badge {
    font-size: 10px; font-weight: 900; padding: 3px 7px; border-radius: 7px;
    background: ${if (isSnes) "#6D28D9" else "#DC2626"}; letter-spacing: 0.6px; flex-shrink: 0;
  }
  .game-title {
    font-size: 12px; font-weight: 800; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
  }
  .top-actions { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
  .slot-seg {
    display: inline-flex; background: rgba(7, 11, 20, 0.9); border-radius: 999px; padding: 2px;
    border: 1px solid rgba(148, 163, 184, 0.3);
  }
  .slot-btn {
    border: none; background: transparent; color: #94a3b8; font-size: 11px; font-weight: 900;
    padding: 5px 10px; border-radius: 999px; cursor: pointer;
  }
  .slot-btn.active-p1 { background: #00E5FF; color: #04101C; }
  .slot-btn.active-p2 { background: #C084FC; color: #1A062E; }
  .status-dot { width: 8px; height: 8px; border-radius: 50%; background: #00FF87; box-shadow: 0 0 8px #00FF87; }
  .status-dot.offline { background: #F59E0B; box-shadow: 0 0 8px #F59E0B; }
  .action-btn {
    border: 1px solid rgba(148, 163, 184, 0.35); background: rgba(30, 41, 59, 0.9);
    color: #fff; font-size: 11px; font-weight: 800; padding: 6px 10px; border-radius: 999px;
  }
  .action-btn.active { border-color: #00E5FF; background: rgba(0, 229, 255, 0.2); color: #00E5FF; }
  .screen-mirror-wrap {
    display: none; justify-content: center; align-items: center;
    background: #000; border: 1.5px solid rgba(192, 132, 252, 0.55); border-radius: 12px;
    overflow: hidden; max-height: 34vh; min-height: 110px; position: relative;
  }
  .screen-mirror-wrap.open { display: flex; }
  .screen-mirror-img {
    max-width: 100%; max-height: 33vh; object-fit: contain; image-rendering: pixelated;
  }
  .screen-tag {
    position: absolute; top: 6px; left: 8px; font-size: 9px; font-weight: 900;
    background: rgba(15, 23, 42, 0.85); color: #C084FC; padding: 2px 7px; border-radius: 999px;
    border: 1px solid rgba(192, 132, 252, 0.5);
  }
  .shoulders { display: flex; justify-content: space-between; gap: 16px; padding: 0 6px; }
  .pill-btn {
    border: 1.5px solid rgba(148, 163, 184, 0.45); background: rgba(30, 41, 59, 0.88);
    color: #fff; font-weight: 900; border-radius: 16px; display: flex; align-items: center; justify-content: center;
    transition: transform 0.04s ease, background 0.06s ease;
  }
  .pill-btn.shoulder { width: 32%; max-width: 160px; height: 42px; font-size: 14px; letter-spacing: 1px; }
  .pill-btn.pressed { background: rgba(0, 229, 255, 0.45); border-color: #00E5FF; transform: scale(0.96); }
  .main-row {
    display: flex; align-items: center; justify-content: space-between; flex: 1; gap: 10px; padding: 0 4px;
    min-height: 0;
  }
  .dpad {
    position: relative; width: min(38vw, 178px); height: min(38vw, 178px); border-radius: 50%;
    background: rgba(15, 23, 42, 0.72); border: 1.5px solid rgba(56, 189, 248, 0.4);
    flex-shrink: 0;
  }
  .dpad-arm-v, .dpad-arm-h {
    position: absolute; background: #1E293B; border-radius: 12px;
  }
  .dpad-arm-v { width: 34%; height: 82%; left: 33%; top: 9%; }
  .dpad-arm-h { width: 82%; height: 34%; left: 9%; top: 33%; }
  .dpad-hl {
    position: absolute; border-radius: 10px; background: #00E5FF; opacity: 0; transition: opacity 0.05s;
  }
  .dpad-hl.on { opacity: 1; }
  .hl-up { width: 28%; height: 34%; left: 36%; top: 11%; }
  .hl-down { width: 28%; height: 34%; left: 36%; bottom: 11%; }
  .hl-left { width: 34%; height: 28%; left: 11%; top: 36%; }
  .hl-right { width: 34%; height: 28%; right: 11%; top: 36%; }
  .dpad-pivot {
    position: absolute; width: 22%; height: 22%; left: 39%; top: 39%;
    border-radius: 50%; background: #0B1220;
  }
  .center-pills {
    display: flex; flex-direction: column; align-items: center; gap: 10px; align-self: flex-end; padding-bottom: 6px;
  }
  .center-row { display: flex; gap: 8px; }
  .sys-pill { width: 66px; height: 36px; font-size: 10px; letter-spacing: 0.7px; }
  .face-pad {
    position: relative; width: min(40vw, 184px); height: min(40vw, 184px);
    border-radius: 28px; background: rgba(15, 23, 42, 0.65); border: 1.5px solid rgba(168, 85, 247, 0.4);
    flex-shrink: 0;
  }
  .face-btn {
    position: absolute; border-radius: 50%; display: flex; align-items: center; justify-content: center;
    font-weight: 900; color: #fff; border: 2px solid rgba(255,255,255,0.35);
    box-shadow: 0 4px 12px rgba(0,0,0,0.45); transition: transform 0.04s ease, filter 0.05s ease;
  }
  .face-btn.pressed { transform: scale(0.92); filter: brightness(1.35); border-color: #fff; }
  .face-pad.nes .face-btn { width: 42%; height: 42%; font-size: 20px; background: linear-gradient(180deg, #EF4444, #B91C1C); }
  .face-pad.nes .nes-b { left: 9%; top: 38%; }
  .face-pad.nes .nes-a { right: 9%; top: 20%; }
  .face-pad.snes .face-btn { width: 33%; height: 33%; font-size: 16px; }
  .face-pad.snes .btn-x { left: 33.5%; top: 6%; background: linear-gradient(180deg, #6366F1, #4338CA); }
  .face-pad.snes .btn-y { left: 6%; top: 33.5%; background: linear-gradient(180deg, #6366F1, #4338CA); }
  .face-pad.snes .btn-a { right: 6%; top: 33.5%; background: linear-gradient(180deg, #9333EA, #6D28D9); }
  .face-pad.snes .btn-b { left: 33.5%; bottom: 6%; background: linear-gradient(180deg, #9333EA, #6D28D9); }
  .hint { text-align: center; font-size: 10px; color: #94a3b8; }
</style>
</head>
<body>
  <div class="deck">
    <div class="topbar">
      <div class="title-wrap">
        <span class="status-dot" id="status-dot"></span>
        <span class="badge">${system.label}</span>
        <span class="game-title">$safeTitle</span>
      </div>
      <div class="top-actions">
        <div class="slot-seg" role="group" aria-label="Player slot">
          <button class="slot-btn" id="slot-p1" type="button">P1</button>
          <button class="slot-btn" id="slot-p2" type="button">P2</button>
        </div>
        <button class="action-btn" id="screen-btn" type="button">Screen</button>
        <button class="action-btn" id="save-btn" type="button">Save</button>
        <button class="action-btn" id="fs-btn" type="button">Full</button>
      </div>
    </div>

    <div class="screen-mirror-wrap" id="screen-wrap">
      <span class="screen-tag" id="screen-tag">LIVE 2P MIRROR</span>
      <img class="screen-mirror-img" id="screen-img" alt="Live game screen" />
    </div>

    $shoulderHtml

    <div class="main-row">
      <div class="dpad" id="dpad">
        <div class="dpad-arm-v"></div>
        <div class="dpad-arm-h"></div>
        <div class="dpad-hl hl-up" id="hl-up"></div>
        <div class="dpad-hl hl-down" id="hl-down"></div>
        <div class="dpad-hl hl-left" id="hl-left"></div>
        <div class="dpad-hl hl-right" id="hl-right"></div>
        <div class="dpad-pivot"></div>
      </div>

      <div class="center-pills">
        <div class="center-row">
          <button class="pill-btn sys-pill" data-btn="2">SELECT</button>
          <button class="pill-btn sys-pill" data-btn="3">START</button>
        </div>
      </div>

      $faceButtonsHtml
    </div>

    <div class="hint" id="hint-text">Connected as Player ${pInit + 1} · Touch, Keyboard, or Bluetooth Pad ready</div>
  </div>

<script>
(function() {
  var SESSION = ${JSONObject.quote(sessionId)};
  var CLIENT_ID = "ph_" + Math.random().toString(36).slice(2, 10);
  var activePlayer = $pInit;
  var dot = document.getElementById("status-dot");
  var hintText = document.getElementById("hint-text");
  var slotP1 = document.getElementById("slot-p1");
  var slotP2 = document.getElementById("slot-p2");
  var screenBtn = document.getElementById("screen-btn");
  var screenWrap = document.getElementById("screen-wrap");
  var screenImg = document.getElementById("screen-img");
  var screenEnabled = false;
  var screenTimer = null;
  var pressedMap = {};

  function updateSlotUi() {
    slotP1.className = "slot-btn" + (activePlayer === 0 ? " active-p1" : "");
    slotP2.className = "slot-btn" + (activePlayer === 1 ? " active-p2" : "");
    hintText.textContent = "Playing as Player " + (activePlayer + 1) + " · Touch, Keyboard, or Gamepad ready";
  }

  function releaseAllHeld() {
    var evs = [];
    Object.keys(pressedMap).forEach(function(k) {
      if (pressedMap[k]) {
        pressedMap[k] = false;
        evs.push({ btn: Number(k), down: false, player: activePlayer });
      }
    });
    if (evs.length) sendEvents(evs);
  }

  slotP1.addEventListener("click", function() {
    if (activePlayer === 0) return;
    releaseAllHeld();
    activePlayer = 0;
    updateSlotUi();
  });
  slotP2.addEventListener("click", function() {
    if (activePlayer === 1) return;
    releaseAllHeld();
    activePlayer = 1;
    updateSlotUi();
  });
  updateSlotUi();

  function vib() {
    try { if (navigator.vibrate) navigator.vibrate(10); } catch (e) {}
  }

  function sendEvents(events) {
    if (!events.length) return;
    fetch("/input", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ s: SESSION, cid: CLIENT_ID, player: activePlayer, events: events }),
      keepalive: true
    }).then(function(r) {
      dot.classList.toggle("offline", !r.ok);
    }).catch(function() {
      dot.classList.add("offline");
    });
  }

  function setBtn(btnId, down) {
    var prev = !!pressedMap[btnId];
    if (prev === !!down) return;
    pressedMap[btnId] = !!down;
    if (down) vib();
    sendEvents([{ btn: btnId, down: !!down, player: activePlayer }]);
  }

  // Live screen mirror toggle
  function refreshMirrorFrame() {
    if (!screenEnabled) return;
    var nextImg = new Image();
    nextImg.onload = function() {
      screenImg.src = nextImg.src;
      if (screenEnabled) screenTimer = setTimeout(refreshMirrorFrame, 65);
    };
    nextImg.onerror = function() {
      if (screenEnabled) screenTimer = setTimeout(refreshMirrorFrame, 250);
    };
    nextImg.src = "/frame.jpg?s=" + encodeURIComponent(SESSION) + "&t=" + Date.now();
  }

  screenBtn.addEventListener("click", function() {
    screenEnabled = !screenEnabled;
    screenBtn.classList.toggle("active", screenEnabled);
    screenWrap.classList.toggle("open", screenEnabled);
    if (screenTimer) { clearTimeout(screenTimer); screenTimer = null; }
    if (screenEnabled) refreshMirrorFrame();
  });

  // Pill buttons (L, R, SELECT, START)
  document.querySelectorAll(".pill-btn[data-btn]").forEach(function(el) {
    var btnId = Number(el.getAttribute("data-btn"));
    function onDown(e) { e.preventDefault(); el.classList.add("pressed"); setBtn(btnId, true); }
    function onUp(e) { e.preventDefault(); el.classList.remove("pressed"); setBtn(btnId, false); }
    el.addEventListener("pointerdown", onDown);
    el.addEventListener("pointerup", onUp);
    el.addEventListener("pointercancel", onUp);
    el.addEventListener("pointerleave", onUp);
  });

  // Multi-touch sliding D-Pad
  var dpad = document.getElementById("dpad");
  var hlMap = {
    4: document.getElementById("hl-up"),
    5: document.getElementById("hl-down"),
    6: document.getElementById("hl-left"),
    7: document.getElementById("hl-right")
  };
  var dpadPointers = {};
  function updateDpad() {
    var rect = dpad.getBoundingClientRect();
    var cx = rect.left + rect.width / 2;
    var cy = rect.top + rect.height / 2;
    var dead = Math.min(rect.width, rect.height) * 0.13;
    var active = { 4: false, 5: false, 6: false, 7: false };
    Object.keys(dpadPointers).forEach(function(pid) {
      var pt = dpadPointers[pid];
      var dx = pt.x - cx;
      var dy = pt.y - cy;
      if (dx < -dead && Math.abs(dx) >= Math.abs(dy) * 0.45) active[6] = true;
      if (dx > dead && Math.abs(dx) >= Math.abs(dy) * 0.45) active[7] = true;
      if (dy < -dead && Math.abs(dy) >= Math.abs(dx) * 0.45) active[4] = true;
      if (dy > dead && Math.abs(dy) >= Math.abs(dx) * 0.45) active[5] = true;
    });
    var changed = [];
    [4, 5, 6, 7].forEach(function(id) {
      var now = !!active[id];
      if (hlMap[id]) hlMap[id].classList.toggle("on", now);
      if (!!pressedMap[id] !== now) {
        pressedMap[id] = now;
        changed.push({ btn: id, down: now, player: activePlayer });
        if (now) vib();
      }
    });
    if (changed.length) sendEvents(changed);
  }
  dpad.addEventListener("pointerdown", function(e) {
    e.preventDefault();
    dpad.setPointerCapture(e.pointerId);
    dpadPointers[e.pointerId] = { x: e.clientX, y: e.clientY };
    updateDpad();
  });
  dpad.addEventListener("pointermove", function(e) {
    if (!dpadPointers[e.pointerId]) return;
    e.preventDefault();
    dpadPointers[e.pointerId] = { x: e.clientX, y: e.clientY };
    updateDpad();
  });
  function endDpad(e) {
    if (!dpadPointers[e.pointerId]) return;
    delete dpadPointers[e.pointerId];
    updateDpad();
  }
  dpad.addEventListener("pointerup", endDpad);
  dpad.addEventListener("pointercancel", endDpad);

  // Multi-touch Face Pad
  var facePad = document.getElementById("face-pad");
  var faceEls = Array.prototype.slice.call(facePad.querySelectorAll(".face-btn[data-btn]"));
  var facePointers = {};
  function updateFace() {
    var active = {};
    faceEls.forEach(function(el) { active[Number(el.getAttribute("data-btn"))] = false; });
    Object.keys(facePointers).forEach(function(pid) {
      var pt = facePointers[pid];
      faceEls.forEach(function(el) {
        var r = el.getBoundingClientRect();
        var bx = r.left + r.width / 2;
        var by = r.top + r.height / 2;
        var hitR = Math.max(r.width, r.height) * 0.68;
        var dx = pt.x - bx;
        var dy = pt.y - by;
        if (dx * dx + dy * dy <= hitR * hitR) {
          active[Number(el.getAttribute("data-btn"))] = true;
        }
      });
    });
    var changed = [];
    faceEls.forEach(function(el) {
      var id = Number(el.getAttribute("data-btn"));
      var now = !!active[id];
      el.classList.toggle("pressed", now);
      if (!!pressedMap[id] !== now) {
        pressedMap[id] = now;
        changed.push({ btn: id, down: now, player: activePlayer });
        if (now) vib();
      }
    });
    if (changed.length) sendEvents(changed);
  }
  facePad.addEventListener("pointerdown", function(e) {
    e.preventDefault();
    facePad.setPointerCapture(e.pointerId);
    facePointers[e.pointerId] = { x: e.clientX, y: e.clientY };
    updateFace();
  });
  facePad.addEventListener("pointermove", function(e) {
    if (!facePointers[e.pointerId]) return;
    e.preventDefault();
    facePointers[e.pointerId] = { x: e.clientX, y: e.clientY };
    updateFace();
  });
  function endFace(e) {
    if (!facePointers[e.pointerId]) return;
    delete facePointers[e.pointerId];
    updateFace();
  }
  facePad.addEventListener("pointerup", endFace);
  facePad.addEventListener("pointercancel", endFace);

  // Keyboard support if Player 2 opens the URL on a laptop/tablet with keyboard
  var keyToRetro = {
    ArrowUp: 4, KeyW: 4,
    ArrowDown: 5, KeyS: 5,
    ArrowLeft: 6, KeyA: 6,
    ArrowRight: 7, KeyD: 7,
    KeyZ: 8, KeyK: 8,
    KeyX: 0, KeyJ: 0,
    KeyC: 9, KeyI: 9,
    KeyV: 1, KeyU: 1,
    KeyQ: 10, KeyE: 11,
    Enter: 3, ShiftRight: 2, ShiftLeft: 2, Space: 2
  };
  window.addEventListener("keydown", function(e) {
    var id = keyToRetro[e.code];
    if (id === undefined) return;
    e.preventDefault();
    if (!e.repeat) setBtn(id, true);
  });
  window.addEventListener("keyup", function(e) {
    var id = keyToRetro[e.code];
    if (id === undefined) return;
    e.preventDefault();
    setBtn(id, false);
  });

  // HTML5 Bluetooth/USB Gamepad support on Player 2's browser
  var gpPrev = {};
  function pollGp() {
    try {
      var pads = navigator.getGamepads ? navigator.getGamepads() : [];
      var pad = null;
      for (var i = 0; i < pads.length; i++) {
        if (pads[i] && pads[i].connected) { pad = pads[i]; break; }
      }
      if (pad) {
        var b = pad.buttons || [];
        var ax = pad.axes || [];
        var st = {
          0: !!(b[0] && b[0].pressed),
          8: !!(b[1] && b[1].pressed),
          1: !!(b[2] && b[2].pressed),
          9: !!(b[3] && b[3].pressed),
          10: !!(b[4] && b[4].pressed),
          11: !!(b[5] && b[5].pressed),
          2: !!(b[8] && b[8].pressed),
          3: !!(b[9] && b[9].pressed),
          4: !!(b[12] && b[12].pressed) || (ax[1] || 0) < -0.45,
          5: !!(b[13] && b[13].pressed) || (ax[1] || 0) > 0.45,
          6: !!(b[14] && b[14].pressed) || (ax[0] || 0) < -0.45,
          7: !!(b[15] && b[15].pressed) || (ax[0] || 0) > 0.45
        };
        var evs = [];
        Object.keys(st).forEach(function(k) {
          var id = Number(k);
          if (!!gpPrev[id] !== st[id]) {
            gpPrev[id] = st[id];
            evs.push({ btn: id, down: st[id], player: activePlayer });
          }
        });
        if (evs.length) sendEvents(evs);
      }
    } catch (e) {}
    requestAnimationFrame(pollGp);
  }
  requestAnimationFrame(pollGp);

  document.getElementById("save-btn").addEventListener("click", function() {
    vib();
    fetch("/action", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ s: SESSION, cid: CLIENT_ID, player: activePlayer, action: "save" })
    });
  });

  document.getElementById("fs-btn").addEventListener("click", function() {
    try {
      if (!document.fullscreenElement && document.documentElement.requestFullscreen) {
        document.documentElement.requestFullscreen();
      } else if (document.exitFullscreen) {
        document.exitFullscreen();
      }
    } catch (e) {}
  });

  setInterval(function() {
    fetch("/ping?s=" + encodeURIComponent(SESSION) + "&cid=" + encodeURIComponent(CLIENT_ID) + "&player=" + activePlayer)
      .then(function(r) { dot.classList.toggle("offline", !r.ok); })
      .catch(function() { dot.classList.add("offline"); });
  }, 3500);
})();
</script>
</body>
</html>
    """.trimIndent()
}
