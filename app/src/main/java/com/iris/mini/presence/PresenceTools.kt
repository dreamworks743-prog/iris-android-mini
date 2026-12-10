package com.iris.mini.presence

import android.content.Context
import com.iris.mini.data.Prefs
import com.iris.mini.tools.ToolResult

/**
 * Feature B7 — Three Presence tools (`presence_status`, `presence_nudge`, `presence_set_quiet`).
 * Strictly honest: if Usage Access is missing, reports it clearly without guessing.
 */
class PresenceTools(private val context: Context) {

    fun presenceStatus(): ToolResult {
        if (!Signals.hasUsageAccess(context)) {
            return ToolResult(
                ok = false,
                text = "Error: I cannot see your screen activity — enable Usage Access in Settings → Presence first.",
            )
        }
        val snap = PresenceObserver.evaluateNow(context, recordEvent = false)
        val screen = if (snap.screenOn) "screen on" else "screen off"
        val audio = if (snap.headphones) "headphones" else "no headphones"
        val wouldSpeak = when (val d = snap.decision) {
            is Decision.Speak -> "yes — ${d.reason}"
            is Decision.Suppress -> "no — ${d.reason}"
        }
        return ToolResult(
            ok = true,
            text = "Right now: ${snap.appLabel} (${snap.category}), ${snap.minutesInApp} min, $screen, $audio. " +
                "Would I speak? $wouldSpeak.",
        )
    }

    fun presenceNudge(text: String): ToolResult {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) {
            return ToolResult(false, "Error: Provide the short nudge sentence to speak.")
        }
        PresenceObserver.triggerManualNudge(context, cleaned)
        return ToolResult(true, "Delivered gentle nudge: \"$cleaned\".")
    }

    fun presenceSetQuiet(startHour: Int, endHour: Int): ToolResult {
        if (startHour !in 0..23 || endHour !in 0..23) {
            return ToolResult(false, "Error: Quiet hours must be between 0 and 23.")
        }
        val prefs = Prefs(context)
        prefs.presenceQuietStart = startHour
        prefs.presenceQuietEnd = endHour
        return ToolResult(
            ok = true,
            text = "Presence quiet hours updated to ${String.format("%02d:00", startHour)}–${String.format("%02d:00", endHour)}.",
        )
    }
}
