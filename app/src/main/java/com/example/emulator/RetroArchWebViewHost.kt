package com.example.emulator

import android.annotation.SuppressLint
import android.net.Uri
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

private const val LOCAL_ORIGIN = "https://lootstream.local"

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun RetroArchWebViewCanvas(
    itemId: String,
    rom: LoadedRomData,
    activeCore: LibretroCore,
    engineMode: EmulationEngineMode,
    shader: RetroArchShader,
    fastForwardRatio: String,
    rewindEnabled: Boolean,
    initialSramBase64: String,
    initialAutoSaveStateBase64: String,
    initialCheats: List<CheatCodeEntry>,
    onWebViewCreated: (WebView) -> Unit,
    onCoreReady: (resumedAutoSave: Boolean) -> Unit,
    onBootError: (String) -> Unit,
    onSaveStateReceived: (slot: Int, bytes: ByteArray) -> Unit,
    onSramReceived: (bytes: ByteArray) -> Unit,
    onAutoSaveCaptured: (isExit: Boolean, stateBytes: ByteArray?, sramBytes: ByteArray?) -> Unit,
    onVideoFrame: ((ByteArray) -> Unit)? = null
) {
    val context = LocalContext.current
    val assetManager = context.assets
    val latestOnVideoFrame by rememberUpdatedState(onVideoFrame)

    val safeCartridgePath = remember(rom) {
        val cleanExt = rom.system.romExt
        "/rom/cartridge.$cleanExt"
    }

    val htmlPage = remember(
        rom,
        activeCore,
        engineMode,
        shader,
        fastForwardRatio,
        rewindEnabled,
        initialSramBase64,
        initialAutoSaveStateBase64
    ) {
        buildRetroArchEmulatorHtml(
            itemId = itemId,
            rom = rom,
            cartridgeUrl = "$LOCAL_ORIGIN$safeCartridgePath",
            activeCore = activeCore,
            engineMode = engineMode,
            initialShader = shader,
            fastForwardRatio = fastForwardRatio,
            rewindEnabled = rewindEnabled,
            initialSramBase64 = initialSramBase64,
            initialAutoSaveStateBase64 = initialAutoSaveStateBase64,
            initialCheats = initialCheats
        )
    }

    var webViewInstance: WebView? = remember { null }

    DisposableEffect(rom.fileName, rom.bytes.size, activeCore.id, engineMode.id) {
        onDispose {
            webViewInstance?.apply {
                stopLoading()
                loadUrl("about:blank")
                removeJavascriptInterface("AndroidHost")
                destroy()
            }
            webViewInstance = null
        }
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                isFocusable = false
                isFocusableInTouchMode = false

                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.allowFileAccess = false

                webChromeClient = WebChromeClient()

                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onReady(resumedAutoSave: Boolean) {
                            post { onCoreReady(resumedAutoSave) }
                        }

                        @JavascriptInterface
                        fun onError(message: String) {
                            post { onBootError(message) }
                        }

                        @JavascriptInterface
                        fun onSaveState(slot: Int, base64Data: String) {
                            val decoded = runCatching { Base64.decode(base64Data, Base64.DEFAULT) }.getOrNull()
                            if (decoded != null && decoded.isNotEmpty()) {
                                post { onSaveStateReceived(slot, decoded) }
                            }
                        }

                        @JavascriptInterface
                        fun onSaveSram(base64Data: String) {
                            val decoded = runCatching { Base64.decode(base64Data, Base64.DEFAULT) }.getOrNull()
                            if (decoded != null && decoded.isNotEmpty()) {
                                post { onSramReceived(decoded) }
                            }
                        }

                        @JavascriptInterface
                        fun onAutoSaveCaptured(isExit: Boolean, stateBase64: String, sramBase64: String) {
                            val stateBytes = if (stateBase64.isNotBlank()) {
                                runCatching { Base64.decode(stateBase64, Base64.DEFAULT) }.getOrNull()
                            } else null
                            val sramBytes = if (sramBase64.isNotBlank()) {
                                runCatching { Base64.decode(sramBase64, Base64.DEFAULT) }.getOrNull()
                            } else null
                            post { onAutoSaveCaptured(isExit, stateBytes, sramBytes) }
                        }

                        @JavascriptInterface
                        fun onVideoFrame(base64Jpeg: String) {
                            val cb = latestOnVideoFrame ?: return
                            if (base64Jpeg.isBlank()) return
                            val decoded = runCatching { Base64.decode(base64Jpeg, Base64.DEFAULT) }.getOrNull()
                            if (decoded != null && decoded.isNotEmpty()) {
                                cb(decoded)
                            }
                        }
                    },
                    "AndroidHost"
                )

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val url = request?.url ?: return null
                        if (!url.host.equals("lootstream.local", ignoreCase = true)) {
                            return super.shouldInterceptRequest(view, request)
                        }
                        val path = (url.path ?: "/").removePrefix("/")
                        val headers = mapOf("Access-Control-Allow-Origin" to "*")

                        if (path == "play.html") {
                            return WebResourceResponse(
                                "text/html",
                                "utf-8",
                                200,
                                "OK",
                                headers,
                                ByteArrayInputStream(htmlPage.toByteArray(Charsets.UTF_8))
                            )
                        }

                        if (path == safeCartridgePath.removePrefix("/")) {
                            return WebResourceResponse(
                                "application/octet-stream",
                                null,
                                200,
                                "OK",
                                headers,
                                ByteArrayInputStream(rom.bytes)
                            )
                        }

                        val sanitized = Uri.parse("/$path").path?.removePrefix("/")?.removePrefix("emulator/").orEmpty()
                        if (sanitized.isEmpty() || sanitized.contains("..")) {
                            return WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                404,
                                "Not Found",
                                headers,
                                ByteArrayInputStream(ByteArray(0))
                            )
                        }

                        val mime = when {
                            sanitized.endsWith(".js") -> "application/javascript"
                            sanitized.endsWith(".css") -> "text/css"
                            sanitized.endsWith(".json") -> "application/json"
                            else -> "application/octet-stream"
                        }

                        return runCatching {
                            val stream = assetManager.open("emulator/$sanitized")
                            WebResourceResponse(
                                mime,
                                if (mime.startsWith("text/") || mime.endsWith("json") || mime.endsWith("javascript")) "utf-8" else null,
                                200,
                                "OK",
                                headers,
                                stream
                            )
                        }.getOrElse {
                            WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                404,
                                "Not Found",
                                headers,
                                ByteArrayInputStream(ByteArray(0))
                            )
                        }
                    }
                }

                webViewInstance = this
                onWebViewCreated(this)
                loadUrl("$LOCAL_ORIGIN/play.html")
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

