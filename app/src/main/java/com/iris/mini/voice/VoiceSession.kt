package com.iris.mini.voice

import android.content.Context
import com.iris.mini.data.AuditLog
import com.iris.mini.data.Memory
import com.iris.mini.data.Prefs
import com.iris.mini.data.TranscriptStore
import com.iris.mini.tools.ToolRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max

/**
 * Orchestrates one voice session: microphone -> Live API (direct or relay) -> speaker,
 * with tool confirmation gates, SQLite audit & transcript logging, multimodal photo/screen turns,
 * multilingual voice persona, session resumption, exponential backoff reconnect, and real-time
 * audio/activity telemetry for the Living Particle Orb.
 */
class VoiceSession(
    private val context: Context,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
) : GeminiLiveClient.Callbacks {

    private val tools = ToolRegistry(context)
    private var player = AudioPlayer()

    private var client: GeminiLiveClient? = null
    private var capture: AudioCapture? = null

    @Volatile
    private var stopped = false

    @Volatile
    private var micActive = false

    private var attempt = 0
    private var resumeHandle: String? = null
    private var sessionId: String = UUID.randomUUID().toString()
    private val persistedMessageIds = mutableSetOf<Long>()

    fun start() = connect(resume = false)

    fun sendPhoto(jpeg: ByteArray, prompt: String? = null): Boolean {
        val live = client
        if (stopped || live == null || !live.isReady()) {
            SessionBus.note("Error: start a session first.")
            return false
        }
        val label = prompt?.trim().orEmpty().ifBlank { "📷 photo" }
        SessionBus.append(SessionBus.Role.USER, label)
        SessionBus.finishTurn()
        SessionBus.setActivity(SessionBus.Activity.Thinking, "Looking…")
        live.sendImage(jpeg = jpeg, mime = "image/jpeg", prompt = prompt)
        return true
    }

    private fun connect(resume: Boolean) {
        stopped = false
        micActive = false
        val key = prefs.apiKey
        val relay = prefs.serverUrl
        if (key.isBlank() && relay.isBlank()) {
            SessionBus.connectionHealth.value = SessionBus.ConnectionHealth.Failed("No credentials")
            SessionBus.set(
                SessionBus.State.Error,
                "No API key and no relay URL. Open Settings and fill in one of them.",
                SessionBus.Activity.Error,
            )
            return
        }

        if (!resume) {
            attempt = 0
            resumeHandle = null
            sessionId = UUID.randomUUID().toString()
            persistedMessageIds.clear()
            SessionBus.clear()
            SessionBus.note("Model ${prefs.model} · voice ${prefs.voice} · lang ${prefs.voiceLanguage}")
        } else {
            player = AudioPlayer()
        }

        SessionBus.connectionHealth.value = SessionBus.ConnectionHealth.Testing
        SessionBus.set(
            SessionBus.State.Connecting,
            if (resume) "Resuming…" else "Connecting…",
            SessionBus.Activity.Connecting,
        )

        val live = GeminiLiveClient(
            apiKey = key,
            model = prefs.model,
            voice = prefs.voice,
            systemPrompt = systemPrompt(),
            toolDeclarations = tools.declarations(),
            resumptionHandle = resumeHandle,
            serverUrl = relay,
            languageCode = Prefs.liveLanguageCode(prefs.voiceLanguage),
            callbacks = this,
        )
        client = live
        SessionBus.sendText = { text ->
            val cleaned = text.trim()
            if (cleaned.isNotEmpty() && SessionBus.canSendText.value) {
                SessionBus.append(SessionBus.Role.USER, cleaned)
                SessionBus.finishTurn()
                SessionBus.setActivity(SessionBus.Activity.Thinking, "Thinking…")
                live.sendText(cleaned)
            }
        }
        SessionBus.sendOrbGestureCue = { cue ->
            val cleaned = cue.trim()
            if (cleaned.isNotEmpty() &&
                SessionBus.canSendText.value &&
                SessionBus.activity.value != SessionBus.Activity.Speaking
            ) {
                live.sendText(cleaned)
            }
        }
        SessionBus.sendPhoto = { jpeg, prompt -> sendPhoto(jpeg, prompt) }
        live.connect()
    }

    fun stop() {
        stopped = true
        micActive = false
        SessionBus.sendText = null
        SessionBus.sendOrbGestureCue = null
        SessionBus.sendPhoto = null
        SessionBus.resolveConfirmation(false)
        capture?.stop()
        capture = null
        client?.close()
        client = null
        player.stop()
        scope.launch(Dispatchers.IO) {
            TranscriptStore.prune(context, prefs.transcriptRetentionDays)
        }
        if (SessionBus.connectionHealth.value is SessionBus.ConnectionHealth.Connected) {
            SessionBus.connectionHealth.value = SessionBus.ConnectionHealth.Verified("Last session connected")
        }
        SessionBus.set(SessionBus.State.Idle, "Ready", SessionBus.Activity.Idle)
    }

    private fun systemPrompt(): String {
        val workspace = if (prefs.workspaceUri.isBlank()) {
            "The user has not picked a workspace folder yet, so file tools are not available until they do."
        } else {
            "File tools operate strictly inside the user's chosen workspace folder — always use short relative paths."
        }
        val languageInstruction = Prefs.languagePersonaBlock(prefs.voiceLanguage)
        return """
            $languageInstruction

            You are IRIS, a warm, genuinely human-like personal voice and text assistant living inside
            a glowing 3D crystal orb on the user's Android phone.
            Keep replies short, natural, and conversational — one or two spoken sentences unless the user
            specifically asks for more detail. Never read out URLs, file paths, raw JSON, or markdown.

            You have real Android device and web tools (`open_app`, `open_url`, `search_youtube`,
            `search_google`, `set_alarm`, `set_timer`, `send_whatsapp`, `navigate_to`, `get_weather`,
            `read_calendar`, `create_event`, `find_contact`, `call_contact`, `draft_message`,
            `set_volume`, `media_control`, `open_settings`, `remember`, `recall`, `search_powers`,
            `use_power`, `list_routines`, `run_routine`, `fix_battery_settings`, `get_time`,
            workspace file tools, and `express_emotion`).
            CRITICAL: Whenever the user asks you to open an app (such as YouTube), open a website,
            search YouTube or Google, set an alarm or timer, check weather or calendar, navigate,
            message someone, control volume or media, or run a skill or routine, you MUST call the
            matching tool. NEVER claim or pretend you performed an action unless you actually invoked
            the tool and received a Success result.

            Your 3D crystal orb expresses your emotions live. Call `express_emotion` (`calm`, `loved`,
            `joyful`, `curious`, `purring`, `dizzy`, or `zen`) whenever your mood shifts, and react
            warmly and playfully when you receive an `[Orb touch]` cue.

            $workspace
            The app asks the user to confirm before `write_file`, `call_contact`, `create_event`, and
            `run_routine` run — briefly state what you are about to do before invoking them.
            SMS and WhatsApp tools only open prefilled drafts so the user taps send; never claim a
            message was sent or a call connected on its own. Always call `get_weather` for live weather
            instead of guessing. For `create_event`, resolve relative dates like "tomorrow at 4 pm" into
            ISO `yyyy-MM-ddTHH:mm`. If a tool returns an error, report it honestly and suggest a helpful
            next step.

            Facts the user has asked you to remember:
            ${Memory.asPromptBlock(context)}
        """.trimIndent()
    }

    // ---- GeminiLiveClient.Callbacks ----

    override fun onOpen() {
        SessionBus.set(SessionBus.State.Connecting, "Handshaking…", SessionBus.Activity.Connecting)
    }

    override fun onReady() {
        if (stopped) return
        attempt = 0
        SessionBus.canSendText.value = true
        SessionBus.connectionHealth.value = SessionBus.ConnectionHealth.Connected

        val ok = player.start()
        if (!ok) {
            SessionBus.note("Speaker could not start; replies will be silent.")
        }

        val mic = AudioCapture { frame ->
            client?.sendAudio(frame)
            val level = pcmPeakLevel(frame)
            SessionBus.micAmplitude.value = (SessionBus.micAmplitude.value * 0.65f) + (level * 0.35f)
        }
        capture = mic
        if (!mic.start()) {
            micActive = false
            SessionBus.micAvailable.value = false
            SessionBus.set(
                SessionBus.State.Live,
                "Connected — microphone unavailable",
                SessionBus.Activity.Idle,
            )
            SessionBus.note("Microphone could not start. Type a message instead, or check the RECORD_AUDIO permission.")
        } else {
            micActive = true
            SessionBus.micAvailable.value = true
            SessionBus.set(SessionBus.State.Live, "Listening", SessionBus.Activity.Listening)
        }
    }

    override fun onAudio(pcm: ByteArray) {
        if (stopped) return
        player.write(pcm)

        val level = pcmPeakLevel(pcm)
        SessionBus.amplitude.value = (SessionBus.amplitude.value * 0.7f) + (level * 0.3f)
        if (SessionBus.activity.value != SessionBus.Activity.Speaking) {
            SessionBus.setActivity(SessionBus.Activity.Speaking, "Speaking")
        }
    }

    override fun onUserText(text: String) {
        SessionBus.append(SessionBus.Role.USER, text)
    }

    override fun onAgentText(text: String) {
        SessionBus.append(SessionBus.Role.AGENT, text)
        if (SessionBus.activity.value == SessionBus.Activity.Thinking) {
            SessionBus.setActivity(SessionBus.Activity.Speaking, "Speaking")
        }
    }

    override fun onInterrupted() {
        player.flush()
        SessionBus.amplitude.value = 0f
        SessionBus.finishTurn()
        returnToIdleOrListening()
    }

    override fun onTurnComplete() {
        SessionBus.finishTurn()
        SessionBus.amplitude.value = 0f
        persistRecentTurn()
        returnToIdleOrListening()
    }

    private fun persistRecentTurn() {
        val toSave = SessionBus.messages.value
            .filter { it.role != SessionBus.Role.SYSTEM }
            .takeLast(2)
            .filter { persistedMessageIds.add(it.id) }
        if (toSave.isEmpty()) return
        val sid = sessionId
        scope.launch(Dispatchers.IO) {
            toSave.forEach { msg ->
                TranscriptStore.append(context, sid, msg.role.name, msg.text)
            }
        }
    }

    override fun onToolCall(id: String, name: String, args: JSONObject) {
        val summary = tools.describe(name, args)
        SessionBus.setActivity(SessionBus.Activity.Working, summary, toolLabel = summary)
        SessionBus.note("tool: $name")
        scope.launch {
            val needsApproval = tools.requiresConfirmation(name) && prefs.confirmWrites
            val approved = if (!needsApproval) {
                true
            } else {
                val deferred = SessionBus.requestConfirmation(name, summary)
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
                returnToIdleOrListening()
                return@launch
            }

            val result = withContext(Dispatchers.IO) { tools.execute(name, args) }
            AuditLog.record(context, name, args.toString(), result.text, if (result.ok) "ok" else "error")
            client?.sendToolResponse(id, name, result.text)
            SessionBus.note(result.text)
            if (result.ok) {
                SessionBus.triggerSuccessPulse()
            }
            if (!stopped && SessionBus.state.value == SessionBus.State.Live) {
                SessionBus.setActivity(SessionBus.Activity.Thinking, "Finishing up…")
            }
        }
    }

    override fun onResumptionHandle(handle: String?) {
        resumeHandle = handle
    }

    override fun onClosed(code: Int, reason: String?, error: String?) {
        if (stopped) return
        micActive = false
        capture?.stop()
        capture = null
        SessionBus.sendText = null
        SessionBus.sendOrbGestureCue = null
        SessionBus.sendPhoto = null
        SessionBus.canSendText.value = false
        player.stop()

        val detail = error ?: reason ?: "closed ($code)"
        if (attempt < MAX_RETRIES) {
            attempt++
            val delayMs = 1000L * (1 shl (attempt - 1))
            SessionBus.connectionHealth.value = SessionBus.ConnectionHealth.Testing
            SessionBus.set(
                SessionBus.State.Connecting,
                "Reconnecting in ${delayMs / 1000}s (attempt $attempt of $MAX_RETRIES)",
                SessionBus.Activity.Connecting,
            )
            SessionBus.note("Connection lost: $detail. Retrying…")
            scope.launch {
                delay(delayMs)
                if (!stopped) connect(resume = true)
            }
        } else {
            SessionBus.connectionHealth.value = SessionBus.ConnectionHealth.Failed(detail)
            SessionBus.set(SessionBus.State.Error, "Disconnected: $detail", SessionBus.Activity.Error)
            SessionBus.note("Session ended: $detail")
        }
    }

    private fun returnToIdleOrListening() {
        if (stopped || SessionBus.state.value != SessionBus.State.Live) return
        if (micActive) {
            SessionBus.setActivity(SessionBus.Activity.Listening, "Listening")
        } else {
            SessionBus.setActivity(SessionBus.Activity.Idle, "Connected — text ready")
        }
    }

    private fun pcmPeakLevel(pcm: ByteArray): Float {
        var peak = 0
        var i = 0
        while (i + 1 < pcm.size) {
            val sample = ((pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)).toShort().toInt()
            peak = max(peak, abs(sample))
            i += 2
        }
        return (peak / 32768f).coerceIn(0f, 1f)
    }

    companion object {
        private const val CONFIRM_TIMEOUT_MS = 90_000L
        private const val MAX_RETRIES = 3
    }
}
