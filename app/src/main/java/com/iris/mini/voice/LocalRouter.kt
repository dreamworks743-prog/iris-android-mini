package com.iris.mini.voice

import android.content.Context
import com.iris.mini.tools.ToolRegistry
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Deterministic intent router — Phase 4's cheap half.
 *
 * Anything it recognises is answered on the device with no network and no model: zero
 * tokens, zero latency, works in a lift. Everything else returns null and goes to the cloud
 * session. Calls and file writes are deliberately NOT here, because the local path has no
 * approval sheet and those two must always ask.
 */
object LocalRouter {

    data class Answer(val text: String, val ok: Boolean)

    private val TIME = Regex("""\b(what('s| is) the time|what time is it|time is it|current time|kitna baja)\b""")
    private val DATE = Regex("""\b(what('s| is) the date|what('s| is) today|today'?s date|which day is it|aaj ki tarikh)\b""")
    private val ALARM = Regex("""\bset (?:an? )?alarm (?:for |at )?(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""")
    private val TIMER = Regex("""\bset (?:a )?timer (?:for )?(\d{1,3})\s*(second|sec|minute|min|hour|hr)s?\b""")
    private val VOLUME = Regex("""\b(volume (up|down)|louder|quieter|turn it up|turn it down|mute|unmute|max volume)\b""")
    private val MEDIA = Regex("""\b(pause|resume|play|next (song|track)|previous (song|track)|skip|stop music)\b""")
    private val SETTINGS = Regex("""\bopen (wifi|wi-fi|bluetooth|display|sound|apps|location|data|battery) settings\b""")
    private val REMEMBER = Regex("""\bremember (?:that )?(.+)$""")
    private val RECALL = Regex("""\b(what do you remember|list memories|recall)\b""")

    /** Returns null when the utterance is not a deterministic command. */
    fun route(context: Context, input: String): Answer? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase(Locale.ROOT)
        val registry = ToolRegistry(context)

        fun call(name: String, args: JSONObject): Answer {
            val result = registry.execute(name, args)
            return Answer(result.text, result.ok)
        }

        ALARM.find(lower)?.let { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@let
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            val suffix = match.groupValues[3]
            val hour24 = when {
                suffix == "pm" && hour < 12 -> hour + 12
                suffix == "am" && hour == 12 -> 0
                else -> hour
            }
            return call("set_alarm", JSONObject().put("hour", hour24).put("minute", minute))
        }

        TIMER.find(lower)?.let { match ->
            val amount = match.groupValues[1].toIntOrNull() ?: return@let
            val unit = match.groupValues[2]
            val seconds = when {
                unit.startsWith("sec") -> amount
                unit.startsWith("min") -> amount * 60
                else -> amount * 3600
            }
            return call("set_timer", JSONObject().put("seconds", seconds))
        }

        if (TIME.containsMatchIn(lower)) return call("get_time", JSONObject())

        if (DATE.containsMatchIn(lower)) {
            val today = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH))
            return Answer("Today is $today.", true)
        }

        VOLUME.find(lower)?.let { match ->
            val level = when {
                match.value.contains("up") || match.value.contains("louder") -> "up"
                match.value.contains("down") || match.value.contains("quieter") -> "down"
                match.value.contains("unmute") -> "unmute"
                match.value.contains("mute") -> "mute"
                else -> "max"
            }
            return call("set_volume", JSONObject().put("level", level))
        }

        MEDIA.find(lower)?.let { match ->
            val action = when {
                match.value.startsWith("pause") -> "pause"
                match.value.startsWith("play") || match.value.startsWith("resume") -> "play"
                match.value.contains("next") || match.value.contains("skip") -> "next"
                match.value.contains("previous") -> "previous"
                else -> "stop"
            }
            return call("media_control", JSONObject().put("action", action))
        }

        SETTINGS.find(lower)?.let { match ->
            return call("open_settings", JSONObject().put("screen", match.groupValues[1]))
        }

        if (RECALL.containsMatchIn(lower)) return call("recall", JSONObject())

        REMEMBER.find(text)?.let { match ->
            val fact = match.groupValues[1].trim()
            if (fact.length > 2) return call("remember", JSONObject().put("text", fact))
        }

        return null
    }

    /** Shown when local mode is on and the router had nothing to say. */
    fun fallbackMessage(): String =
        "Local mode handles: time, date, alarms, timers, volume, media control, settings " +
            "shortcuts and remembering facts. Start a session for anything else."
}