internal fun cheatsToJsArrayLiteral(cheats: List<CheatCodeEntry>): String {
    val outer = JSONArray()
    cheats.forEach { ch ->
        outer.put(
            JSONArray().apply {
                put(ch.description.ifBlank { "Cheat" })
                put(ch.code)
                put(ch.enabled)
            }
        )
    }
    return outer.toString()
}

private fun buildRetroArchEmulatorHtml(
    itemId: String,
    rom: LoadedRomData,
    cartridgeUrl: String,
    activeCore: LibretroCore,
    engineMode: EmulationEngineMode,
    initialShader: RetroArchShader,
    fastForwardRatio: String,
    rewindEnabled: Boolean,
    initialSramBase64: String,
    initialAutoSaveStateBase64: String,
    initialCheats: List<CheatCodeEntry>
): String {
    val isRetroArch = engineMode == EmulationEngineMode.RETROARCH
    val titleLiteral = JSONObject.quote(rom.title)
    val gameIdLiteral = JSONObject.quote("ls_" + itemId.replace(Regex("[^a-zA-Z0-9_-]"), "_"))
    val coreLiteral = JSONObject.quote(activeCore.id)
    val romUrlLiteral = JSONObject.quote(cartridgeUrl)
    val shaderLiteral = JSONObject.quote(if (isRetroArch) initialShader.id else "disabled")
    val ffRatioLiteral = JSONObject.quote(fastForwardRatio)
    val rewindLiteral = JSONObject.quote(if (isRetroArch && rewindEnabled) "enabled" else "disabled")
    val sramLiteral = JSONObject.quote(initialSramBase64)
    val autoStateLiteral = JSONObject.quote(initialAutoSaveStateBase64)
    val cheatsArrayLiteral = cheatsToJsArrayLiteral(if (isRetroArch) initialCheats else emptyList())

    return """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
          <base href="$LOCAL_ORIGIN/" />
          <link rel="stylesheet" href="$LOCAL_ORIGIN/emulator.min.css" />
          <style>
            html, body {
              margin: 0; padding: 0; width: 100%; height: 100%;
              background: #000; overflow: hidden; touch-action: none;
            }
            #game { width: 100%; height: 100%; }
            .ejs_virtualGamepad_parent, .ejs_virtualGamepad_open, .ejs_menu_bar {
              display: none !important;
            }
          </style>
        </head>
        <body>
          <div id="game"></div>
          <script>
            (function() {
              try {
                var origGetContext = HTMLCanvasElement.prototype.getContext;
                HTMLCanvasElement.prototype.getContext = function(type, attrs) {
                  if (type === 'webgl' || type === 'webgl2' || type === 'experimental-webgl') {
                    var merged = Object.assign({}, attrs || {}, { preserveDrawingBuffer: true });
                    return origGetContext.call(this, type, merged);
                  }
                  return origGetContext.call(this, type, attrs);
                };
              } catch (e) {}
            })();
          </script>
          <script src="$LOCAL_ORIGIN/emulator.min.js"></script>
          <script>
            (function() {
              var notifiedReady = false;
              var coreStarted = false;
              function notifyReady(resumedAuto) {
                if (notifiedReady) return;
                notifiedReady = true;
                try { if (window.AndroidHost) window.AndroidHost.onReady(!!resumedAuto); } catch(e) {}
              }

              function bytesToBase64(bytes) {
                var u8 = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
                var chunks = [];
                for (var i = 0; i < u8.length; i += 8192) {
                  chunks.push(String.fromCharCode.apply(null, u8.subarray(i, i + 8192)));
                }
                return btoa(chunks.join(''));
              }

              var filePaths = {
                'version.json': '$LOCAL_ORIGIN/version.json',
                'extractzip.js': '$LOCAL_ORIGIN/compression/extractzip.js',
                'extract7z.js': '$LOCAL_ORIGIN/compression/extract7z.js',
                'fceumm.json': '$LOCAL_ORIGIN/cores/reports/fceumm.json',
                'nestopia.json': '$LOCAL_ORIGIN/cores/reports/nestopia.json',
                'snes9x.json': '$LOCAL_ORIGIN/cores/reports/snes9x.json',
                'fceumm-wasm.data': '$LOCAL_ORIGIN/cores/fceumm-legacy-wasm.data',
                'fceumm-legacy-wasm.data': '$LOCAL_ORIGIN/cores/fceumm-legacy-wasm.data',
                'nestopia-wasm.data': '$LOCAL_ORIGIN/cores/nestopia-legacy-wasm.data',
                'nestopia-legacy-wasm.data': '$LOCAL_ORIGIN/cores/nestopia-legacy-wasm.data',
                'snes9x-wasm.data': '$LOCAL_ORIGIN/cores/snes9x-legacy-wasm.data',
                'snes9x-legacy-wasm.data': '$LOCAL_ORIGIN/cores/snes9x-legacy-wasm.data'
              };

              var initialShader = $shaderLiteral;
              var initialSram = $sramLiteral;
              var initialAutoState = $autoStateLiteral;
              var initialCheats = $cheatsArrayLiteral;
              var isRetroArch = $isRetroArch;

              var config = {
                gameUrl: $romUrlLiteral,
                dataPath: '$LOCAL_ORIGIN/',
                system: $coreLiteral,
                gameName: $titleLiteral,
                gameId: $gameIdLiteral,
                color: '#00E5FF',
                backgroundColor: '#000000',
                startOnLoaded: true,
                startOnLoad: true,
                disableCue: true,
                disableDatabases: true,
                forceLegacyCores: true,
                threads: false,
                cheats: initialCheats,
                shaders: (isRetroArch && window.EJS_SHADERS) ? Object.assign({}, window.EJS_SHADERS) : undefined,
                defaultOptions: {
                  shader: initialShader || 'disabled',
                  'ff-ratio': $ffRatioLiteral,
                  rewindEnabled: $rewindLiteral
                },
                filePaths: filePaths,
                buttonOpts: {
                  playPause: false, restart: false, mute: false, settings: isRetroArch,
                  fullscreen: false, saveState: false, loadState: false, screenRecord: false,
                  gamepad: false, cheat: false, volume: false, saveSavFiles: false,
                  loadSavFiles: false, quickSave: false, quickLoad: false, screenshot: false,
                  cacheManage: false, exitEmulation: false, netplay: false, contextMenu: false
                }
              };

              try {
                var emu = new EmulatorJS('#game', config);
                window.EJS_emulator = emu;

                emu.on('start', function() {
                  coreStarted = true;
                  try {
                    if (emu.toggleVirtualGamepad) emu.toggleVirtualGamepad(false);
                    if (isRetroArch && initialShader && initialShader !== 'disabled' && emu.changeSettingOption) {
                      emu.changeSettingOption('shader', initialShader);
                    }
                    if (isRetroArch && emu.gameManager && emu.gameManager.setFastForwardRatio) {
                      emu.gameManager.setFastForwardRatio(Number($ffRatioLiteral) || 3.0);
                    }
                    if (initialSram && emu.gameManager && emu.gameManager.loadSaveFiles && emu.gameManager.FS) {
                      var raw = atob(initialSram);
                      var arr = new Uint8Array(raw.length);
                      for (var k = 0; k < raw.length; k++) arr[k] = raw.charCodeAt(k);
                      emu.gameManager.FS.writeFile(emu.gameManager.getSaveFilePath(), arr);
                      emu.gameManager.loadSaveFiles();
                    }
                  } catch (e) {}
                  if (initialAutoState && emu.gameManager && emu.gameManager.loadState) {
                    setTimeout(function() {
                      var resumed = false;
                      try {
                        var rawSt = atob(initialAutoState);
                        var arrSt = new Uint8Array(rawSt.length);
                        for (var s = 0; s < rawSt.length; s++) arrSt[s] = rawSt.charCodeAt(s);
                        emu.gameManager.loadState(arrSt);
                        resumed = true;
                      } catch (e) {}
                      notifyReady(resumed);
                    }, 180);
                  } else {
                    notifyReady(false);
                  }
                });

                emu.on('ready', function() {
                  if (!initialAutoState) notifyReady(false);
                });

                emu.on('saveSave', function(data) {
                  try {
                    if (data && data.save && window.AndroidHost) {
                      window.AndroidHost.onSaveSram(bytesToBase64(data.save));
                    }
                  } catch (e) {}
                });
              } catch (bootErr) {
                try {
                  if (window.AndroidHost) window.AndroidHost.onError(String(bootErr));
                } catch (e) {}
              }

              window.__lsSim = function(btnId, val, playerIdx) {
                try {
                  if (window.EJS_emulator && window.EJS_emulator.gameManager) {
                    var port = Number(playerIdx || 0);
                    if (isNaN(port) || port < 0 || port > 3) port = 0;
                    window.EJS_emulator.gameManager.simulateInput(port, btnId, val);
                  }
                } catch (e) {}
              };

              var __lsCaptureCanvas = null;
              var __lsCaptureCtx = null;
              window.__lsCaptureFrame = function(maxWidth, quality) {
                try {
                  if (!coreStarted || !window.AndroidHost) return;
                  var src = document.querySelector('#game canvas');
                  if (!src || !src.width || !src.height) return;
                  var targetW = Number(maxWidth || 288);
                  if (targetW < 128) targetW = 128;
                  if (targetW > 480) targetW = 480;
                  var ratio = src.height / src.width;
                  var targetH = Math.max(96, Math.round(targetW * ratio));
                  if (!__lsCaptureCanvas) {
                    __lsCaptureCanvas = document.createElement('canvas');
                    __lsCaptureCtx = __lsCaptureCanvas.getContext('2d');
                  }
                  if (__lsCaptureCanvas.width !== targetW || __lsCaptureCanvas.height !== targetH) {
                    __lsCaptureCanvas.width = targetW;
                    __lsCaptureCanvas.height = targetH;
                  }
                  if (__lsCaptureCtx) {
                    __lsCaptureCtx.imageSmoothingEnabled = false;
                    __lsCaptureCtx.drawImage(src, 0, 0, targetW, targetH);
                    var q = Number(quality || 0.62);
                    var dataUrl = __lsCaptureCanvas.toDataURL('image/jpeg', q);
                    var comma = dataUrl.indexOf(',');
                    if (comma > 0) {
                      window.AndroidHost.onVideoFrame(dataUrl.slice(comma + 1));
                    }
                  }
                } catch (e) {}
              };

              window.__lsSaveState = function(slot) {
                try {
                  var emu = window.EJS_emulator;
                  if (!emu || !emu.gameManager) return;
                  if (emu.gameManager.saveSaveFiles) emu.gameManager.saveSaveFiles();
                  var state = emu.gameManager.getState();
                  if (!state) return;
                  if (window.AndroidHost) window.AndroidHost.onSaveState(Number(slot || 0), bytesToBase64(state));
                } catch (e) {}
              };

              window.__lsLoadState = function(b64) {
                try {
                  var emu = window.EJS_emulator;
                  if (!emu || !emu.gameManager || !b64) return;
                  var bin = atob(b64);
                  var bytes = new Uint8Array(bin.length);
                  for (var i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
                  emu.gameManager.loadState(bytes);
                } catch (e) {}
              };

              window.__lsReset = function() {
                try {
                  if (window.EJS_emulator && window.EJS_emulator.gameManager) {
                    window.EJS_emulator.gameManager.restart();
                  }
                } catch (e) {}
              };

              window.__lsSetMuted = function(muted) {
                try {
                  if (window.EJS_emulator && typeof window.EJS_emulator.setVolume === 'function') {
                    window.EJS_emulator.setVolume(muted ? 0 : 1);
                  }
                } catch (e) {}
              };

              window.__lsSetShader = function(shaderId) {
                try {
                  if (window.EJS_emulator && window.EJS_emulator.changeSettingOption) {
                    window.EJS_emulator.changeSettingOption('shader', shaderId || 'disabled');
                  }
                } catch (e) {}
              };

              window.__lsToggleFastForward = function(active, ratio) {
                try {
                  var gm = window.EJS_emulator && window.EJS_emulator.gameManager;
                  if (!gm) return;
                  if (gm.setFastForwardRatio) gm.setFastForwardRatio(Number(ratio || 3.0));
                  if (gm.toggleFastForward) gm.toggleFastForward(active ? 1 : 0);
                } catch (e) {}
              };

              window.__lsToggleRewind = function(active) {
                try {
                  var gm = window.EJS_emulator && window.EJS_emulator.gameManager;
                  if (gm && gm.toggleRewind) gm.toggleRewind(active ? 1 : 0);
                } catch (e) {}
              };

              window.__lsToggleMenu = function(open) {
                try {
                  var emu = window.EJS_emulator;
                  if (!emu) return;
                  if (emu.openSettings) emu.openSettings(!!open);
                  else if (emu.toggleSettings) emu.toggleSettings();
                } catch (e) {}
              };

              window.__lsApplyCheats = function(list) {
                try {
                  var gm = window.EJS_emulator && window.EJS_emulator.gameManager;
                  if (!gm) return;
                  if (gm.resetCheat) gm.resetCheat();
                  var arr = list || [];
                  for (var i = 0; i < arr.length; i++) {
                    if (arr[i][2] && gm.setCheat) {
                      gm.setCheat(i, 1, arr[i][1]);
                    }
                  }
                } catch (e) {}
              };

              window.__lsCaptureAutoSave = function(isExit) {
                var stateB64 = '';
                var sramB64 = '';
                try {
                  var emu = window.EJS_emulator;
                  if (emu && emu.gameManager && coreStarted) {
                    if (emu.gameManager.saveSaveFiles) {
                      try { emu.gameManager.saveSaveFiles(); } catch (e) {}
                    }
                    if (emu.gameManager.getState) {
                      try {
                        var st = emu.gameManager.getState();
                        if (st && st.length) stateB64 = bytesToBase64(st);
                      } catch (e) {}
                    }
                    if (emu.gameManager.FS && emu.gameManager.getSaveFilePath) {
                      try {
                        var p = emu.gameManager.getSaveFilePath();
                        if (p) {
                          var sr = emu.gameManager.FS.readFile(p);
                          if (sr && sr.length) sramB64 = bytesToBase64(sr);
                        }
                      } catch (e) {}
                    }
                  }
                } catch (e) {}
                try {
                  if (window.AndroidHost) window.AndroidHost.onAutoSaveCaptured(!!isExit, stateB64, sramB64);
                } catch (e) {}
              };
            })();
          </script>
        </body>
        </html>
    """.trimIndent()
}
