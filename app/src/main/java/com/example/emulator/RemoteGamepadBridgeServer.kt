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
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal class RemoteGamepadBridgeServer(
    private val gameTitle: String,
    private val system: RomSystem,
    private val onButtonState: (retroId: Int, pressed: Boolean) -> Unit,
    private val onRemoteAction: (action: String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val activeClients = ConcurrentHashMap<String, Long>()

    private val _connectedClientsCount = MutableStateFlow(0)
    val connectedClientsCount: StateFlow<Int> = _connectedClientsCount.asStateFlow()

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
        controllerUrl = "http://$ip:$listenPort/controller?s=$sessionId&sys=${system.id}"
        running.set(true)

        executor.execute {
            while (running.get()) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                executor.execute { handleClient(client) }
            }
        }
        return controllerUrl
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { executor.shutdownNow() }
        activeClients.clear()
        _connectedClientsCount.value = 0
    }

    private fun refreshClientCount() {
        val cutoff = System.currentTimeMillis() - 12_000L
        activeClients.entries.removeIf { it.value < cutoff }
        _connectedClientsCount.value = activeClients.size
    }

    private fun markClientActive(clientKey: String) {
        if (clientKey.isNotBlank()) {
            activeClients[clientKey] = System.currentTimeMillis()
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
                        markClientActive(query["cid"]?.ifBlank { remoteIp } ?: remoteIp)
                        val html = buildPhoneControllerHtml(gameTitle, system, sessionId)
                        writeHttp(sock, 200, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
                    }
                    method == "GET" && path == "/ping" -> {
                        val token = query["s"].orEmpty()
                        if (token != sessionId) {
                            writeJson(sock, 403, JSONObject().put("error", "Invalid session token"))
                            return
                        }
                        markClientActive(query["cid"]?.ifBlank { remoteIp } ?: remoteIp)
                        writeJson(
                            sock,
                            200,
                            JSONObject()
                                .put("ok", true)
                                .put("title", gameTitle)
                                .put("system", system.id)
                                .put("clients", _connectedClientsCount.value)
                        )
                    }
                    method == "POST" && path == "/input" -> {
                        val obj = runCatching { JSONObject(body) }.getOrNull()
                        if (obj == null || obj.optString("s") != sessionId) {
                            writeJson(sock, 403, JSONObject().put("error", "Unauthorized session"))
                            return
                        }
                        markClientActive(obj.optString("cid").ifBlank { remoteIp })
                        val events: JSONArray? = obj.optJSONArray("events")
                        if (events != null) {
                            for (i in 0 until events.length()) {
                                val ev = events.optJSONObject(i) ?: continue
                                val btnId = ev.optInt("btn", -1)
                                val pressed = ev.optBoolean("down", false)
                                if (btnId in 0..15) onButtonState(btnId, pressed)
                            }
                        } else {
                            val btnId = obj.optInt("btn", -1)
                            val pressed = obj.optBoolean("down", false)
                            if (btnId in 0..15) onButtonState(btnId, pressed)
                        }
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    method == "POST" && path == "/action" -> {
                        val obj = runCatching { JSONObject(body) }.getOrNull()
                        if (obj == null || obj.optString("s") != sessionId) {
                            writeJson(sock, 403, JSONObject().put("error", "Unauthorized session"))
                            return
                        }
                        markClientActive(obj.optString("cid").ifBlank { remoteIp })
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
                    val v = android.net.Uri.decode(part.substring(eq + 1))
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
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            val host = addr.hostAddress ?: continue
                            if (addr.isSiteLocalAddress) {
                                candidates.add(priority to host)
                            } else {
                                candidates.add((priority + 10) to host)
                            }
                        }
                    }
                }
            }
            return candidates.minByOrNull { it.first }?.second ?: "127.0.0.1"
        }

        fun buildPhoneControllerHtml(title: String, system: RomSystem, sessionId: String): String {
            val escTitle = title
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
            val isSnes = system == RomSystem.SNES
            val sysLabel = system.label
            val sessionJson = JSONObject.quote(sessionId)

            return """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover" />
<title>$escTitle — TV Controller</title>
<style>
  :root {
    --bg: #070B16;
    --panel: #111930;
    --cyan: #00E5FF;
    --green: #00FF87;
    --violet: #B066FF;
    --red: #EF4444;
    --text: #F8FAFC;
    --muted: #94A3B8;
  }
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; user-select: none; -webkit-user-select: none; }
  html, body {
    margin: 0; padding: 0; width: 100%; height: 100%;
    background: radial-gradient(circle at 50% 10%, #142245 0%, #070B16 70%);
    color: var(--text); font-family: system-ui, -apple-system, sans-serif;
    overflow: hidden; touch-action: none;
  }
  .shell {
    display: flex; flex-direction: column; width: 100%; height: 100%;
    padding: max(8px, env(safe-area-inset-top)) max(12px, env(safe-area-inset-right)) max(10px, env(safe-area-inset-bottom)) max(12px, env(safe-area-inset-left));
    gap: 8px;
  }
  .topbar {
    display: flex; align-items: center; justify-content: space-between; gap: 8px;
    background: rgba(15, 23, 42, 0.85); border: 1px solid rgba(56, 189, 248, 0.35);
    border-radius: 14px; padding: 8px 12px; flex-shrink: 0;
  }
  .badge {
    font-size: 11px; font-weight: 900; letter-spacing: 0.08em; padding: 3px 8px;
    border-radius: 8px; background: ${if (isSnes) "#6D28D9" else "#DC2626"}; color: #fff;
  }
  .game-title {
    flex: 1; font-size: 13px; font-weight: 700; white-space: nowrap;
    overflow: hidden; text-overflow: ellipsis;
  }
  .status-pill {
    font-size: 11px; font-weight: 700; color: var(--green);
    padding: 3px 8px; border-radius: 999px; background: rgba(0, 255, 135, 0.14);
    border: 1px solid rgba(0, 255, 135, 0.35); white-space: nowrap;
  }
  .action-chip {
    background: rgba(0, 229, 255, 0.16); color: var(--cyan);
    border: 1px solid rgba(0, 229, 255, 0.45); border-radius: 10px;
    padding: 6px 10px; font-size: 11px; font-weight: 800; cursor: pointer;
  }
  .shoulders {
    display: flex; justify-content: space-between; gap: 16px; flex-shrink: 0;
  }
  .shoulder-btn {
    flex: 1; max-width: 170px; height: 42px; border-radius: 12px;
    background: linear-gradient(180deg, #1E293B, #0F172A);
    border: 2px solid rgba(148, 163, 184, 0.45); color: #E2E8F0;
    font-size: 15px; font-weight: 900; display: flex; align-items: center; justify-content: center;
  }
  .shoulder-btn.pressed {
    background: rgba(0, 229, 255, 0.28); border-color: var(--cyan); color: #fff; transform: scale(0.96);
  }
  .pad-stage {
    flex: 1; display: flex; align-items: center; justify-content: space-between;
    gap: 10px; min-height: 0;
  }
  .dpad-wrap {
    width: min(44vw, 220px); height: min(44vw, 220px);
    position: relative; display: grid; grid-template-columns: repeat(3, 1fr);
    grid-template-rows: repeat(3, 1fr); gap: 6px; padding: 6px;
    background: radial-gradient(circle, rgba(30,41,59,0.72), rgba(15,23,42,0.9));
    border-radius: 50%; border: 2px solid rgba(56, 189, 248, 0.3);
  }
  .dpad-btn {
    border-radius: 14px; background: #1E293B; border: 1.5px solid #475569;
    color: #E2E8F0; font-size: 20px; font-weight: 900;
    display: flex; align-items: center; justify-content: center;
  }
  .dpad-btn.pressed {
    background: var(--cyan); color: #04101C; border-color: #fff; box-shadow: 0 0 18px rgba(0,229,255,0.65);
  }
  .dpad-center {
    border-radius: 50%; background: #0B1120; border: 1px solid #334155;
  }
  .center-stack {
    display: flex; flex-direction: column; align-items: center; justify-content: flex-end;
    gap: 12px; align-self: flex-end; padding-bottom: 12px;
  }
  .meta-btn {
    min-width: 78px; height: 34px; border-radius: 999px;
    background: #1E293B; border: 1.5px solid #64748B; color: #F1F5F9;
    font-size: 11px; font-weight: 900; letter-spacing: 0.08em;
    display: flex; align-items: center; justify-content: center;
  }
  .meta-btn.pressed { background: var(--green); color: #05130B; border-color: #fff; }
  .face-wrap {
    width: min(44vw, 220px); height: min(44vw, 220px);
    display: grid; grid-template-columns: repeat(3, 1fr); grid-template-rows: repeat(3, 1fr);
    gap: 6px; align-items: center; justify-items: center;
  }
  .face-btn {
    width: 100%; height: 100%; max-width: 74px; max-height: 74px;
    border-radius: 50%; border: 2px solid rgba(255,255,255,0.28);
    font-size: 20px; font-weight: 900; color: #fff;
    display: flex; align-items: center; justify-content: center;
    box-shadow: 0 4px 12px rgba(0,0,0,0.45);
  }
  .face-btn.pressed { transform: scale(0.92); filter: brightness(1.3); border-color: #fff; }
  .btn-a { background: #DC2626; }
  .btn-b { background: #EAB308; color: #111827; }
  .btn-x { background: #2563EB; }
  .btn-y { background: #16A34A; }
  .rotate-tip {
    text-align: center; font-size: 11px; color: var(--muted); flex-shrink: 0;
  }
  @media (orientation: landscape) {
    .rotate-tip { display: none; }
    .dpad-wrap, .face-wrap { width: min(36vh, 210px); height: min(36vh, 210px); }
    .center-stack { flex-direction: row; padding-bottom: 6px; }
  }
</style>
</head>
<body>
<div class="shell">
  <div class="topbar">
    <span class="badge">$sysLabel</span>
    <span class="game-title">$escTitle</span>
    <span class="status-pill" id="statusPill">Connecting...</span>
    <button class="action-chip" id="saveBtn">SAVE</button>
  </div>

  ${if (isSnes) """
  <div class="shoulders">
    <div class="shoulder-btn" data-btn="10">L</div>
    <div class="shoulder-btn" data-btn="11">R</div>
  </div>
  """ else ""}

  <div class="pad-stage">
    <div class="dpad-wrap" id="dpad">
      <div></div>
      <div class="dpad-btn" data-btn="4">▲</div>
      <div></div>
      <div class="dpad-btn" data-btn="6">◀</div>
      <div class="dpad-center"></div>
      <div class="dpad-btn" data-btn="7">▶</div>
      <div></div>
      <div class="dpad-btn" data-btn="5">▼</div>
      <div></div>
    </div>

    <div class="center-stack">
      <div class="meta-btn" data-btn="2">SELECT</div>
      <div class="meta-btn" data-btn="3">START</div>
    </div>

    <div class="face-wrap">
      ${if (isSnes) """
      <div></div>
      <div class="face-btn btn-x" data-btn="9">X</div>
      <div></div>
      <div class="face-btn btn-y" data-btn="1">Y</div>
      <div></div>
      <div class="face-btn btn-a" data-btn="8">A</div>
      <div></div>
      <div class="face-btn btn-b" data-btn="0">B</div>
      <div></div>
      """ else """
      <div></div><div></div><div></div>
      <div class="face-btn btn-b" data-btn="0">B</div>
      <div></div>
      <div class="face-btn btn-a" data-btn="8">A</div>
      <div></div><div></div><div></div>
      """}
    </div>
  </div>
  <div class="rotate-tip">Rotate phone sideways for classic landscape gamepad ergonomics</div>
</div>

<script>
(function() {
  var sessionId = $sessionJson;
  var cid = 'p_' + Math.random().toString(36).slice(2, 10);
  var activeButtons = {};
  var pointerButtons = {};
  var statusEl = document.getElementById('statusPill');

  function sendInput(btn, down) {
    if (!!activeButtons[btn] === !!down) return;
    activeButtons[btn] = !!down;
    var el = document.querySelector('[data-btn="' + btn + '"]');
    if (el) el.classList.toggle('pressed', !!down);
    if (down && navigator.vibrate) { try { navigator.vibrate(12); } catch(e) {} }
    fetch('/input', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ s: sessionId, cid: cid, btn: Number(btn), down: !!down }),
      keepalive: true
    }).catch(function(){});
  }

  function releasePointer(pid) {
    var prev = pointerButtons[pid];
    if (prev !== undefined) {
      delete pointerButtons[pid];
      var stillHeld = Object.keys(pointerButtons).some(function(k) { return pointerButtons[k] === prev; });
      if (!stillHeld) sendInput(prev, false);
    }
  }

  function findBtnAt(x, y) {
    var target = document.elementFromPoint(x, y);
    while (target && target !== document.body) {
      if (target.dataset && target.dataset.btn !== undefined) return target.dataset.btn;
      target = target.parentElement;
    }
    return null;
  }

  document.addEventListener('pointerdown', function(e) {
    var btn = findBtnAt(e.clientX, e.clientY);
    if (btn !== null) {
      e.preventDefault();
      pointerButtons[e.pointerId] = btn;
      sendInput(btn, true);
    }
  }, { passive: false });

  document.addEventListener('pointermove', function(e) {
    if (pointerButtons[e.pointerId] === undefined) return;
    e.preventDefault();
    var btn = findBtnAt(e.clientX, e.clientY);
    var prev = pointerButtons[e.pointerId];
    if (btn !== prev) {
      releasePointer(e.pointerId);
      if (btn !== null) {
        pointerButtons[e.pointerId] = btn;
        sendInput(btn, true);
      }
    }
  }, { passive: false });

  document.addEventListener('pointerup', function(e) { releasePointer(e.pointerId); });
  document.addEventListener('pointercancel', function(e) { releasePointer(e.pointerId); });

  document.getElementById('saveBtn').addEventListener('click', function() {
    fetch('/action', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ s: sessionId, cid: cid, action: 'save' })
    }).then(function() {
      statusEl.textContent = 'Save Synced!';
    }).catch(function(){});
  });

  function ping() {
    fetch('/ping?s=' + encodeURIComponent(sessionId) + '&cid=' + encodeURIComponent(cid), { cache: 'no-store' })
      .then(function(r) { return r.json(); })
      .then(function(d) {
        if (d && d.ok) {
          statusEl.textContent = 'Connected to TV';
          statusEl.style.color = '#00FF87';
        }
      })
      .catch(function() {
        statusEl.textContent = 'Reconnecting...';
        statusEl.style.color = '#FBBF24';
      });
  }
  ping();
  setInterval(ping, 4000);
})();
</script>
</body>
</html>
            """.trimIndent()
        }
    }
}
