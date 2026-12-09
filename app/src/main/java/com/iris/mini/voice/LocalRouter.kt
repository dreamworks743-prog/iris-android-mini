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

    internal data class ParsedIntent(
        val tool: String,
        val args: Map<String, Any> = emptyMap(),
        val directReply: String? = null,
    )

    private val TIME = Regex("""\b(what('s| is) the time|what time is it|time is it|current time|kitna baja)\b""")
    private val DATE = Regex("""\b(what('s| is) the date|what('s| is) today|today'?s date|which day is it|aaj ki tarikh)\b""")
    private val ALARM = Regex("""\bset (?:an? )?alarm (?:for |at )?(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""")
    private val ALARM_HI = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje)?\s*(?:ka\s+)?alarm lagao\b|\balarm lagao\s+(?:for\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje)?\b""")
    private val TIMER = Regex("""\bset (?:a )?timer (?:for )?(\d{1,3})\s*(second|sec|minute|min|hour|hr)s?\b""")
    private val TIMER_HI = Regex("""\b(\d{1,3})\s*(second|sec|minute|min|hour|hr)s?\s*(?:ka\s+)?timer lagao\b|\btimer lagao\s+(\d{1,3})\s*(second|sec|minute|min|hour|hr)s?\b""")
    private val VOLUME = Regex("""\b(volume (up|down)|louder|quieter|turn it up|turn it down|mute|unmute|max volume|awaaz badhao|awaaz kam karo)\b""")
    private val MEDIA = Regex("""\b(pause|resume|play|next (song|track)|previous (song|track)|skip|stop music|gaana roko)\b""")
    private val SETTINGS = Regex("""\bopen (wifi|wi-fi|bluetooth|display|sound|apps|location|data|battery) settings\b""")
    private val REMEMBER = Regex("""\b(?:remember(?: that)?|yaad rakho(?: ki)?)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val RECALL = Regex("""\b(what do you remember|list memories|recall)\b""")
    private val WHATSAPP = Regex("""\bwhatsapp\s+(.+?)\s+(?:ko|to|saying|that)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val NAVIGATE_PREFIX = Regex("""\b(?:navigate(?:\s+to)?|le chalo|raasta batao|directions to)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val NAVIGATE_SUFFIX = Regex("""^(.+?)\s+(?:le chalo|ka raasta batao)\s*$""", RegexOption.IGNORE_CASE)
    private val WEATHER_EN = Regex("""\bweather(?:\s+(?:in|for|at))?\s+([a-zA-Z][a-zA-Z\s.-]{1,40})$""", RegexOption.IGNORE_CASE)
    private val WEATHER_HI = Regex("""^([a-zA-Z][a-zA-Z\s.-]{1,40})\s+ka\s+mausam\b|\bmausam\s+(?:in\s+)?([a-zA-Z][a-zA-Z\s.-]{1,40})$""", RegexOption.IGNORE_CASE)
    private val SEARCH_YOUTUBE = Regex(
        """^(?:please\s+)?(?:search\s+youtube\s+(?:for\s+)?(.+)|youtube\s+(?:search|pe|par)\s+(.+?)(?:\s+(?:chalao|search\s+karo|play\s+karo))?|(?:search|play)\s+(.+?)\s+on\s+youtube)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SEARCH_GOOGLE = Regex(
        """^(?:please\s+)?(?:search\s+google\s+(?:for\s+)?(.+)|google\s+(?:search|pe|par)\s+(.+?)(?:\s+search\s+karo)?|search\s+(.+?)\s+on\s+google)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val OPEN_URL = Regex(
        """^(?:please\s+)?(?:open|go\s+to|visit)\s+((?:https?://\S+)|(?:www\.\S+)|(?:[a-zA-Z0-9-]+\.(?:com|org|net|in|io|dev|ai|co|edu|gov)(?:/\S*)?))[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val OPEN_APP_EN = Regex(
        """^(?:please\s+)?(?:(?:can|could)\s+you\s+)?(?:open|launch)\s+(?:the\s+)?([a-zA-Z0-9][a-zA-Z0-9 +.&'-]{0,28}?)(?:\s+app)?(?:\s+please)?[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val OPEN_APP_HI = Regex(
        """^([a-zA-Z0-9][a-zA-Z0-9 +.&'-]{0,28}?)(?:\s+app)?\s+(?:kholo|khol\s+do|open\s+karo|chalu\s+karo)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val NON_APP_OPEN_PREFIXES = setOf(
        "a", "an", "my", "this", "that", "it", "up", "file", "folder", "door", "window", "chat", "conversation", "link", "url",
    )

    /** Pure intent matcher for JVM unit testing and deterministic routing. */
    internal fun parseIntent(input: String): ParsedIntent? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase(Locale.ROOT)

        ALARM.find(lower)?.let { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@let
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            val hour24 = to24Hour(hour, match.groupValues[3])
            return ParsedIntent("set_alarm", mapOf("hour" to hour24, "minute" to minute))
        }

        ALARM_HI.find(lower)?.let { match ->
            val hStr = match.groupValues[1].ifEmpty { match.groupValues[4] }
            val mStr = match.groupValues[2].ifEmpty { match.groupValues[5] }
            val suffix = match.groupValues[3].ifEmpty { match.groupValues[6] }
            val hour = hStr.toIntOrNull() ?: return@let
            val minute = mStr.toIntOrNull() ?: 0
            val hour24 = to24Hour(hour, suffix)
            return ParsedIntent("set_alarm", mapOf("hour" to hour24, "minute" to minute))
        }

        TIMER.find(lower)?.let { match ->
            val amount = match.groupValues[1].toIntOrNull() ?: return@let
            val seconds = toSeconds(amount, match.groupValues[2])
            return ParsedIntent("set_timer", mapOf("seconds" to seconds))
        }

        TIMER_HI.find(lower)?.let { match ->
            val aStr = match.groupValues[1].ifEmpty { match.groupValues[3] }
            val unit = match.groupValues[2].ifEmpty { match.groupValues[4] }
            val amount = aStr.toIntOrNull() ?: return@let
            return ParsedIntent("set_timer", mapOf("seconds" to toSeconds(amount, unit)))
        }

        WHATSAPP.find(text)?.let { match ->
            val contact = match.groupValues[1].trim()
            val message = match.groupValues[2].trim()
            if (contact.isNotEmpty() && message.isNotEmpty()) {
                return ParsedIntent("send_whatsapp", mapOf("name" to contact, "message" to message))
            }
        }

        NAVIGATE_PREFIX.find(text)?.let { match ->
            val place = match.groupValues[1].trim()
            if (place.isNotEmpty()) {
                return ParsedIntent("navigate_to", mapOf("place" to place))
            }
        }

        NAVIGATE_SUFFIX.find(text)?.let { match ->
            val place = match.groupValues[1].trim()
            if (place.isNotEmpty()) {
                return ParsedIntent("navigate_to", mapOf("place" to place))
            }
        }

        WEATHER_EN.find(text)?.let { match ->
            val city = match.groupValues[1].trim().trimEnd('?', '.', '!')
            if (city.isNotEmpty()) {
                return ParsedIntent("get_weather", mapOf("city" to city))
            }
        }

        WEATHER_HI.find(text)?.let { match ->
            val city = match.groupValues[1].ifBlank { match.groupValues[2] }.trim().trimEnd('?', '.', '!')
            if (city.isNotEmpty()) {
                return ParsedIntent("get_weather", mapOf("city" to city))
            }
        }

        if (TIME.containsMatchIn(lower)) return ParsedIntent("get_time")

        if (DATE.containsMatchIn(lower)) {
            val today = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH))
            return ParsedIntent("get_date", directReply = "Today is $today.")
        }

        SEARCH_YOUTUBE.matchEntire(text)?.let { match ->
            val q = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()
            if (!q.isNullOrEmpty()) return ParsedIntent("search_youtube", mapOf("query" to q))
        }

        SEARCH_GOOGLE.matchEntire(text)?.let { match ->
            val q = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()
            if (!q.isNullOrEmpty()) return ParsedIntent("search_google", mapOf("query" to q))
        }

        VOLUME.find(lower)?.let { match ->
            val level = when {
                match.value.contains("up") || match.value.contains("louder") || match.value.contains("badhao") -> "up"
                match.value.contains("down") || match.value.contains("quieter") || match.value.contains("kam") -> "down"
                match.value.contains("unmute") -> "unmute"
                match.value.contains("mute") -> "mute"
                else -> "max"
            }
            return ParsedIntent("set_volume", mapOf("level" to level))
        }

        MEDIA.find(lower)?.let { match ->
            val action = when {
                match.value.startsWith("pause") || match.value.contains("roko") -> "pause"
                match.value.startsWith("play") || match.value.startsWith("resume") -> "play"
                match.value.contains("next") || match.value.contains("skip") -> "next"
                match.value.contains("previous") -> "previous"
                else -> "stop"
            }
            return ParsedIntent("media_control", mapOf("action" to action))
        }

        SETTINGS.find(lower)?.let { match ->
            return ParsedIntent("open_settings", mapOf("screen" to match.groupValues[1]))
        }

        OPEN_URL.matchEntire(text)?.let { match ->
            val url = match.groupValues[1].trim()
            if (url.isNotEmpty()) return ParsedIntent("open_url", mapOf("url" to url))
        }

        OPEN_APP_EN.matchEntire(text)?.let { match ->
            val candidate = match.groupValues[1].trim()
            val words = candidate.lowercase(Locale.ROOT).split(Regex("""\s+""")).filter { it.isNotEmpty() }
            if (words.size in 1..3 && words.first() !in NON_APP_OPEN_PREFIXES) {
                return ParsedIntent("open_app", mapOf("app_name" to candidate))
            }
        }

        OPEN_APP_HI.matchEntire(text)?.let { match ->
            val candidate = match.groupValues[1].trim()
            val words = candidate.lowercase(Locale.ROOT).split(Regex("""\s+""")).filter { it.isNotEmpty() }
            if (words.size in 1..3 && words.first() !in NON_APP_OPEN_PREFIXES) {
                return ParsedIntent("open_app", mapOf("app_name" to candidate))
            }
        }

        if (RECALL.containsMatchIn(lower)) return ParsedIntent("recall")

        REMEMBER.find(text)?.let { match ->
            val fact = match.groupValues[1].trim()
            if (fact.length > 2) return ParsedIntent("remember", mapOf("text" to fact))
        }

        return null
    }

    /** Returns null when the utterance is not a deterministic command. */
    fun route(context: Context, input: String): Answer? {
        val intent = parseIntent(input) ?: return null
        intent.directReply?.let { return Answer(it, true) }

        val args = JSONObject()
        intent.args.forEach { (k, v) -> args.put(k, v) }
        val result = ToolRegistry(context).execute(intent.tool, args)
        return Answer(result.text, result.ok)
    }

    private fun to24Hour(hour: Int, suffix: String): Int = when {
        suffix == "pm" && hour < 12 -> hour + 12
        suffix == "am" && hour == 12 -> 0
        else -> hour
    }

    private fun toSeconds(amount: Int, unit: String): Int = when {
        unit.startsWith("sec") -> amount
        unit.startsWith("min") -> amount * 60
        else -> amount * 3600
    }

    /** Shown when local mode is on and the router had nothing to say. */
    fun fallbackMessage(): String =
        "Local mode handles: opening apps & links, YouTube/Google search, time, date, alarms, timers, volume, media, WhatsApp, navigation, " +
            "weather, settings shortcuts, and remembering facts. Start a session for anything else."
}
