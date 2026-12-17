package com.example.emulator

import android.content.Context
import com.example.data.model.HostServerConfig
import com.example.data.remote.ApiClient
import com.example.data.remote.LootStreamHostClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class NetplayRoomInfo(
    val roomCode: String,
    val roomId: String,
    val itemId: String,
    val title: String,
    val system: String,
    val coreId: String,
    val hostName: String,
    val guestName: String,
    val hasGuest: Boolean,
    val playerCount: Int,
    val hasVideo: Boolean,
    val frameSeq: Long
)

data class NetplayInputEvent(
    val seq: Long,
    val btn: Int,
    val down: Boolean,
    val player: Int
)

data class NetplayHostSession(
    val room: NetplayRoomInfo,
    val hostToken: String,
    val baseUrl: String
)

data class NetplayGuestSession(
    val room: NetplayRoomInfo,
    val guestToken: String,
    val baseUrl: String
)

data class NetplayPollResult(
    val ok: Boolean,
    val hostAlive: Boolean,
    val hasGuest: Boolean,
    val guestName: String,
    val frameSeq: Long,
    val inputSeq: Long,
    val events: List<NetplayInputEvent>
)

data class NetplayFrameResult(
    val statusCode: Int,
    val jpegBytes: ByteArray?,
    val frameSeq: Long
)

object NetplayHostClient {
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val JPEG_MEDIA = "image/jpeg".toMediaType()

    private fun buildClient(context: Context, readTimeoutMs: Long = 3500L) =
        ApiClient.getNoCacheOkHttpClient(context).newBuilder()
            .connectTimeout(2500L, TimeUnit.MILLISECONDS)
            .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(2500L, TimeUnit.MILLISECONDS)
            .build()

    private fun resolveServerBaseUrl(server: HostServerConfig): String {
        val raw = server.serverUrl.trim().ifBlank { server.remoteUrl.trim() }
        return LootStreamHostClient.normalizeServerUrl(raw).trimEnd('/')
    }

    private fun Request.Builder.applyHostAuth(server: HostServerConfig): Request.Builder {
        val token = server.accessToken.trim()
        if (token.isNotEmpty()) {
            header("Authorization", "Bearer $token")
        }
        return this
    }

    private fun parseRoom(obj: JSONObject?): NetplayRoomInfo? {
        if (obj == null) return null
        val code = obj.optString("roomCode").trim()
        if (code.isBlank()) return null
        return NetplayRoomInfo(
            roomCode = code,
            roomId = obj.optString("roomId", ""),
            itemId = obj.optString("itemId", ""),
            title = obj.optString("title", "Retro Game"),
            system = obj.optString("system", "nes"),
            coreId = obj.optString("coreId", ""),
            hostName = obj.optString("hostName", "Player 1"),
            guestName = obj.optString("guestName", ""),
            hasGuest = obj.optBoolean("hasGuest", false),
            playerCount = obj.optInt("playerCount", 1),
            hasVideo = obj.optBoolean("hasVideo", false),
            frameSeq = obj.optLong("frameSeq", 0L)
        )
    }

