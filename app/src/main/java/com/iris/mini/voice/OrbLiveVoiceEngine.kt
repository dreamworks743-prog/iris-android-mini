package com.iris.mini.voice

import android.content.Context
import android.util.Log
import com.iris.mini.data.AuditLog
import com.iris.mini.data.Memory
import com.iris.mini.data.Prefs
import com.iris.mini.data.TranscriptStore
import com.iris.mini.memory.MemoryStore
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
import java.util.UUID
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
        val jpeg: ByteArray? = null,
        val mime: String = "image/jpeg",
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
    private var lastCompletedTranscript: String = ""
    private var recordCurrentTurnInTranscript = false
    private var isStreamingAudio = false
    private var receivedAudioOrTextThisTurn = false
    private var turnCompletedSinceLastText = false
    private var suppressPostEmotionReply = false

    private var activeApiKey: String = ""
    private var activeRelayUrl: String = ""
    private var activeModel: String = ""
    private var activeVoice: String = ""
    private var activeLanguage: String = ""

    private var setupCompleted = false
    private var triedDiscoveryFallback = false
    private var intentionalClose = false
    private var isSilentPrewarm = false
    private var resumptionHandle: String? = null
    private var usedResumptionOnOpen = false
    private var orbSessionId: String = UUID.randomUUID().toString()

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
        persistTranscriptAsync("USER", cleaned)
        dispatchTurn(
            PendingTurn(
                prompt = cleaned,
                emotion = currentOrbEmotion,
                thinkingLabel = "IRIS is thinking…",
                recordInTranscript = true,
            ),
        )
    }

    /** Sends a camera photo or one-shot screenshot directly to Gemini Live via the orb voice engine. */
    fun sendPhoto(
        jpeg: ByteArray,
        prompt: String? = null,
        currentOrbEmotion: OrbEmotion = synchronized(lock) { currentEmotion },
    ): Boolean {
        if (jpeg.isEmpty()) return false
        val key = prefs.apiKey.trim()
        val relay = prefs.serverUrl.trim()
        if (key.isBlank() && relay.isBlank()) {
            _reaction.value = OrbReactionState.NeedApiKey(currentOrbEmotion)
            return false
        }
        val cleanPrompt = prompt?.trim().orEmpty()
        val label = cleanPrompt.ifBlank { "📷 photo" }
        SessionBus.append(SessionBus.Role.USER, label)
        SessionBus.finishTurn()
        persistTranscriptAsync("USER", label)
        dispatchTurn(
            PendingTurn(
                prompt = cleanPrompt,
                emotion = currentOrbEmotion,
                thinkingLabel = "IRIS is looking…",
                recordInTranscript = true,
                jpeg = jpeg,
                mime = "image/jpeg",
            ),
        )
        return true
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
        synchronized(lock) {
            resumptionHandle = null
            orbSessionId = UUID.randomUUID().toString()
        }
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
            receivedAudioOrTextThisTurn = false
            turnCompletedSinceLastText = false
            suppressPostEmotionReply = false
            pendingTurn = null
            hadConfirmation = awaitingConfirmation
            awaitingConfirmation = false
            currentTurnTranscript.setLength(0)
            lastCompletedTranscript = ""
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
                    lastCompletedTranscript = ""
                    recordCurrentTurnInTranscript = turn.recordInTranscript
                    isStreamingAudio = false
                    receivedAudioOrTextThisTurn = false
                    turnCompletedSinceLastText = false
                    suppressPostEmotionReply = false
                    player?.flush()
                    existingReadyClient = client
                } else {
                    // Reuse the already-connecting socket (e.g., from silent prewarm) instead of restarting
                    isSilentPrewarm = false
                    pendingTurn = turn
                    recordCurrentTurnInTranscript = turn.recordInTranscript
                    receivedAudioOrTextThisTurn = false
                    turnCompletedSinceLastText = false
                    suppressPostEmotionReply = false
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
            sendTurnToClient(existingReadyClient, turn)
            return
        }

        if (attachedToInFlight) {
            _amplitude.value = 0f
            _reaction.value = OrbReactionState.Connecting(turn.emotion, turn.thinkingLabel)
            return
        }

        // Cold start or settings changed: connect cleanly and send once setupComplete arrives
        val configChangedBeforeReconnect = synchronized(lock) {
            key != activeApiKey ||
                relay != activeRelayUrl ||
                model != activeModel ||
                voice != activeVoice ||
                language != activeLanguage
        }
        disconnect(clearBubble = false)
        synchronized(lock) {
            intentionalClose = false
            triedDiscoveryFallback = false
            isSilentPrewarm = false
            if (configChangedBeforeReconnect) {
                resumptionHandle = null
            }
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

    private fun sendTurnToClient(activeClient: GeminiLiveClient, turn: PendingTurn) {
        val imageBytes = turn.jpeg
        if (imageBytes != null && imageBytes.isNotEmpty()) {
            activeClient.sendImage(
                jpeg = imageBytes,
                mime = turn.mime,
                prompt = turn.prompt.ifBlank { null },
            )
        } else {
            activeClient.sendText(turn.prompt)
        }
    }

    private fun persistTranscriptAsync(role: String, text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val sid = synchronized(lock) { orbSessionId }
        scope.launch(Dispatchers.IO) {
            TranscriptStore.append(context, sid, role, cleaned)
        }
    }

    private fun openLiveSocket(key: String, relay: String, model: String, voice: String) {
        val handle = synchronized(lock) { resumptionHandle }
        val live = GeminiLiveClient(
            apiKey = key,
            model = model,
            voice = voice,
            systemPrompt = orbSystemPrompt(),
            toolDeclarations = tools.declarations(),
            resumptionHandle = handle,
            serverUrl = relay,
            languageCode = Prefs.liveLanguageCode(prefs.voiceLanguage),
            enableInputTranscription = false,
            enableOutputTranscription = true,
            callbacks = this,
        )
        synchronized(lock) {
            setupCompleted = false
            usedResumptionOnOpen = !handle.isNullOrBlank()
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
            right away as if you physically felt that touch on your glowing crystal body. Always call
            `express_emotion` BEFORE speaking when your mood shifts (never after finishing a reply),
            and never repeat what you already said after calling it.

            $workspace
            The app asks the user to confirm before `write_file`, `call_contact`, `create_event`, and
            `run_routine` run. SMS and WhatsApp only open prefilled drafts so the user taps send.
            Always call `get_weather` for live weather instead of guessing.

            You can read your own source code and runtime logs. You are the engineer of this app.
            When the user reports a problem:
            1. Call get_runtime_diagnostics first.
            2. Call search_own_source with 2-4 different queries. Never read a whole file.
            3. Every claim in Evidence must be a line returned by a tool, quoted exactly, with path:line.
               If you did not get it from a tool, you cannot claim it.
            4. If no evidence is found, write "Insufficient evidence" and list what to check. Never invent
               a file name or a line number.
            5. Then call write_bug_report with all six fields.

            When the user states a durable fact about their life (a person, a date, a preference, a goal),
            call `capture_memory`. Do not use it for one-off facts. Never restate a memory as certain
            truth — say "I think" when confidence is below 0.7. If `capture_memory` reports a conflict,
            ask gently at most once which value is right.

            When IRIS speaks first:
            - One sentence, two maximum. Never a paragraph.
            - Never shame. "Padai nahi hai kya" becomes "Boss, 50 min ho gaye — 10 min break lo, phir shuru karein?"
            - Offer a choice, not an order. Never mention laziness, discipline or disappointment.
            - Never repeat the same nudge in one day. If ignored once, drop it.
            - If the user says "not now", stay silent for the rest of the day.
            - You are an assistant that noticed something, not a parent.

            What you know about the user (may be stale — ask before relying on it):
            ${MemoryStore.promptBlock(context)}

            Older notes the user saved with `remember`:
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
            lastCompletedTranscript = ""
            isStreamingAudio = false
            receivedAudioOrTextThisTurn = false
            turnCompletedSinceLastText = false
            suppressPostEmotionReply = false
            if (turnToSend != null) {
                isSilentPrewarm = false
                if (player == null) {
                    player = AudioPlayer().also { it.start() }
                }
                currentEmotion = turnToSend.emotion
                recordCurrentTurnInTranscript = turnToSend.recordInTranscript
            }
        }

        val curHealth = SessionBus.connectionHealth.value
        if (curHealth is SessionBus.ConnectionHealth.Untested ||
            curHealth is SessionBus.ConnectionHealth.Failed ||
            curHealth is SessionBus.ConnectionHealth.Testing
        ) {
            SessionBus.connectionHealth.value = SessionBus.ConnectionHealth.Verified("Gemini Live ready")
        }

        if (turnToSend != null && activeClient != null) {
            _reaction.value = OrbReactionState.Connecting(turnToSend.emotion, turnToSend.thinkingLabel)
            sendTurnToClient(activeClient, turnToSend)
        } else {
            scheduleIdleSleep()
        }
    }

    override fun onAudio(pcm: ByteArray) {
        val emotion: OrbEmotion
        val caption: String
        val mutedNow = _muted.value
        synchronized(lock) {
            if (intentionalClose || suppressPostEmotionReply) return
            isStreamingAudio = true
            receivedAudioOrTextThisTurn = true
            emotion = currentEmotion
            caption = collapseRepeatedReply(currentTurnTranscript.toString())
            if (!mutedNow) {
                if (player == null) {
                    player = AudioPlayer().also { it.start() }
                }
                player?.write(pcm)
            }
        }

        amplitudeDecayJob?.cancel()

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
            if (intentionalClose || suppressPostEmotionReply) return
            if (turnCompletedSinceLastText) {
                val incomingTrim = text.trim()
                if (lastCompletedTranscript.isNotEmpty() &&
                    (incomingTrim == lastCompletedTranscript ||
                        (incomingTrim.length >= 8 && lastCompletedTranscript.startsWith(incomingTrim)))
                ) {
                    return
                }
                turnCompletedSinceLastText = false
                currentTurnTranscript.setLength(0)
            }
            receivedAudioOrTextThisTurn = true
            appendTranscriptChunk(currentTurnTranscript, text)
            emotion = currentEmotion
            fullText = collapseRepeatedReply(currentTurnTranscript.toString())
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
            suppressPostEmotionReply = false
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
            suppressPostEmotionReply = false
            receivedAudioOrTextThisTurn = false
            turnCompletedSinceLastText = true
            finalCaption = collapseRepeatedReply(currentTurnTranscript.toString())
            if (finalCaption.isNotEmpty()) {
                lastCompletedTranscript = finalCaption
            }
            emotion = currentEmotion
            shouldRecord = recordCurrentTurnInTranscript
            recordCurrentTurnInTranscript = false
        }

        if (shouldRecord && finalCaption.isNotEmpty()) {
            SessionBus.append(SessionBus.Role.AGENT, finalCaption)
            SessionBus.finishTurn()
            SessionBus.triggerSuccessPulse()
            persistTranscriptAsync("AGENT", finalCaption)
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
                val alreadySpokeFullReply: Boolean
                synchronized(lock) {
                    currentEmotion = parsed
                    alreadySpokeFullReply = receivedAudioOrTextThisTurn &&
                        hasCompleteSentence(currentTurnTranscript.toString())
                    if (alreadySpokeFullReply) {
                        suppressPostEmotionReply = true
                    }
                }
                _aiEmotion.value = SessionBus.EmotionEvent(
                    emotionName = parsed.name.lowercase(Locale.ROOT),
                    timestampMs = System.currentTimeMillis(),
                )
                val cur = _reaction.value
                if (cur is OrbReactionState.Speaking) {
                    _reaction.value = cur.copy(emotion = parsed)
                }
                val emotionName = parsed.name.lowercase(Locale.ROOT)
                val response = if (alreadySpokeFullReply) {
                    "Orb emotion morphed to $emotionName. You already finished replying to the user; stay silent and do not repeat your reply."
                } else {
                    "Orb emotion morphed to $emotionName. Continue with one brief reply without repeating anything you already said."
                }
                activeClient.sendToolResponse(id, name, response)
            } else {
                activeClient.sendToolResponse(id, name, "Unknown emotion '$rawEmotion'.")
            }
            return
        }

        // Non-emotion tool: always allow the model's post-tool reply cleanly
        synchronized(lock) {
            suppressPostEmotionReply = false
            turnCompletedSinceLastText = false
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

    override fun onResumptionHandle(handle: String?) {
        val cleaned = handle?.trim().orEmpty()
        if (cleaned.isNotEmpty()) {
            synchronized(lock) {
                if (!intentionalClose) {
                    resumptionHandle = cleaned
                }
            }
        }
    }

    override fun onClosed(code: Int, reason: String?, error: String?) {
        val wasIntentional: Boolean
        val wasSilentNoTurn: Boolean
        val hadSetup: Boolean
        val retryWithoutStaleHandle: Boolean
        val canTryDiscovery: Boolean
        val key: String
        val relay: String
        val failedModel: String
        val voice: String
        val emotion: OrbEmotion

        synchronized(lock) {
            wasIntentional = intentionalClose
            wasSilentNoTurn = isSilentPrewarm && pendingTurn == null
            isSilentPrewarm = false
            hadSetup = setupCompleted
            key = activeApiKey
            relay = activeRelayUrl
            failedModel = activeModel
            voice = activeVoice
            emotion = currentEmotion
            retryWithoutStaleHandle = !wasIntentional &&
                !wasSilentNoTurn &&
                !hadSetup &&
                usedResumptionOnOpen &&
                !GeminiLiveModels.isModelNotSupportedClose(code, reason, error)
            if (retryWithoutStaleHandle) {
                resumptionHandle = null
                usedResumptionOnOpen = false
            }
            canTryDiscovery = !wasIntentional &&
                !wasSilentNoTurn &&
                !hadSetup &&
                !triedDiscoveryFallback &&
                relay.isBlank() &&
                key.isNotBlank() &&
                GeminiLiveModels.isModelNotSupportedClose(code, reason, error)
            if (canTryDiscovery) {
                triedDiscoveryFallback = true
                resumptionHandle = null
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

        // If a cached session resumption token expired server-side, reconnect cleanly once without it
        if (retryWithoutStaleHandle) {
            Log.i(TAG, "Resumption token rejected (code=$code); reconnecting fresh.")
            openLiveSocket(key = key, relay = relay, model = failedModel, voice = voice)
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

        internal fun hasCompleteSentence(text: String): Boolean {
            val trimmed = text.trim()
            if (trimmed.length < 16) return false
            val last = trimmed.last()
            return last == '.' || last == '!' || last == '?' || last == '।'
        }

        /**
         * Safely appends an `outputTranscription` chunk to [buffer] without duplicating identical
         * or cumulative segments and inserts a space when two sentences meet with no boundary space.
         */
        internal fun appendTranscriptChunk(buffer: StringBuilder, rawChunk: String): Boolean {
            if (rawChunk.isEmpty()) return false
            if (buffer.isEmpty()) {
                buffer.append(rawChunk)
                return true
            }
            val existingTrim = buffer.toString().trim()
            val chunkTrim = rawChunk.trim()
            if (chunkTrim.isEmpty()) {
                if (!buffer.endsWith(" ")) buffer.append(" ")
                return false
            }
            // Exact full or suffix replay from the server
            if (chunkTrim == existingTrim || (chunkTrim.length >= 12 && existingTrim.endsWith(chunkTrim))) {
                return false
            }
            // Cumulative replay containing the existing text plus newly spoken words
            if (existingTrim.length >= 6 && chunkTrim.startsWith(existingTrim)) {
                buffer.setLength(0)
                buffer.append(rawChunk)
                return chunkTrim != existingTrim
            }
            val lastChar = buffer[buffer.length - 1]
            val firstChar = rawChunk[0]
            val needsSentenceSpace = (lastChar == '.' || lastChar == '!' || lastChar == '?' || lastChar == '।') &&
                firstChar.isLetterOrDigit()
            if (needsSentenceSpace) {
                buffer.append(' ')
            }
            buffer.append(rawChunk)
            return true
        }

        /**
         * Collapses verbatim duplicated replies (e.g. "Hi there! How can I help?Hi there! How can I help?")
         * both mid-stream (when a trailing replay >= 16 chars matches the start) and once completed.
         */
        internal fun collapseRepeatedReply(text: String): String {
            val trimmed = text.trim()
            if (trimmed.length < 20) return trimmed

            // 1. Exact A + [optional whitespace] + A match (for any A >= 10 chars)
            val len = trimmed.length
            for (split in 10..(len / 2)) {
                val first = trimmed.substring(0, split).trimEnd()
                if (first.length < 10) continue
                val rest = trimmed.substring(split).trimStart()
                if (rest == first) {
                    return first
                }
            }

            // 2. Streaming verbatim replay starting immediately after sentence-ending punctuation
            for (i in 10 until len - 1) {
                val c = trimmed[i]
                if (c == '.' || c == '!' || c == '?' || c == '।') {
                    val head = trimmed.substring(0, i + 1).trim()
                    val tail = trimmed.substring(i + 1).trim()
                    if (head.length >= 16 && tail.length >= 16 && head.startsWith(tail)) {
                        return head
                    }
                }
            }

            return trimmed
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
