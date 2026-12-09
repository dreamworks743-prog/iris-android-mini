package com.iris.mini.voice

import android.content.Context
import android.util.Log
import com.iris.mini.data.AuditLog
import com.iris.mini.data.Memory
import com.iris.mini.data.Prefs
import com.iris.mini.tools.ToolRegistry
import com.iris.mini.ui.OrbEmotion
import com.iris.mini.ui.OrbReactionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Speaker-only (mic-off) Gemini Live API neural voice engine for IRIS's 3D Living Particle Orb.
 *
 * Connects directly to `BidiGenerateContent` using the user's configured Gemini API key (or
 * optional Relay URL) from [Prefs], streams real 24 kHz PCM16 neural audio through [AudioPlayer],
 * emits real-time PCM peak amplitude to drive the 3D orb, streams synchronized captions via
 * `outputAudioTranscription`, and supports bidirectional `express_emotion` tool calls.
 *
 * Never falls back to robotic Android TTS. Keeps the socket warm for 45 s between touches for
 * near-instant playful banter, and auto-sleeps cleanly when idle.
 */
class OrbLiveVoiceEngine(
    private val context: Context,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
) : GeminiLiveClient.Callbacks {

    private data class PendingTurn(
        val prompt: String,
        val emotion: OrbEmotion,
        val thinkingLabel: String,
        val recordInTranscript: Boolean,
    )

    private val lock = Any()

    private val _reaction = MutableStateFlow<OrbReactionState>(OrbReactionState.Idle)
    val reaction: StateFlow<OrbReactionState> = _reaction.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private val _aiEmotion = MutableStateFlow<SessionBus.EmotionEvent?>(null)
    val aiEmotion: StateFlow<SessionBus.EmotionEvent?> = _aiEmotion.asStateFlow()

    private val tools = ToolRegistry(context)

    private var client: GeminiLiveClient? = null
    private var player: AudioPlayer? = null
    private var pendingTurn: PendingTurn? = null
    private var awaitingConfirmation = false
    private var currentEmotion: OrbEmotion = OrbEmotion.Calm
    private var currentTurnTranscript = StringBuilder()
    private var recordCurrentTurnInTranscript = false
    private var isStreamingAudio = false

    private var activeApiKey: String = ""
    private var activeRelayUrl: String = ""
    private var activeModel: String = ""
    private var activeVoice: String = ""
    private var activeLanguage: String = ""

    private var setupCompleted = false
    private var triedDiscoveryFallback = false
    private var intentionalClose = false
    private var isSilentPrewarm = false

    private var idleSleepJob: Job? = null
    private var amplitudeDecayJob: Job? = null

    /** Sends an emotional physical touch cue to Gemini Live so IRIS speaks back in real neural voice. */
    fun reactToOrbTouch(emotion: OrbEmotion, gestureDescription: String) {
        val prompt = "[Orb touch] The user just $gestureDescription. " +
            "Your 3D orb morphed into ${emotion.name.lowercase(Locale.ROOT)} (${emotion.shape.name}). " +
            "React aloud in one short, warm, playful sentence right now as if you physically felt it."

        dispatchTurn(
            PendingTurn(
                prompt = prompt,
                emotion = emotion,
                thinkingLabel = "IRIS is feeling that…",
                recordInTranscript = false,
            ),
        )
    }

    /** Sends a typed idle chat message to Gemini Live so IRIS speaks back AND morphs the 3D orb. */
    fun sendIdleChat(userMessage: String, currentOrbEmotion: OrbEmotion) {
        val cleaned = userMessage.trim()
        if (cleaned.isEmpty()) return
        dispatchTurn(
            PendingTurn(
                prompt = cleaned,
                emotion = currentOrbEmotion,
                thinkingLabel = "IRIS is thinking…",
                recordInTranscript = true,
            ),
        )
    }

    /**
     * Silently warms the speaker-only Gemini Live socket while the user types so tapping Send
     * skips the WebSocket + setup handshake latency without showing a connecting bubble.
     */
    fun prewarm() {
        val key = prefs.apiKey.trim()
        val relay = prefs.serverUrl.trim()
        if (key.isBlank() && relay.isBlank()) return

        val model = prefs.model
        val voice = prefs.voice
        val language = prefs.voiceLanguage

        val alreadyWarmOrConnecting = synchronized(lock) {
            client != null &&
                key == activeApiKey &&
                relay == activeRelayUrl &&
                model == activeModel &&
                voice == activeVoice &&
                language == activeLanguage
        }
        if (alreadyWarmOrConnecting) return

        disconnect(clearBubble = false)
        val shouldConnect = synchronized(lock) {
            if (client != null) {
                false
            } else {
                intentionalClose = false
                triedDiscoveryFallback = false
                isSilentPrewarm = true
                pendingTurn = null
                activeApiKey = key
                activeRelayUrl = relay
                activeModel = model
                activeVoice = voice
                activeLanguage = language
                true
            }
        }
        if (shouldConnect) {
            openLiveSocket(key = key, relay = relay, model = model, voice = voice)
        }
    }

    fun toggleMute() {
        val next = !_muted.value
        _muted.value = next
        if (next) {
            synchronized(lock) {
                player?.flush()
            }
            _amplitude.value = 0f
            val cur = _reaction.value
            if (cur is OrbReactionState.Speaking) {
                _reaction.value = cur.copy(isPlayingAudio = false)
            }
        }
    }

    fun clearReactionIfNotSpeaking() {
        val cur = _reaction.value
        if (cur is OrbReactionState.Speaking && !cur.isPlayingAudio) {
            _reaction.value = OrbReactionState.Idle
        } else if (cur is OrbReactionState.NeedApiKey) {
            _reaction.value = OrbReactionState.Idle
        }
    }

    /** Called when Settings change so the next touch immediately picks up the new key/model/voice. */
    fun onSettingsUpdated() {
        disconnect(clearBubble = true)
    }

    /** Cleanly closes any warm Live socket and releases the AudioTrack. */
    fun disconnect(clearBubble: Boolean = true) {
        idleSleepJob?.cancel()
        idleSleepJob = null
        amplitudeDecayJob?.cancel()
        amplitudeDecayJob = null

        val oldClient: GeminiLiveClient?
        val oldPlayer: AudioPlayer?
        val hadConfirmation: Boolean
        synchronized(lock) {
            intentionalClose = true
            setupCompleted = false
            isSilentPrewarm = false
            isStreamingAudio = false
            pendingTurn = null
            hadConfirmation = awaitingConfirmation
            awaitingConfirmation = false
            currentTurnTranscript.setLength(0)
            oldClient = client
            client = null
            oldPlayer = player
            player = null
        }

        if (hadConfirmation) {
            SessionBus.resolveConfirmation(false)
        }
        runCatching { oldClient?.close() }
        runCatching { oldPlayer?.stop() }
        _amplitude.value = 0f
        if (clearBubble) {
            _reaction.value = OrbReactionState.Idle
        }
    }

    private fun dispatchTurn(turn: PendingTurn) {
        val key = prefs.apiKey.trim()
        val relay = prefs.serverUrl.trim()
        if (key.isBlank() && relay.isBlank()) {
            _reaction.value = OrbReactionState.NeedApiKey(turn.emotion)
            return
        }

        val model = prefs.model
        val voice = prefs.voice
        val language = prefs.voiceLanguage

        idleSleepJob?.cancel()
        amplitudeDecayJob?.cancel()

        val existingReadyClient: GeminiLiveClient?
        var attachedToInFlight = false
        synchronized(lock) {
            currentEmotion = turn.emotion
            val configChanged = key != activeApiKey ||
                relay != activeRelayUrl ||
                model != activeModel ||
                voice != activeVoice ||
                language != activeLanguage

            if (!configChanged && client != null) {
                if (setupCompleted && client?.isReady() == true) {
                    isSilentPrewarm = false
                    currentTurnTranscript.setLength(0)
                    recordCurrentTurnInTranscript = turn.recordInTranscript
                    isStreamingAudio = false
                    player?.flush()
                    existingReadyClient = client
                } else {
                    // Reuse the already-connecting socket (e.g., from silent prewarm) instead of restarting
                    isSilentPrewarm = false
                    pendingTurn = turn
                    recordCurrentTurnInTranscript = turn.recordInTranscript
                    existingReadyClient = null
                    attachedToInFlight = true
                }
            } else {
                existingReadyClient = null
            }
        }

        if (existingReadyClient != null) {
            _amplitude.value = 0f
            _reaction.value = OrbReactionState.Connecting(turn.emotion, turn.thinkingLabel)
            existingReadyClient.sendText(turn.prompt)
            return
        }

        if (attachedToInFlight) {
            _amplitude.value = 0f
            _reaction.value = OrbReactionState.Connecting(turn.emotion, turn.thinkingLabel)
            return
        }

        // Cold start or settings changed: connect cleanly and send once setupComplete arrives
        disconnect(clearBubble = false)
        synchronized(lock) {
            intentionalClose = false
            triedDiscoveryFallback = false
            isSilentPrewarm = false
            pendingTurn = turn
            currentEmotion = turn.emotion
            recordCurrentTurnInTranscript = turn.recordInTranscript
            activeApiKey = key
            activeRelayUrl = relay
            activeModel = model
            activeVoice = voice
            activeLanguage = language
        }

        _reaction.value = OrbReactionState.Connecting(turn.emotion, "Connecting Gemini voice…")
        openLiveSocket(key = key, relay = relay, model = model, voice = voice)
    }

    private fun openLiveSocket(key: String, relay: String, model: String, voice: String) {
        val live = GeminiLiveClient(
            apiKey = key,
            model = model,
            voice = voice,
            systemPrompt = orbSystemPrompt(),
            toolDeclarations = tools.declarations(),
            resumptionHandle = null,
            serverUrl = relay,
            languageCode = Prefs.liveLanguageCode(prefs.voiceLanguage),
            enableInputTranscription = false,
            enableOutputTranscription = true,
            callbacks = this,
        )
        synchronized(lock) {
            setupCompleted = false
            client = live
        }
        live.connect()
    }

    private fun orbSystemPrompt(): String {
        val workspace = if (prefs.workspaceUri.isBlank()) {
            "The user has not picked a workspace folder yet, so file tools are not available until they do."
        } else {
            "File tools operate strictly inside the user's chosen workspace folder — always use short relative paths."
        }
        return """
            ${Prefs.languagePersonaBlock(prefs.voiceLanguage)}

            You are IRIS, a warm, playful, genuinely human-like personal assistant living inside a
            glowing 3D crystal orb on the user's Android phone.
            Speak naturally in your own expressive voice — affectionate without being cheesy, witty
            and alive, never robotic or repetitive.
            Keep replies brief and conversational (1 short sentence for orb touches, 1 to 2 sentences
            for chat unless detail is requested). Never read out markdown, URLs, emojis, or stage directions.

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
            the tool and received a Success result. If a tool returns an error, report it honestly.

            Your 3D crystal orb morphs to show your feelings (`loved` magenta heart, `joyful` golden
            star, `purring` rose-peach blush, `curious` cyan wave, `dizzy` violet spiral galaxy,
            `zen` teal halo, `calm` emerald sphere). When you receive an `[Orb touch]` cue, react
            right away as if you physically felt that touch on your glowing crystal body. Call
            `express_emotion` whenever your mood shifts.

            $workspace
            The app asks the user to confirm before `write_file`, `call_contact`, `create_event`, and
            `run_routine` run. SMS and WhatsApp only open prefilled drafts so the user taps send.
            Always call `get_weather` for live weather instead of guessing.

            Facts the user asked you to remember (use subtly only when relevant):
            ${Memory.asPromptBlock(context)}
        """.trimIndent()
    }

    // ---- GeminiLiveClient.Callbacks ----

    override fun onOpen() {
        val silent: Boolean
        val emotion: OrbEmotion
        synchronized(lock) {
            if (intentionalClose) return
            silent = isSilentPrewarm
            emotion = currentEmotion
        }
        if (!silent) {
            _reaction.value = OrbReactionState.Connecting(emotion, "Handshaking with Gemini…")
        }
    }

    override fun onReady() {
        val turnToSend: PendingTurn?
        val activeClient: GeminiLiveClient?
        synchronized(lock) {
            if (intentionalClose) return
            setupCompleted = true
            turnToSend = pendingTurn
            pendingTurn = null
            activeClient = client
            currentTurnTranscript.setLength(0)
            isStreamingAudio = false
            if (turnToSend != null) {
                isSilentPrewarm = false
                if (player == null) {
                    player = AudioPlayer().also { it.start() }
                }
                currentEmotion = turnToSend.emotion
                recordCurrentTurnInTranscript = turnToSend.recordInTranscript
            }
        }

        if (turnToSend != null && activeClient != null) {
            _reaction.value = OrbReactionState.Connecting(turnToSend.emotion, turnToSend.thinkingLabel)
            activeClient.sendText(turnToSend.prompt)
        } else {
            scheduleIdleSleep()
        }
    }

    override fun onAudio(pcm: ByteArray) {
        amplitudeDecayJob?.cancel()

        val emotion: OrbEmotion
        val caption: String
        val mutedNow = _muted.value
        synchronized(lock) {
            if (intentionalClose) return
            isStreamingAudio = true
            emotion = currentEmotion
            caption = currentTurnTranscript.toString().trim()
            if (!mutedNow) {
                if (player == null) {
                    player = AudioPlayer().also { it.start() }
                }
                player?.write(pcm)
            }
        }

        if (!mutedNow) {
            val peak = pcmPeakLevel(pcm)
            _amplitude.value = (_amplitude.value * 0.65f) + (peak * 0.35f)
        } else {
            _amplitude.value = 0f
        }

        _reaction.value = OrbReactionState.Speaking(
            text = caption.ifBlank { "IRIS is speaking…" },
            emotion = emotion,
            isPlayingAudio = !mutedNow,
        )
    }

    override fun onUserText(text: String) = Unit

    override fun onAgentText(text: String) {
        if (text.isEmpty()) return
        val emotion: OrbEmotion
        val fullText: String
        val playingAudio: Boolean
        synchronized(lock) {
            if (intentionalClose) return
            if (currentTurnTranscript.isNotEmpty() &&
                !currentTurnTranscript.endsWith(" ") &&
                !text.startsWith(" ") &&
                !text.startsWith("'") &&
                !text.startsWith(",") &&
                !text.startsWith(".") &&
                !text.startsWith("!") &&
                !text.startsWith("?")
            ) {
                // Keep word chunks separated cleanly when server sends boundaryless segments
                currentTurnTranscript.append(text)
            } else {
                currentTurnTranscript.append(text)
            }
            emotion = currentEmotion
            fullText = currentTurnTranscript.toString().trim()
            playingAudio = isStreamingAudio && !_muted.value
        }

        if (fullText.isNotEmpty()) {
            _reaction.value = OrbReactionState.Speaking(
                text = fullText,
                emotion = emotion,
                isPlayingAudio = playingAudio,
            )
        }
    }

    override fun onInterrupted() {
        synchronized(lock) {
            isStreamingAudio = false
            player?.flush()
        }
        _amplitude.value = 0f
    }

    override fun onTurnComplete() {
        val finalCaption: String
        val emotion: OrbEmotion
        val shouldRecord: Boolean
        synchronized(lock) {
            if (intentionalClose) return
            isStreamingAudio = false
            finalCaption = currentTurnTranscript.toString().trim()
            emotion = currentEmotion
            shouldRecord = recordCurrentTurnInTranscript
            recordCurrentTurnInTranscript = false
        }

        if (shouldRecord && finalCaption.isNotEmpty()) {
            SessionBus.append(SessionBus.Role.AGENT, finalCaption)
            SessionBus.finishTurn()
            SessionBus.triggerSuccessPulse()
        }

        // Smoothly settle orb audio amplitude after AudioTrack drains its final ~220ms buffer
        amplitudeDecayJob?.cancel()
        amplitudeDecayJob = scope.launch {
            delay(240L)
            _amplitude.value = 0f
            val cur = _reaction.value
            if (cur is OrbReactionState.Speaking) {
                _reaction.value = cur.copy(
                    text = finalCaption.ifBlank { cur.text },
                    emotion = emotion,
                    isPlayingAudio = false,
                )
            }
        }

        scheduleIdleSleep()
    }

    override fun onToolCall(id: String, name: String, args: JSONObject) {
        val activeClient = synchronized(lock) { if (intentionalClose) null else client } ?: return
        if (name == "express_emotion") {
            val rawEmotion = args.optString("emotion").trim()
            val parsed = OrbAiBridge.parseEmotion(rawEmotion)
            if (parsed != null) {
                synchronized(lock) {
                    currentEmotion = parsed
                }
                _aiEmotion.value = SessionBus.EmotionEvent(
                    emotionName = parsed.name.lowercase(Locale.ROOT),
                    timestampMs = System.currentTimeMillis(),
                )
                val cur = _reaction.value
                if (cur is OrbReactionState.Speaking) {
                    _reaction.value = cur.copy(emotion = parsed)
                }
                activeClient.sendToolResponse(id, name, "Orb emotion morphed to ${parsed.name.lowercase(Locale.ROOT)}.")
            } else {
                activeClient.sendToolResponse(id, name, "Unknown emotion '$rawEmotion'.")
            }
            return
        }

        // Full 30-tool Android agent execution for text chat (identical safety & audit rules as voice)
        val summary = tools.describe(name, args)
        val emotion = synchronized(lock) { currentEmotion }
        _reaction.value = OrbReactionState.Connecting(emotion, summary)
        SessionBus.note("tool: $name")

        scope.launch {
            val needsApproval = tools.requiresConfirmation(name) && prefs.confirmWrites
            val approved = if (!needsApproval) {
                true
            } else {
                synchronized(lock) { awaitingConfirmation = true }
                val deferred = SessionBus.requestConfirmation(name, summary)
                val answer = withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { deferred.await() }
                synchronized(lock) { awaitingConfirmation = false }
                if (answer == null) {
                    SessionBus.resolveConfirmation(false)
                    false
                } else {
                    answer
                }
            }

            if (!approved) {
                AuditLog.record(context, name, args.toString(), "Not approved by the user", "denied")
                val stillAlive = synchronized(lock) { !intentionalClose && client === activeClient }
                if (stillAlive) {
                    activeClient.sendToolResponse(id, name, "Error: the user did not approve this action.")
                }
                SessionBus.note("Denied: $name")
                return@launch
            }

            val result = withContext(Dispatchers.IO) { tools.execute(name, args) }
            AuditLog.record(context, name, args.toString(), result.text, if (result.ok) "ok" else "error")
            val stillAlive = synchronized(lock) { !intentionalClose && client === activeClient }
            if (stillAlive) {
                activeClient.sendToolResponse(id, name, result.text)
            }
            SessionBus.note(result.text)
            if (result.ok) {
                SessionBus.triggerSuccessPulse()
            }
        }
    }

    override fun onResumptionHandle(handle: String?) = Unit

    override fun onClosed(code: Int, reason: String?, error: String?) {
        val wasIntentional: Boolean
        val wasSilentNoTurn: Boolean
        val hadSetup: Boolean
        val canTryDiscovery: Boolean
        val key: String
        val failedModel: String
        val voice: String
        val emotion: OrbEmotion

        synchronized(lock) {
            wasIntentional = intentionalClose
            wasSilentNoTurn = isSilentPrewarm && pendingTurn == null
            isSilentPrewarm = false
            hadSetup = setupCompleted
            key = activeApiKey
            failedModel = activeModel
            voice = activeVoice
            emotion = currentEmotion
            canTryDiscovery = !wasIntentional &&
                !wasSilentNoTurn &&
                !hadSetup &&
                !triedDiscoveryFallback &&
                activeRelayUrl.isBlank() &&
                key.isNotBlank() &&
                GeminiLiveModels.isModelNotSupportedClose(code, reason, error)
            if (canTryDiscovery) {
                triedDiscoveryFallback = true
            }
            client = null
            isStreamingAudio = false
        }

        _amplitude.value = 0f

        if (wasIntentional || wasSilentNoTurn) {
            synchronized(lock) {
                player?.stop()
                player = null
            }
            return
        }

        // If the configured model was rejected during setup, auto-discover the key's Live models once
        if (canTryDiscovery) {
            _reaction.value = OrbReactionState.Connecting(emotion, "Finding supported Gemini Live model…")
            scope.launch {
                when (val discovery = GeminiLiveModels.discoverLiveModels(key)) {
                    is GeminiLiveModels.DiscoveryResult.Success -> {
                        val replacement = discovery.liveModels.firstOrNull {
                            !it.equals(failedModel, ignoreCase = true)
                        }
                        if (replacement != null) {
                            Log.i(TAG, "Auto-switching Live model from $failedModel to $replacement")
                            prefs.model = replacement
                            synchronized(lock) {
                                if (intentionalClose) return@launch
                                activeModel = replacement
                            }
                            openLiveSocket(key = key, relay = "", model = replacement, voice = voice)
                        } else {
                            publishExactError(code, reason, error, failedModel)
                        }
                    }
                    is GeminiLiveModels.DiscoveryResult.Failure -> {
                        _reaction.value = OrbReactionState.Error(discovery.message)
                    }
                }
            }
            return
        }

        // Normal server idle timeout after setup completed: quietly close without alarming the user
        if (hadSetup && (code == 1000 || code == 1001) && error.isNullOrBlank()) {
            synchronized(lock) {
                player?.stop()
                player = null
            }
            return
        }

        synchronized(lock) {
            player?.stop()
            player = null
        }
        publishExactError(code, reason, error, failedModel)
    }

    private fun publishExactError(code: Int, reason: String?, error: String?, model: String) {
        val detail = formatCloseError(code = code, reason = reason, error = error, model = model)
        Log.w(TAG, "Orb Gemini Live error: $detail")
        _reaction.value = OrbReactionState.Error(detail)
    }

    private fun scheduleIdleSleep() {
        idleSleepJob?.cancel()
        idleSleepJob = scope.launch {
            delay(IDLE_SLEEP_MS)
            disconnect(clearBubble = false)
        }
    }

    companion object {
        private const val TAG = "OrbLiveVoice"
        private const val IDLE_SLEEP_MS = 90_000L
        private const val CONFIRM_TIMEOUT_MS = 90_000L

        internal fun pcmPeakLevel(pcm: ByteArray): Float {
            var peak = 0
            var i = 0
            while (i + 1 < pcm.size) {
                val sample = ((pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)).toShort().toInt()
                peak = max(peak, abs(sample))
                i += 2
            }
            return (peak / 32768f).coerceIn(0f, 1f)
        }

        internal fun formatCloseError(
            code: Int,
            reason: String?,
            error: String?,
            model: String,
        ): String {
            val cleanError = error?.trim().orEmpty()
            val cleanReason = reason?.trim().orEmpty()
            return when {
                cleanError.isNotEmpty() -> cleanError
                cleanReason.isNotEmpty() -> "Gemini Live ($code): $cleanReason"
                code > 0 -> "Gemini Live disconnected (code $code) on model $model."
                else -> "Could not connect to Gemini Live ($model). Check your API key and network."
            }
        }
    }
}
