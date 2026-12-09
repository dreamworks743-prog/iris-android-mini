package com.iris.mini.voice

import android.util.Base64
import android.util.Log
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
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
    private val languageCode: String? = null,
    private val enableInputTranscription: Boolean = true,
    private val enableOutputTranscription: Boolean = true,
    private val vadSilenceDurationMs: Int? = null,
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

    private var socket: WebSocket? = null

    @Volatile
    private var ready = false

    @Volatile
    private var closed = false

    @Volatile
    private var includeLatencyTuning = true

    @Volatile
    private var retriedWithoutTuning = false

    private val listener = object : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (closed || webSocket !== socket) return
            Log.i(TAG, "socket open (model=$model voice=$voice lang=${languageCode ?: "auto"} tuning=$includeLatencyTuning)")
            callbacks.onOpen()
            webSocket.send(setupFrame(includeLatencyTuning).toString())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (closed || webSocket !== socket) return
            handle(text)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (closed || webSocket !== socket) return
            handle(bytes.utf8())
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (closed || webSocket !== socket) return
            closed = true
            ready = false
            val body = runCatching { response?.body?.string() }.getOrNull()
            val formatted = formatFailure(
                httpCode = response?.code,
                responseBody = body,
                throwableMessage = t.message ?: t.javaClass.simpleName,
                apiKey = apiKey,
            )
            Log.e(TAG, "socket failure: $formatted")
            callbacks.onClosed(response?.code ?: -1, null, formatted)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (closed || webSocket !== socket) return
            val safeReason = redactSecret(reason, apiKey)
            if (!ready && includeLatencyTuning && !retriedWithoutTuning && isSetupParameterError(code, safeReason)) {
                Log.w(TAG, "Setup parameter rejected ($code: $safeReason); retrying immediately without optional latency tuning")
                retryWithoutLatencyTuning()
                return
            }
            closed = true
            ready = false
            Log.i(TAG, "socket closed $code $safeReason")
            callbacks.onClosed(code, safeReason.ifBlank { null }, null)
        }
    }

    fun isReady(): Boolean = ready && !closed

    fun connect() {
        val request = Request.Builder().url(endpoint()).build()
        socket = sharedHttpClient.newWebSocket(request, listener)
    }

    private fun retryWithoutLatencyTuning() {
        retriedWithoutTuning = true
        includeLatencyTuning = false
        ready = false
        val request = Request.Builder().url(endpoint()).build()
        socket = sharedHttpClient.newWebSocket(request, listener)
    }

    /**
     * Either the relay (no key on the device) or Google directly (user's Settings API key).
     * A bare host is accepted and given the right scheme.
     */
    private fun endpoint(): String {
        val base = serverUrl.trim().trimEnd('/')
        if (base.isBlank()) {
            return "$ENDPOINT?key=${URLEncoder.encode(apiKey.trim(), "UTF-8")}"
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

    /** Typed turn — used for orb touch cues, idle chat, and emulators with no microphone. */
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

    /** F4 / F12 — Sends a single JPEG image plus optional question text to Gemini Live. */
    fun sendImage(jpeg: ByteArray, mime: String = "image/jpeg", prompt: String? = null) {
        if (!ready || jpeg.isEmpty()) return
        val encoded = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        val question = prompt?.trim().orEmpty().ifBlank { "What is this?" }
        val parts = JSONArray()
            .put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", mime)
                        .put("data", encoded),
                ),
            )
            .put(JSONObject().put("text", question))
        val turn = JSONObject()
            .put("role", "user")
            .put("parts", parts)
        val frame = JSONObject().put(
            "clientContent",
            JSONObject()
                .put("turns", JSONArray().put(turn))
                .put("turnComplete", true),
        )
        socket?.send(frame.toString())
    }

    fun sendToolResponse(id: String, name: String, result: String) {
        if (closed) return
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
        val current = socket
        socket = null
        runCatching { current?.close(1000, "client stop") }
    }

    private fun setupFrame(withLatencyTuning: Boolean): JSONObject {
        val speechConfig = JSONObject().put(
            "voiceConfig",
            JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)),
        )
        if (!languageCode.isNullOrBlank()) {
            speechConfig.put("languageCode", languageCode)
        }

        val generationConfig = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put("speechConfig", speechConfig)

        if (withLatencyTuning && supportsThinkingBudget(model)) {
            generationConfig.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        }

        val setup = JSONObject()
            .put("model", if (model.startsWith("models/")) model else "models/$model")
            .put("generationConfig", generationConfig)
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))),
            )

        if (withLatencyTuning && vadSilenceDurationMs != null && vadSilenceDurationMs > 0) {
            setup.put(
                "realtimeInputConfig",
                JSONObject().put(
                    "automaticActivityDetection",
                    JSONObject().put("silenceDurationMs", vadSilenceDurationMs),
                ),
            )
        }

        if (toolDeclarations.length() > 0) {
            setup.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", toolDeclarations)))
        }
        if (enableInputTranscription) {
            setup.put("inputAudioTranscription", JSONObject())
        }
        if (enableOutputTranscription) {
            setup.put("outputAudioTranscription", JSONObject())
        }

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

        root.optJSONObject("error")?.let { err ->
            val msg = err.optString("message").ifBlank { err.toString() }
            val code = err.optInt("code", -1)
            Log.e(TAG, "server error frame ($code): $msg")
            if (!ready && includeLatencyTuning && !retriedWithoutTuning && isSetupParameterError(code, msg)) {
                runCatching { socket?.close(1000, "retry setup") }
                retryWithoutLatencyTuning()
                return
            }
            if (!closed) {
                closed = true
                ready = false
                callbacks.onClosed(code, null, redactSecret(msg, apiKey))
            }
            return
        }

        root.optJSONObject("serverContent")?.let { content ->
            content.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val inline = part.optJSONObject("inlineData")
                    if (inline != null) {
                        val data = inline.optString("data")
                        if (data.isNotEmpty()) {
                            runCatching { callbacks.onAudio(Base64.decode(data, Base64.DEFAULT)) }
                        }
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
        private const val GEMINI_HOST = "generativelanguage.googleapis.com"

        /** Process-wide warm OkHttpClient preserving DNS cache, TLS tickets, and worker threads. */
        private val sharedHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .connectTimeout(12, TimeUnit.SECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        private val prewarmHttpClient: OkHttpClient by lazy {
            sharedHttpClient.newBuilder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build()
        }

        /**
         * Warms DNS and TLS session state asynchronously on a background thread so the very
         * first voice or text connect skips cold DNS/TLS latency. Never sends credentials.
         */
        fun prewarmEndpoint(serverUrl: String) {
            runCatching {
                val base = serverUrl.trim().trimEnd('/')
                val targetUrl = if (base.isBlank()) {
                    "https://$GEMINI_HOST/"
                } else {
                    when {
                        base.startsWith("https://") || base.startsWith("http://") -> "$base/health"
                        base.startsWith("wss://") -> "https://${base.removePrefix("wss://")}/health"
                        base.startsWith("ws://") -> "http://${base.removePrefix("ws://")}/health"
                        else -> "https://$base/health"
                    }
                }
                val host = runCatching { URI(targetUrl).host }.getOrNull().orEmpty().ifBlank { GEMINI_HOST }
                runCatching { InetAddress.getAllByName(host) }
                val req = Request.Builder().url(targetUrl).head().build()
                prewarmHttpClient.newCall(req).execute().use { /* warm TLS/pool only */ }
            }
        }

        /** Gemini 2.5 native-audio models support `thinkingBudget: 0` for lowest voice latency. */
        internal fun supportsThinkingBudget(model: String): Boolean =
            model.lowercase(Locale.ROOT).contains("2.5")

        /** Detects a server rejection of optional setup fields (`thinkingConfig` / `realtimeInputConfig`). */
        internal fun isSetupParameterError(code: Int, message: String?): Boolean {
            val lower = message.orEmpty().lowercase(Locale.ROOT)
            if (code == 1007 || code == 400) return true
            return lower.contains("thinkingconfig") ||
                lower.contains("thinkingbudget") ||
                lower.contains("realtimeinputconfig") ||
                lower.contains("automaticactivitydetection") ||
                lower.contains("unknown name") ||
                lower.contains("invalid json payload")
        }

        internal fun redactSecret(text: String, secret: String): String {
            val clean = secret.trim()
            if (clean.isEmpty()) return text
            val encoded = runCatching { URLEncoder.encode(clean, "UTF-8") }.getOrDefault(clean)
            return text
                .replace(clean, "[REDACTED]")
                .replace(encoded, "[REDACTED]")
        }

        internal fun extractJsonErrorMessage(rawBody: String?): String? {
            if (rawBody.isNullOrBlank()) return null
            // Pure regex fallback works both on Android and JVM unit tests where org.json stubs return defaults
            val regex = Regex("\"message\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            val match = regex.find(rawBody)?.groupValues?.getOrNull(1)
            if (!match.isNullOrBlank()) {
                return match.replace("\\\"", "\"").replace("\\n", " ").trim()
            }
            return runCatching {
                JSONObject(rawBody).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }

        internal fun formatFailure(
            httpCode: Int?,
            responseBody: String?,
            throwableMessage: String?,
            apiKey: String,
        ): String {
            val apiError = extractJsonErrorMessage(responseBody)
            val raw = when {
                httpCode != null && !apiError.isNullOrBlank() -> "Gemini HTTP $httpCode: $apiError"
                httpCode != null && !throwableMessage.isNullOrBlank() -> "Gemini HTTP $httpCode: $throwableMessage"
                httpCode != null -> "Gemini HTTP $httpCode"
                !apiError.isNullOrBlank() -> apiError
                !throwableMessage.isNullOrBlank() -> throwableMessage
                else -> "Gemini Live connection failed."
            }
            return redactSecret(raw, apiKey)
        }

        /** Pure JVM-safe builder mirroring the `speechConfig` section of `setupFrame()`. */
        internal fun buildSetupSpeechConfigJson(voice: String, languageCode: String?): String {
            val langPart = if (!languageCode.isNullOrBlank()) {
                ""","languageCode":"${escapeJson(languageCode)}""""
            } else {
                ""
            }
            return """{"voiceConfig":{"prebuiltVoiceConfig":{"voiceName":"${escapeJson(voice)}"}}$langPart}"""
        }

        /** Pure JVM-safe builder mirroring the latency tuning fields of `setupFrame()`. */
        internal fun buildSetupLatencyOptionsJson(
            model: String,
            vadSilenceDurationMs: Int? = null,
            includeTuning: Boolean = true,
        ): String {
            val parts = mutableListOf<String>()
            if (includeTuning && supportsThinkingBudget(model)) {
                parts += """"thinkingConfig":{"thinkingBudget":0}"""
            }
            if (includeTuning && vadSilenceDurationMs != null && vadSilenceDurationMs > 0) {
                parts += """"realtimeInputConfig":{"automaticActivityDetection":{"silenceDurationMs":$vadSilenceDurationMs}}"""
            }
            return "{${parts.joinToString(",")}}"
        }

        /** Pure JVM-safe builder mirroring the `clientContent` JSON emitted by `sendImage()`. */
        internal fun buildImagePayloadJson(
            jpeg: ByteArray,
            mime: String = "image/jpeg",
            prompt: String? = null,
        ): String {
            val encoded = java.util.Base64.getEncoder().encodeToString(jpeg)
            val question = prompt?.trim().orEmpty().ifBlank { "What is this?" }
            return """{"clientContent":{"turns":[{"role":"user","parts":[{"inlineData":{"mimeType":"${escapeJson(mime)}","data":"$encoded"}},{"text":"${escapeJson(question)}"}]}],"turnComplete":true}}"""
        }

        private fun escapeJson(value: String): String =
            value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
    }
}
