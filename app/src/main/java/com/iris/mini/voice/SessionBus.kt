package com.iris.mini.voice

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-local session state, shared between the foreground service and the UI.
 *
 * Combines Phase 2-5 tool approval confirmation flow with truthful real-time activity,
 * audio amplitude, and connection telemetry for the Living Particle Orb.
 */
object SessionBus {

    enum class State { Idle, Connecting, Live, Error }

    enum class Activity {
        Idle,
        Connecting,
        Listening,
        Thinking,
        Speaking,
        Working,
        Error,
    }

    sealed class ConnectionHealth {
        data object Untested : ConnectionHealth()
        data object Testing : ConnectionHealth()
        data object Connected : ConnectionHealth()
        data class Verified(val detail: String) : ConnectionHealth()
        data class Failed(val reason: String) : ConnectionHealth()
    }

    enum class Role { USER, AGENT, SYSTEM }

    data class Message(
        val id: Long,
        val role: Role,
        val text: String,
        val final: Boolean = false,
    )

    /** A tool waiting for the user to approve it. The session coroutine is suspended on it. */
    data class Confirmation(
        val tool: String,
        val summary: String,
        val deferred: CompletableDeferred<Boolean>,
    )

    /** An AI-triggered emotion update that morphs the 3D Living Particle Orb. */
    data class EmotionEvent(
        val emotionName: String,
        val timestampMs: Long = System.currentTimeMillis(),
    )

    val state = MutableStateFlow(State.Idle)
    val activity = MutableStateFlow(Activity.Idle)
    val status = MutableStateFlow("Ready")
    val activeToolLabel = MutableStateFlow<String?>(null)
    val amplitude = MutableStateFlow(0f)
    val micAmplitude = MutableStateFlow(0f)
    val micAvailable = MutableStateFlow(false)
    val canSendText = MutableStateFlow(false)
    val connectionHealth = MutableStateFlow<ConnectionHealth>(ConnectionHealth.Untested)
    val lastSuccessPulseMs = MutableStateFlow(0L)
    val aiEmotion = MutableStateFlow<EmotionEvent?>(null)
    val messages = MutableStateFlow<List<Message>>(emptyList())
    val pending = MutableStateFlow<Confirmation?>(null)
    val wakeWordActive = MutableStateFlow(false)

    /** Set by the session so the UI can send typed turns without a microphone. */
    @Volatile
    var sendText: ((String) -> Unit)? = null

    /** Set by the live session so orb touch gestures can cue Gemini Live without cluttering chat. */
    @Volatile
    var sendOrbGestureCue: ((String) -> Unit)? = null

    /** Set by the live session so CameraSheet (F4) and ScreenCaptureService (F12) can send JPEG frames. */
    @Volatile
    var sendPhoto: ((ByteArray, String?) -> Boolean)? = null

    /** Set by VoiceScreen so ScreenCaptureService can route one-shot screenshots through OrbLiveVoiceEngine when mic is off. */
    @Volatile
    var sendOrbPhoto: ((ByteArray, String?) -> Boolean)? = null

    private var nextId = 1L

    fun set(
        newState: State,
        text: String,
        newActivity: Activity = when (newState) {
            State.Idle -> Activity.Idle
            State.Connecting -> Activity.Connecting
            State.Live -> Activity.Listening
            State.Error -> Activity.Error
        },
    ) {
        state.value = newState
        activity.value = newActivity
        status.value = text
        if (newState == State.Idle || newState == State.Error) {
            amplitude.value = 0f
            micAmplitude.value = 0f
            activeToolLabel.value = null
            canSendText.value = false
            micAvailable.value = false
            resolveConfirmation(false)
        }
    }

    fun setActivity(newActivity: Activity, text: String? = null, toolLabel: String? = null) {
        activity.value = newActivity
        if (text != null) status.value = text
        activeToolLabel.value = if (newActivity == Activity.Working) toolLabel else null
        if (newActivity != Activity.Speaking) {
            amplitude.value = 0f
        }
    }

    fun triggerSuccessPulse() {
        lastSuccessPulseMs.value = System.currentTimeMillis()
    }

    fun emitAiEmotion(emotionName: String) {
        val cleaned = emotionName.trim()
        if (cleaned.isNotEmpty()) {
            aiEmotion.value = EmotionEvent(cleaned, System.currentTimeMillis())
        }
    }

    fun clearAiEmotion() {
        aiEmotion.value = null
    }

    fun append(role: Role, chunk: String) {
        if (chunk.isEmpty()) return
        messages.update { current ->
            val last = current.lastOrNull()
            if (last != null && last.role == role && !last.final) {
                val updatedText = if (role == Role.AGENT) {
                    val buf = StringBuilder(last.text)
                    OrbLiveVoiceEngine.appendTranscriptChunk(buf, chunk)
                    val collapsed = OrbLiveVoiceEngine.collapseRepeatedReply(buf.toString())
                    // Preserve trailing space for streaming word chunks like "Hello " + "world"
                    if (buf.endsWith(" ") && collapsed == buf.toString().trim()) "$collapsed " else collapsed
                } else {
                    last.text + chunk
                }
                current.dropLast(1) + last.copy(text = updatedText)
            } else {
                val initialText = if (role == Role.AGENT) {
                    val collapsed = OrbLiveVoiceEngine.collapseRepeatedReply(chunk)
                    if (chunk.endsWith(" ") && collapsed == chunk.trim()) "$collapsed " else collapsed
                } else {
                    chunk
                }
                current + Message(nextId++, role, initialText, final = false)
            }
        }
    }

    fun finishTurn() {
        messages.update { current ->
            if (current.isEmpty()) current
            else current.dropLast(1) + current.last().copy(final = true)
        }
    }

    fun note(text: String) {
        messages.update { it + Message(nextId++, Role.SYSTEM, text, final = true) }
    }

    fun clear() {
        messages.value = emptyList()
    }

    fun requestConfirmation(tool: String, summary: String): CompletableDeferred<Boolean> {
        resolveConfirmation(false)
        val deferred = CompletableDeferred<Boolean>()
        pending.value = Confirmation(tool, summary, deferred)
        return deferred
    }

    fun resolveConfirmation(approved: Boolean) {
        val current = pending.value ?: return
        pending.value = null
        if (!current.deferred.isCompleted) current.deferred.complete(approved)
    }
}
