package com.dsh.app.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class SessionItem(
    val id: String,
    val title: String,
    val updatedAt: Long,
)

data class ChatMessage(
    val id: String,
    val role: String, // "user" | "assistant" | "system"
    val content: String,
    val reasoning: String = "",
    val toolSteps: List<String> = emptyList(),
    val streaming: Boolean = false,
)

sealed interface FollowUpdate {
    data class Snapshot(val messages: List<ChatMessage>, val running: Boolean) : FollowUpdate
    data class TextDelta(val delta: String) : FollowUpdate
    data class ReasoningDelta(val delta: String) : FollowUpdate
    data class ToolStep(val label: String) : FollowUpdate
    data class TurnState(val running: Boolean) : FollowUpdate
    data class Error(val message: String) : FollowUpdate
}

/**
 * Lightweight DSH HTTP RPC + `/api/remote.mux` WebSocket client.
 * Matches DSH wire contract: `GET /?token=...` -> session cookie,
 * `POST /api/<endpoint>` with `client-request` envelope, and `WS /api/remote.mux`.
 */
class DshClient(
    val baseUrl: String,
) {
    private val cleanBase = baseUrl.trimEnd('/')
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var authCookie: String? = null

    suspend fun login(token: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$cleanBase/?token=$token")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val cookie = resp.headers("Set-Cookie")
                    .map { it.substringBefore(';').trim() }
                    .firstOrNull { it.startsWith("dsh-auth-") }
                if (cookie != null) {
                    authCookie = cookie
                    Result.success(cookie)
                } else if (resp.code in 200..399) {
                    Result.success("")
                } else {
                    Result.failure(IllegalStateException("登录失败 (HTTP ${resp.code})"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun callRpc(endpoint: String, args: JSONObject = JSONObject()): Result<Any?> =
        withContext(Dispatchers.IO) {
            try {
                val rpcId = UUID.randomUUID().toString()
                val body = JSONObject()
                    .put("type", "client-request")
                    .put("rpcId", rpcId)
                    .put("method", endpoint)
                    .put("payload", JSONObject().put("args", args))
                    .toString()
                    .toRequestBody(jsonMedia)

                val builder = Request.Builder()
                    .url("$cleanBase/api/$endpoint")
                    .post(body)
                authCookie?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }

                http.newCall(builder.build()).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}: $endpoint"))
                    }
                    val root = JSONObject(text)
                    val result = root.optJSONObject("result")
                        ?: return@withContext Result.failure(IllegalStateException("无效 RPC 响应"))
                    if (result.optBoolean("ok", false)) {
                        Result.success(result.opt("value"))
                    } else {
                        val err = result.optJSONObject("error")
                        val msg = err?.optString("message")?.ifBlank { null } ?: "RPC error"
                        Result.failure(IllegalStateException(msg))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun listSessions(): Result<List<SessionItem>> {
        val res = callRpc("session/list", JSONObject().put("_request", JSONObject()))
        return res.map { value ->
            val arr = when (value) {
                is JSONArray -> value
                is JSONObject -> value.optJSONArray("sessions") ?: value.optJSONArray("items") ?: JSONArray()
                else -> JSONArray()
            }
            val list = mutableListOf<SessionItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { o.optString("sessionId") }
                if (id.isBlank()) continue
                val title = o.optString("title").ifBlank { "未命名对话" }
                val updated = o.optLong("updatedAt", o.optLong("createdAt", 0L))
                list += SessionItem(id, title, updated)
            }
            list.sortedByDescending { it.updatedAt }
        }
    }

    suspend fun createSession(): Result<String> {
        val args = JSONObject().put("request", JSONObject())
        val res = callRpc("session/create", args)
        return res.mapCatching { value ->
            val o = value as? JSONObject ?: error("session/create 返回异常")
            o.optString("sessionId").ifBlank { o.optString("id") }.ifBlank { error("缺少 sessionId") }
        }
    }

    suspend fun sendPrompt(sessionId: String, text: String, mode: String = "queue"): Result<Unit> {
        val contentArr = JSONArray().put(
            JSONObject().put("type", "text").put("text", text)
        )
        val req = JSONObject()
            .put("requestId", UUID.randomUUID().toString())
            .put("sessionId", sessionId)
            .put("mode", mode)
            .put("content", contentArr)
        val args = JSONObject().put("request", req)
        return callRpc("session/prompt", args).map { Unit }
    }

    suspend fun abortSession(sessionId: String): Result<Unit> {
        val args = JSONObject().put("request", JSONObject().put("sessionId", sessionId))
        return callRpc("session/cancel", args).map { Unit }
    }

    fun followSession(sessionId: String, onUpdate: (FollowUpdate) -> Unit): WebSocket {
        val wsUrl = cleanBase.replaceFirst("http://", "ws://").replaceFirst("https://", "wss://") + "/api/remote.mux"
        val builder = Request.Builder().url(wsUrl)
        authCookie?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }

        val eventsStreamId = UUID.randomUUID().toString()
        val followStreamId = UUID.randomUUID().toString()

        return http.newWebSocket(builder.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                // 1. Open $events handshake
                webSocket.send(
                    JSONObject()
                        .put("type", "open")
                        .put("streamId", eventsStreamId)
                        .put("endpoint", "\$events")
                        .put("payload", JSONObject().put("args", JSONObject()))
                        .toString()
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val frame = JSONObject(text)
                    val type = frame.optString("type")
                    val sid = frame.optString("streamId")
                    if (type == "error") {
                        val msg = frame.optJSONObject("error")?.optString("message") ?: "流错误"
                        onUpdate(FollowUpdate.Error(msg))
                        return
                    }
                    if (type != "item") return
                    val value = frame.optJSONObject("value") ?: return

                    if (sid == eventsStreamId && value.optString("type") == "ready") {
                        // 2. Open session/follow after ready handshake
                        val address = JSONObject()
                            .put("kind", "session")
                            .put("sessionId", sessionId)
                        val followReq = JSONObject()
                            .put("address", address)
                            .put("assistantStream", true)
                            .put("maxMessages", 200)
                        val followArgs = JSONObject().put("request", followReq)
                        webSocket.send(
                            JSONObject()
                                .put("type", "open")
                                .put("streamId", followStreamId)
                                .put("endpoint", "session/follow")
                                .put("payload", JSONObject().put("args", followArgs))
                                .toString()
                        )
                        return
                    }

                    if (sid == followStreamId) {
                        handleFollowItem(value, onUpdate)
                    }
                } catch (_: Exception) {
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onUpdate(FollowUpdate.Error(t.message ?: "连接断开"))
            }
        })
    }

    private fun handleFollowItem(item: JSONObject, onUpdate: (FollowUpdate) -> Unit) {
        val kind = item.optString("type")
        when (kind) {
            "snapshot" -> {
                val msgs = parseMessages(item.optJSONArray("messages") ?: JSONArray())
                val running = item.optBoolean("running", false)
                onUpdate(FollowUpdate.Snapshot(msgs, running))
            }
            "assistant/delta", "assistant_stream", "text_delta" -> {
                val delta = item.optString("delta").ifEmpty { item.optString("text") }
                if (delta.isNotEmpty()) onUpdate(FollowUpdate.TextDelta(delta))
                val reasoning = item.optString("reasoningDelta").ifEmpty { item.optString("reasoning") }
                if (reasoning.isNotEmpty()) onUpdate(FollowUpdate.ReasoningDelta(reasoning))
            }
            "reasoning/delta", "thinking_delta" -> {
                val delta = item.optString("delta").ifEmpty { item.optString("text") }
                if (delta.isNotEmpty()) onUpdate(FollowUpdate.ReasoningDelta(delta))
            }
            "tool/start", "tool_call" -> {
                val name = item.optString("toolName").ifBlank { item.optString("name", "tool") }
                onUpdate(FollowUpdate.ToolStep("调用工具: $name"))
            }
            "turn/start" -> onUpdate(FollowUpdate.TurnState(true))
            "turn/end", "turn/complete", "turn/abort" -> onUpdate(FollowUpdate.TurnState(false))
            else -> {
                // Handle wrapped event payloads (`event: { type, ... }`)
                item.optJSONObject("event")?.let { handleFollowItem(it, onUpdate) }
            }
        }
    }

    private fun parseMessages(arr: JSONArray): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val role = o.optString("role", "assistant")
            val id = o.optString("id", "msg-$i")
            val rawContent = o.opt("content")
            val textBuilder = StringBuilder()
            val reasonBuilder = StringBuilder()
            val tools = mutableListOf<String>()

            when (rawContent) {
                is String -> textBuilder.append(rawContent)
                is JSONArray -> {
                    for (j in 0 until rawContent.length()) {
                        val part = rawContent.optJSONObject(j) ?: continue
                        when (part.optString("type")) {
                            "text" -> textBuilder.append(part.optString("text"))
                            "reasoning", "thinking" -> reasonBuilder.append(part.optString("text").ifEmpty { part.optString("thinking") })
                            "tool_use", "tool-call" -> tools += "工具: ${part.optString("name", "tool")}"
                        }
                    }
                }
            }
            val text = textBuilder.toString().trim()
            val reason = reasonBuilder.toString().trim()
            if (text.isNotEmpty() || reason.isNotEmpty() || tools.isNotEmpty()) {
                out += ChatMessage(id = id, role = role, content = text, reasoning = reason, toolSteps = tools)
            }
        }
        return out
    }
}
