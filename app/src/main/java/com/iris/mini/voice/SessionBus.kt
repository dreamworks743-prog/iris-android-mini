package com.iris.mini.voice

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-local session state, shared between the foreground service and the UI.
 *
 * The service owns the session; the UI only observes. This replaces the Socket.IO bridge
 * from the desktop build (transcript_chunk / turn_complete / system_status).
 */
object SessionBus {

    enum class State { Idle, Connecting, Live, Error }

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

    val state = MutableStateFlow(State.Idle)
    val status = MutableStateFlow("Idle")
    val amplitude = MutableStateFlow(0f)
    val messages = MutableStateFlow<List<Message>>(emptyList())
    val pending = MutableStateFlow<Confirmation?>(null)

    /** Set by the session so the UI can send typed turns without a microphone. */
    @Volatile
    var sendText: ((String) -> Unit)? = null

    private var nextId = 1L

    fun set(newState: State, text: String) {
        state.value = newState
        status.value = text
        if (newState == State.Idle || newState == State.Error) {
            amplitude.value = 0f
            resolveConfirmation(false)
        }
    }

    fun append(role: Role, chunk: String) {
        if (chunk.isEmpty()) return
        messages.update { current ->
            val last = current.lastOrNull()
            if (last != null && last.role == role && !last.final) {
                current.dropLast(1) + last.copy(text = last.text + chunk)
            } else {
                current + Message(nextId++, role, chunk, final = false)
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
