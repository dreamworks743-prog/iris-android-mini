package com.iris.mini.voice

import android.util.Base64
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Gemini Live client — the Android replacement for the missing src/server/agent/iris-voice.ts.
 *
 * One WebSocket per session. Frames are JSON; audio is base64 PCM16 inside them.
 * See the transformation plan, Appendix C, for the event contract this implements.
 */
class GeminiLiveClient(
    private val apiKey: String,
    private val model: String,
    private val voice: String,
    private val systemPrompt: String,
    private val toolDeclarations: JSONArray,
    private val resumptionHandle: String? = null,
    private val serverUrl: String = "",
    private val callbacks: Callbacks,
) {

    interface Callbacks {
        fun onOpen()
        fun onReady()
        fun onAudio(pcm: ByteArray)
        fun onUserText(text: String)
        fun onAgentText(text: String)
        fun onInterrupted()
        fun onTurnComplete()
        fun onToolCall(id: String, name: String, args: JSONObject)
        fun onResumptionHandle(handle: String?)
        fun onClosed(code: Int, reason: String?, error: String?)
    }

    private val http = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private var socket: WebSocket? = null

    @Volatile
    private var ready = false

    @Volatile
    private var closed = false

    private val listener = object : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            Log.i(TAG, "socket open")
            callbacks.onOpen()
            webSocket.send(setupFrame().toString())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            handle(text)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            handle(bytes.utf8())
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (closed) return
            closed = true
            ready = false
            Log.e(TAG, "socket failure: ${t.message} http=${response?.code}", t)
            callbacks.onClosed(response?.code ?: -1, null, t.message ?: "connection failed")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (closed) return
            closed = true
            ready = false
            Log.i(TAG, "socket closed $code $reason")
            callbacks.onClosed(code, reason, null)
        }
    }

    fun connect() {
        val request = Request.Builder().url(endpoint()).build()
        socket = http.newWebSocket(request, listener)
    }

    /**
     * Either the relay (no key on the device) or Google directly (development only).
     * A bare host is accepted and given the right scheme.
     */
    private fun endpoint(): String {
        val base = serverUrl.trim().trimEnd('/')
        if (base.isBlank()) {
            return "$ENDPOINT?key=${URLEncoder.encode(apiKey, "UTF-8")}"
        }
        val wsBase = when {
            base.startsWith("wss://") || base.startsWith("ws://") -> base
            base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
            base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
            else -> "wss://$base"
        }
        return "$wsBase/ws"
    }

    fun sendAudio(pcm: ByteArray) {
        if (!ready) return
        val frame = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "audio",
                JSONObject()
                    .put("data", Base64.encodeToString(pcm, Base64.NO_WRAP))
                    .put("mimeType", "audio/pcm;rate=16000"),
            ),
        )
        socket?.send(frame.toString())
    }

    /** Typed turn — used by the debug text field and by emulators with no microphone. */
    fun sendText(text: String) {
        if (!ready || text.isBlank()) return
        val turn = JSONObject()
            .put("role", "user")
            .put("parts", JSONArray().put(JSONObject().put("text", text)))
        val frame = JSONObject().put(
            "clientContent",
            JSONObject()
                .put("turns", JSONArray().put(turn))
                .put("turnComplete", true),
        )
        socket?.send(frame.toString())
    }

    fun sendToolResponse(id: String, name: String, result: String) {
        val responses = JSONArray().put(
            JSONObject()
                .put("id", id)
                .put("name", name)
                .put("response", JSONObject().put("result", result)),
        )
        socket?.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", responses)).toString())
    }

    fun close() {
        closed = true
        ready = false
        runCatching { socket?.close(1000, "client stop") }
        socket = null
        runCatching { http.dispatcher.executorService.shutdown() }
    }

    private fun setupFrame(): JSONObject {
        val generationConfig = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put(
                "speechConfig",
                JSONObject().put(
                    "voiceConfig",
                    JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)),
                ),
            )

        val setup = JSONObject()
                .put("model", if (model.startsWith("models/")) model else "models/$model")
                .put("generationConfig", generationConfig)
                .put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))),
                )
            .put("tools", JSONArray().put(JSONObject().put("functionDeclarations", toolDeclarations)))

        // Ask the server to let us resume this conversation after a dropped socket.
        if (!resumptionHandle.isNullOrBlank()) {
            setup.put("sessionResumption", JSONObject().put("handle", resumptionHandle))
        }

        return JSONObject().put("setup", setup)
    }

    private fun handle(raw: String) {
        val root = try {
            JSONObject(raw)
        } catch (t: Throwable) {
            Log.w(TAG, "unparsable frame: ${raw.take(200)}")
            return
        }

        if (root.has("setupComplete")) {
            ready = true
            callbacks.onReady()
            return
        }

        root.optJSONObject("serverContent")?.let { content ->
            content.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                for (i in 0 until parts.length()) {
                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                    val data = inline.optString("data")
                    if (data.isNotEmpty()) {
                        runCatching { callbacks.onAudio(Base64.decode(data, Base64.DEFAULT)) }
                    }
                }
            }

            content.optJSONObject("inputTranscription")?.optString("text")?.let {
                if (it.isNotEmpty()) callbacks.onUserText(it)
            }
            content.optJSONObject("outputTranscription")?.optString("text")?.let {
                if (it.isNotEmpty()) callbacks.onAgentText(it)
            }
            if (content.optBoolean("interrupted")) callbacks.onInterrupted()
            if (content.optBoolean("turnComplete")) callbacks.onTurnComplete()
        }

        root.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { calls ->
            for (i in 0 until calls.length()) {
                val call = calls.optJSONObject(i) ?: continue
                val id = call.optString("id")
                val name = call.optString("name")
                val args = call.optJSONObject("args") ?: JSONObject()
                if (name.isNotEmpty()) callbacks.onToolCall(id, name, args)
            }
        }

        root.optJSONObject("sessionResumptionUpdate")?.let { update ->
            val handle = update.optString("newHandle")
            if (update.optBoolean("resumable", false) && handle.isNotBlank()) {
                callbacks.onResumptionHandle(handle)
            }
        }

        if (root.has("goAway")) {
            Log.i(TAG, "server asked us to go away: ${root.optJSONObject("goAway")}")
            callbacks.onClosed(1001, "goAway", null)
        }
    }

    companion object {
        private const val TAG = "IrisLive"
        private const val ENDPOINT =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }
}