    private fun parseEvents(arr: JSONArray?): List<NetplayInputEvent> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = ArrayList<NetplayInputEvent>(arr.length())
        for (i in 0 until arr.length()) {
            val ev = arr.optJSONObject(i) ?: continue
            val btn = ev.optInt("btn", -1)
            if (btn in 0..15) {
                out.add(
                    NetplayInputEvent(
                        seq = ev.optLong("seq", 0L),
                        btn = btn,
                        down = ev.optBoolean("down", false),
                        player = ev.optInt("player", 1).coerceIn(0, 1)
                    )
                )
            }
        }
        return out
    }

    suspend fun listRooms(
        context: Context,
        server: HostServerConfig
    ): Result<List<NetplayRoomInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = resolveServerBaseUrl(server)
            val req = Request.Builder()
                .url("$baseUrl/api/arcade/netplay/rooms")
                .applyHostAuth(server)
                .get()
                .build()
            buildClient(context).newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) error("Host returned HTTP ${res.code}")
                val json = JSONObject(body)
                val arr = json.optJSONArray("rooms") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        parseRoom(arr.optJSONObject(i))?.let { add(it) }
                    }
                }
            }
        }
    }

    suspend fun createRoom(
        context: Context,
        server: HostServerConfig,
        itemId: String,
        title: String,
        system: String,
        coreId: String,
        hostName: String
    ): Result<NetplayHostSession> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = resolveServerBaseUrl(server)
            val payload = JSONObject()
                .put("itemId", itemId)
                .put("title", title)
                .put("system", system)
                .put("coreId", coreId)
                .put("hostName", hostName)
            val req = Request.Builder()
                .url("$baseUrl/api/arcade/netplay/create")
                .applyHostAuth(server)
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()
            buildClient(context).newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val err = runCatching { JSONObject(body).optString("error") }.getOrDefault("")
                    error(err.ifBlank { "Unable to create 2P room (HTTP ${res.code})" })
                }
                val json = JSONObject(body)
                val room = parseRoom(json.optJSONObject("room")) ?: error("Invalid room payload")
                val token = json.optString("hostToken")
                if (token.isBlank()) error("Missing host room token")
                NetplayHostSession(room = room, hostToken = token, baseUrl = baseUrl)
            }
        }
    }

    suspend fun joinRoom(
        context: Context,
        server: HostServerConfig,
        roomCode: String,
        guestName: String
    ): Result<NetplayGuestSession> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = resolveServerBaseUrl(server)
            val payload = JSONObject()
                .put("roomCode", roomCode.trim().uppercase())
                .put("guestName", guestName.trim().ifBlank { "Player 2" })
            val req = Request.Builder()
                .url("$baseUrl/api/arcade/netplay/join")
                .applyHostAuth(server)
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()
            buildClient(context).newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val err = runCatching { JSONObject(body).optString("error") }.getOrDefault("")
                    error(err.ifBlank { "Could not join room (HTTP ${res.code})" })
                }
                val json = JSONObject(body)
                val room = parseRoom(json.optJSONObject("room")) ?: error("Invalid room payload")
                val token = json.optString("guestToken")
                if (token.isBlank()) error("Missing guest room token")
                NetplayGuestSession(room = room, guestToken = token, baseUrl = baseUrl)
            }
        }
    }

    suspend fun pushFrame(
        context: Context,
        server: HostServerConfig,
        session: NetplayHostSession,
        jpegBytes: ByteArray,
        sinceInputSeq: Long
    ): NetplayPollResult? = withContext(Dispatchers.IO) {
        runCatching {
            val encRoom = URLEncoder.encode(session.room.roomCode, "UTF-8")
            val encTok = URLEncoder.encode(session.hostToken, "UTF-8")
            val url = "${session.baseUrl}/api/arcade/netplay/frame?room=$encRoom&roomToken=$encTok&since=$sinceInputSeq"
            val req = Request.Builder()
                .url(url)
                .applyHostAuth(server)
                .post(jpegBytes.toRequestBody(JPEG_MEDIA))
                .build()
            buildClient(context, readTimeoutMs = 2000L).newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                val json = JSONObject(res.body?.string().orEmpty())
                NetplayPollResult(
                    ok = json.optBoolean("ok", false),
                    hostAlive = true,
                    hasGuest = json.optBoolean("hasGuest", false),
                    guestName = json.optString("guestName", ""),
                    frameSeq = json.optLong("frameSeq", 0L),
                    inputSeq = json.optLong("inputSeq", sinceInputSeq),
                    events = parseEvents(json.optJSONArray("events"))
                )
            }
        }.getOrNull()
    }

    suspend fun pollRoom(
        context: Context,
        server: HostServerConfig,
        baseUrl: String,
        roomCode: String,
        roomToken: String,
        sinceInputSeq: Long
    ): NetplayPollResult? = withContext(Dispatchers.IO) {
        runCatching {
            val encRoom = URLEncoder.encode(roomCode, "UTF-8")
            val encTok = URLEncoder.encode(roomToken, "UTF-8")
            val url = "$baseUrl/api/arcade/netplay/poll?room=$encRoom&roomToken=$encTok&since=$sinceInputSeq"
            val req = Request.Builder()
                .url(url)
                .applyHostAuth(server)
                .get()
                .build()
            buildClient(context, readTimeoutMs = 2000L).newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (res.code == 404) {
                    return@runCatching NetplayPollResult(
                        ok = false,
                        hostAlive = false,
                        hasGuest = false,
                        guestName = "",
                        frameSeq = 0L,
                        inputSeq = sinceInputSeq,
                        events = emptyList()
                    )
                }
                if (!res.isSuccessful) return@runCatching null
                val json = JSONObject(body)
                NetplayPollResult(
                    ok = json.optBoolean("ok", true),
                    hostAlive = json.optBoolean("hostAlive", true),
                    hasGuest = json.optBoolean("hasGuest", false),
                    guestName = json.optString("guestName", ""),
                    frameSeq = json.optLong("frameSeq", 0L),
                    inputSeq = json.optLong("inputSeq", sinceInputSeq),
                    events = parseEvents(json.optJSONArray("events"))
                )
            }
        }.getOrNull()
    }

    suspend fun fetchFrame(
        context: Context,
        server: HostServerConfig,
        session: NetplayGuestSession,
        sinceFrameSeq: Long
    ): NetplayFrameResult = withContext(Dispatchers.IO) {
        runCatching {
            val encRoom = URLEncoder.encode(session.room.roomCode, "UTF-8")
            val url = "${session.baseUrl}/api/arcade/netplay/frame?room=$encRoom&since=$sinceFrameSeq"
            val req = Request.Builder()
                .url(url)
                .applyHostAuth(server)
                .get()
                .build()
            buildClient(context, readTimeoutMs = 2000L).newCall(req).execute().use { res ->
                val seq = res.header("X-Frame-Seq")?.toLongOrNull() ?: sinceFrameSeq
                val bytes = if (res.code == 200) res.body?.bytes() else null
                NetplayFrameResult(statusCode = res.code, jpegBytes = bytes, frameSeq = seq)
            }
        }.getOrElse {
            NetplayFrameResult(statusCode = 0, jpegBytes = null, frameSeq = sinceFrameSeq)
        }
    }

    suspend fun sendGuestInputs(
        context: Context,
        server: HostServerConfig,
        session: NetplayGuestSession,
        events: List<Pair<Int, Boolean>>
    ): Boolean = withContext(Dispatchers.IO) {
        if (events.isEmpty()) return@withContext true
        runCatching {
            val arr = JSONArray()
            for ((btn, down) in events) {
                arr.put(JSONObject().put("btn", btn).put("down", down).put("player", 1))
            }
            val payload = JSONObject()
                .put("roomCode", session.room.roomCode)
                .put("token", session.guestToken)
                .put("events", arr)
            val req = Request.Builder()
                .url("${session.baseUrl}/api/arcade/netplay/input")
                .applyHostAuth(server)
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()
            buildClient(context, readTimeoutMs = 1800L).newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun leaveRoom(
        context: Context,
        server: HostServerConfig,
        baseUrl: String,
        roomCode: String,
        roomToken: String
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("roomCode", roomCode)
                .put("token", roomToken)
            val req = Request.Builder()
                .url("$baseUrl/api/arcade/netplay/leave")
                .applyHostAuth(server)
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()
            buildClient(context, readTimeoutMs = 1500L).newCall(req).execute().close()
        }
    }
}
