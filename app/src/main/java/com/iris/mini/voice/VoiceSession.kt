package com.iris.mini.voice

import android.content.Context
import com.iris.mini.data.AuditLog
import com.iris.mini.data.Memory
import com.iris.mini.data.Prefs
import com.iris.mini.tools.ToolRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

/**
 * Orchestrates one voice session: microphone -> Live API -> speaker, with tool calls in
 * between. This is the piece the desktop build kept in iris-voice.ts.
 *
 * Tool safety (plan section 4.6): anything destructive asks the user first, and every
 * invocation — approved, denied or failed — lands in the audit log.
 */
class VoiceSession(
    private val context: Context,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
) : GeminiLiveClient.Callbacks {

    private val tools = ToolRegistry(context)
    private val player = AudioPlayer()

    private var client: GeminiLiveClient? = null
    private var capture: AudioCapture? = null

    @Volatile
    private var stopped = false

    private var attempt = 0
    private var resumeHandle: String? = null

    fun start() = connect(resume = false)

    private fun connect(resume: Boolean) {
        stopped = false
        val key = prefs.apiKey
        val relay = prefs.serverUrl
        if (key.isBlank() && relay.isBlank()) {
            SessionBus.set(
                SessionBus.State.Error,
                "No API key and no server URL. Open Settings and fill in one of them.",
            )
            return
        }

        if (!resume) {
            attempt = 0
            resumeHandle = null
            SessionBus.clear()
            SessionBus.note("Model ${prefs.model} · voice ${prefs.voice}")
        }
        SessionBus.set(SessionBus.State.Connecting, if (resume) "Resuming…" else "Connecting…")

        val live = GeminiLiveClient(
            apiKey = key,
            model = prefs.model,
            voice = prefs.voice,
            systemPrompt = systemPrompt(),
            toolDeclarations = tools.declarations(),
            resumptionHandle = resumeHandle,
            serverUrl = relay,
            callbacks = this,
        )
        client = live
        SessionBus.sendText = { text -> live.sendText(text) }
        live.connect()
    }

    fun stop() {
        stopped = true
        SessionBus.sendText = null
        SessionBus.resolveConfirmation(false)
        capture?.stop()
        capture = null
        client?.close()
        client = null
        player.stop()
        SessionBus.set(SessionBus.State.Idle, "Stopped")
    }

    private fun systemPrompt(): String {
        val workspace = if (prefs.workspaceUri.isBlank()) {
            "No workspace folder is set, so file tools are unavailable."
        } else {
            "File tools work inside the folder the user chose. Use relative paths only."
        }

        return """
            You are IRIS, a voice assistant running on the user's Android phone.
            Speak naturally, briefly and warmly. Answers are read aloud, so keep them to one
            or two sentences unless the user asks for detail. Never read out URLs, markdown or
            bullet lists — say the thing instead.

            You can open web pages, search Google and YouTube, open installed apps, tell the
            time, save or recall facts, read and write text files in the user's workspace, set
            alarms and timers, look up and call a contact, draft a text message, change the
            media volume, control whatever is playing, and open settings screens.
            $workspace
            Writing a file asks the user to approve it, so say what you are about to write
            before you call the tool. Calls also ask first. Messages are only drafted — the
            user always sends them. Never claim a call connected or a message was delivered.

            When a tool fails, say what went wrong in one short sentence and suggest the
            alternative. Never claim you did something you did not do.

            Facts the user asked you to remember:
            ${Memory.asPromptBlock(context)}
        """.trimIndent()
    }

    // ---- GeminiLiveClient.Callbacks ----

    override fun onOpen() {
        SessionBus.set(SessionBus.State.Connecting, "Handshaking…")
    }

    override fun onReady() {
        if (stopped) return
        attempt = 0
        if (!player.start()) {
            SessionBus.note("Speaker could not start; replies will be silent.")
        }

        val mic = AudioCapture { frame -> client?.sendAudio(frame) }
        capture = mic
        if (!mic.start()) {
            SessionBus.set(SessionBus.State.Live, "Connected — microphone unavailable")
            SessionBus.note("Microphone could not start. Type a message instead, or check the RECORD_AUDIO permission.")
        } else {
            SessionBus.set(SessionBus.State.Live, "Listening")
        }
    }

    override fun onAudio(pcm: ByteArray) {
        if (stopped) return
        player.write(pcm)

        var peak = 0
        var i = 0
        while (i + 1 < pcm.size) {
            val sample = ((pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)).toShort().toInt()
            peak = max(peak, abs(sample))
            i += 2
        }
        val level = (peak / 32768f).coerceIn(0f, 1f)
        SessionBus.amplitude.value = (SessionBus.amplitude.value * 0.7f) + (level * 0.3f)
    }

    override fun onUserText(text: String) {
        SessionBus.append(SessionBus.Role.USER, text)
    }

    override fun onAgentText(text: String) {
        SessionBus.append(SessionBus.Role.AGENT, text)
    }

    override fun onInterrupted() {
        player.flush()
        SessionBus.amplitude.value = 0f
        SessionBus.finishTurn()
    }

    override fun onTurnComplete() {
        SessionBus.finishTurn()
        SessionBus.amplitude.value = 0f
    }

    override fun onToolCall(id: String, name: String, args: JSONObject) {
        SessionBus.note("tool: $name")
        scope.launch {
            val needsApproval = tools.requiresConfirmation(name) && prefs.confirmWrites
            val approved = if (!needsApproval) {
                true
            } else {
                val deferred = SessionBus.requestConfirmation(name, tools.describe(name, args))
                val answer = withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { deferred.await() }
                if (answer == null) {
                    SessionBus.resolveConfirmation(false)
                    false
                } else {
                    answer
                }
            }

            if (!approved) {
                AuditLog.record(context, name, args.toString(), "Not approved by the user", "denied")
                client?.sendToolResponse(id, name, "Error: the user did not approve this action.")
                SessionBus.note("Denied: $name")
                return@launch
            }

            val result = withContext(Dispatchers.IO) { tools.execute(name, args) }
            AuditLog.record(context, name, args.toString(), result.text, if (result.ok) "ok" else "error")
            client?.sendToolResponse(id, name, result.text)
            SessionBus.note(result.text)
        }
    }

    override fun onResumptionHandle(handle: String?) {
        resumeHandle = handle
    }

    override fun onClosed(code: Int, reason: String?, error: String?) {
        if (stopped) return
        capture?.stop()
        capture = null
        SessionBus.sendText = null
        player.stop()

        val detail = error ?: reason ?: "closed ($code)"

        if (attempt < MAX_RETRIES) {
            attempt++
            val delayMs = 1000L * (1 shl (attempt - 1))
            SessionBus.set(
                SessionBus.State.Connecting,
                "Reconnecting in ${delayMs / 1000}s (attempt $attempt of $MAX_RETRIES)",
            )
            SessionBus.note("Connection lost: $detail. Retrying…")
            scope.launch {
                delay(delayMs)
                if (!stopped) connect(resume = true)
            }
        } else {
            SessionBus.set(SessionBus.State.Error, "Disconnected: $detail")
            SessionBus.note("Session ended: $detail")
        }
    }

    companion object {
        private const val CONFIRM_TIMEOUT_MS = 90_000L
        private const val MAX_RETRIES = 3
    }
}
