package com.iris.mini.tools

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Phase 3 + Feature Upgrade platform intents: alarms, timers, contacts, calls, SMS drafts,
 * WhatsApp handoff, turn-by-turn navigation, calendar read/create, volume, media, settings.
 *
 * Everything here is an intent, ContentResolver query, or AudioManager call — zero new libraries.
 * Outbound messages and calendar creation hand off to the system app so the user confirms inside it.
 */
class DeviceTools(private val context: Context) {

    fun setAlarm(hour: Int, minute: Int, label: String): ToolResult {
        if (hour !in 0..23) return fail("Hour must be 0–23, got $hour.")
        if (minute !in 0..59) return fail("Minute must be 0–59, got $minute.")

        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "IRIS alarm" })
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)

        return launch(intent, "Alarm set for ${clock(hour, minute)}.")
    }

    fun setTimer(seconds: Int, label: String): ToolResult {
        if (seconds <= 0) return fail("Timer length must be more than zero seconds.")
        if (seconds > 24 * 60 * 60) return fail("That timer is longer than a day.")

        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "IRIS timer" })
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)

        return launch(intent, "Timer started for ${humanDuration(seconds)}.")
    }

    fun findContact(name: String): ToolResult {
        if (!has(Manifest.permission.READ_CONTACTS)) {
            return fail("I need contacts access for that. Enable it in Settings → Permissions.")
        }
        val match = lookup(name) ?: return fail("No contact called \"$name\" found.")
        return ToolResult(true, "${match.first} is ${match.second}.")
    }

    fun callContact(rawName: String): ToolResult {
        val name = rawName.trim()
        if (name.isEmpty()) return fail("Who should I call?")

        // A number spoken directly is fine — no contacts permission needed for that.
        val number = if (name.any { it.isDigit() }) {
            name.replace(" ", "").replace("-", "")
        } else {
            if (!has(Manifest.permission.READ_CONTACTS)) {
                return fail("I need contacts access to look up \"$name\". Enable it in Settings → Permissions.")
            }
            lookup(name)?.second ?: return fail("No contact called \"$name\" found.")
        }

        val canDialDirectly = has(Manifest.permission.CALL_PHONE)
        val action = if (canDialDirectly) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(number)}"))

        val result = launch(intent, "Calling $number.")
        return if (result.ok && !canDialDirectly) {
            ToolResult(true, "Opened the dialer for $number — the user has to press call.")
        } else {
            result
        }
    }

    fun draftMessage(rawName: String, body: String): ToolResult {
        val name = rawName.trim()
        if (name.isEmpty()) return fail("Who should the message go to?")

        val number = if (name.any { it.isDigit() }) {
            name.replace(" ", "").replace("-", "")
        } else {
            if (!has(Manifest.permission.READ_CONTACTS)) {
                return fail("I need contacts access to look up \"$name\". Enable it in Settings → Permissions.")
            }
            lookup(name)?.second ?: return fail("No contact called \"$name\" found.")
        }

        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))
            .putExtra("sms_body", body)

        return launch(intent, "Drafted a message to $number — the user sends it.")
    }

    /** F5 — Opens WhatsApp prefilled to a contact or phone number so the user taps send. */
    fun sendWhatsApp(rawName: String, message: String): ToolResult {
        val name = rawName.trim()
        if (name.isEmpty()) return fail("Who should I WhatsApp?")

        val (displayName, rawNumber) = if (name.any { it.isDigit() }) {
            name to name
        } else {
            if (!has(Manifest.permission.READ_CONTACTS)) {
                return fail("I need contacts access to look up \"$name\". Enable it in Settings → Permissions.")
            }
            val found = lookup(name) ?: return fail("No contact called \"$name\" found.")
            found.first to found.second
        }

        val normalized = normalizeToE164(rawNumber)
            ?: return fail("Could not format a valid phone number for \"$displayName\".")
        val uri = Uri.parse(buildWhatsAppUrl(normalized, message))

        val attempts = listOf(
            Intent(Intent.ACTION_VIEW, uri).setPackage("com.whatsapp"),
            Intent(Intent.ACTION_VIEW, uri).setPackage("com.whatsapp.w4b"),
            Intent(Intent.ACTION_VIEW, uri),
        )
        for (intent in attempts) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return ToolResult(true, "Opened WhatsApp for $displayName — press send.")
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
        return fail("WhatsApp is not installed and no browser is available on this phone.")
    }

    /** F6 — Opens turn-by-turn navigation in Maps, falling back to a universal geo: intent. */
    fun navigateTo(place: String): ToolResult {
        val cleaned = place.trim()
        if (cleaned.isEmpty()) return fail("Where would you like to navigate?")

        val spec = buildNavigationSpec(cleaned)
        if (spec.isCoordinates) {
            val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse(spec.primaryUri))
            return launch(geoIntent, "Opening navigation to $cleaned.")
        }

        val mapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse(spec.primaryUri))
            .setPackage("com.google.android.apps.maps")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(mapsIntent)
            return ToolResult(true, "Opening navigation to $cleaned.")
        } catch (_: ActivityNotFoundException) {
            // Fall back to universal geo: URI below
        } catch (_: SecurityException) {
            // Fall back to universal geo: URI below
        }

        val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(spec.fallbackUri))
        return launch(fallbackIntent, "Opening navigation to $cleaned.")
    }

    /** F7 — Reads upcoming calendar events for the next [daysAhead] days (requires READ_CALENDAR). */
    fun readCalendar(daysAhead: Int = 1): ToolResult {
        if (!has(Manifest.permission.READ_CALENDAR)) {
            return fail("I need calendar access. You can grant it in Settings.")
        }
        val days = daysAhead.coerceIn(1, 30)
        val now = System.currentTimeMillis()
        val end = now + days * 24L * 60L * 60L * 1000L

        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, now)
        ContentUris.appendId(uriBuilder, end)

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
        )
        val sortOrder = "${CalendarContract.Instances.BEGIN} ASC"

        val rows = mutableListOf<String>()
        val queryError = runCatching {
            context.contentResolver.query(
                uriBuilder.build(),
                projection,
                null,
                null,
                sortOrder,
            )?.use { cursor ->
                while (cursor.moveToNext() && rows.size < MAX_CALENDAR_ROWS) {
                    val title = cursor.getString(0)?.trim().orEmpty().ifBlank { "Untitled event" }
                    val startMs = cursor.getLong(1)
                    val location = cursor.getString(3)?.trim().orEmpty()
                    rows += formatCalendarEvent(title, startMs, location)
                }
            }
        }.exceptionOrNull()

        if (queryError != null) {
            return fail("Could not read your calendar (${queryError.javaClass.simpleName}).")
        }
        if (rows.isEmpty()) {
            val window = if (days == 1) "day" else "$days days"
            return ToolResult(true, "Your calendar is clear for the next $window.")
        }
        return ToolResult(true, "Upcoming events:\n" + rows.joinToString("\n"))
    }

    /** F7 — Opens the user's calendar app prefilled via ACTION_INSERT (no WRITE_CALENDAR needed). */
    fun createEvent(
        title: String,
        startIso: String,
        minutes: Int = 60,
        location: String = "",
    ): ToolResult {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return fail("What should I call the event?")

        val startMillis = parseEventStartMillis(startIso)
            ?: return fail("I could not parse \"$startIso\". Use YYYY-MM-DD HH:MM or ISO format.")

        val now = System.currentTimeMillis()
        if (startMillis < now - 60_000L) {
            return fail("That event time is in the past. Please choose a future date and time.")
        }

        val durationMinutes = minutes.coerceIn(5, 24 * 60)
        val endMillis = startMillis + durationMinutes * 60_000L

        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, cleanTitle)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        if (location.isNotBlank()) {
            intent.putExtra(CalendarContract.Events.EVENT_LOCATION, location.trim())
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            ToolResult(true, "Opened your calendar to save \"$cleanTitle\".")
        } catch (_: ActivityNotFoundException) {
            fail("no calendar app found.")
        } catch (t: Throwable) {
            fail("Could not open calendar (${t.javaClass.simpleName}).")
        }
    }

    fun setVolume(level: String): ToolResult {
        val audio = context.getSystemService(AudioManager::class.java)
            ?: return fail("No audio service on this device.")

        val stream = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(stream)
        val current = audio.getStreamVolume(stream)

        val target = when (level.trim().lowercase(Locale.ROOT)) {
            "", "up", "louder", "increase" -> (current + (max / 5).coerceAtLeast(1)).coerceAtMost(max)
            "down", "quieter", "decrease", "lower" -> (current - (max / 5).coerceAtLeast(1)).coerceAtLeast(0)
            "mute", "silent", "off" -> 0
            "max", "full", "loudest" -> max
            "unmute", "on" -> (max / 3).coerceAtLeast(1)
            else -> {
                val percent = level.trim().removeSuffix("%").toIntOrNull()
                    ?: return fail("Say a level like up, down, mute, max, or a number 0–100.")
                (max * percent.coerceIn(0, 100) / 100)
            }
        }

        return runCatching {
            audio.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
            val percent = if (max == 0) 0 else (target * 100 / max)
            ToolResult(true, "Media volume is now $percent percent.")
        }.getOrElse { fail("The volume change was blocked (${it.message}).") }
    }

    fun mediaControl(action: String): ToolResult {
        val audio = context.getSystemService(AudioManager::class.java)
            ?: return fail("No audio service on this device.")

        val key = when (action.trim().lowercase(Locale.ROOT)) {
            "play", "pause", "toggle", "play_pause", "playpause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "back", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return fail("Say play, pause, next, previous or stop.")
        }

        return runCatching {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            ToolResult(true, "Sent ${action.trim()} to the media player.")
        }.getOrElse {
            fail("This device did not accept the media key (${it.message}).")
        }
    }

    fun openSettings(screen: String): ToolResult {
        val action = when (screen.trim().lowercase(Locale.ROOT)) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "audio" -> Settings.ACTION_SOUND_SETTINGS
            "apps", "applications" -> Settings.ACTION_APPLICATION_SETTINGS
            "location", "gps" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "data", "network" -> Settings.ACTION_WIRELESS_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return launch(Intent(action), "Opened ${screen.ifBlank { "settings" }} settings.")
    }

    // ---- helpers ----

    private fun lookup(name: String): Pair<String, String>? {
        if (!has(Manifest.permission.READ_CONTACTS)) return null

        val uri = Uri.withAppendedPath(
            ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
            Uri.encode(name),
        )
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )

        return runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val display = cursor.getString(0) ?: name
                    val number = cursor.getString(1)
                    if (number.isNullOrBlank()) null else display to number
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun launch(intent: Intent, successText: String): ToolResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            ToolResult(true, successText)
        }.getOrElse {
            fail("No app on this phone can handle that action (${it.javaClass.simpleName}).")
        }
    }

    private fun has(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun fail(message: String) = ToolResult(false, "Error: $message")

    private fun clock(hour: Int, minute: Int): String {
        val suffix = if (hour < 12) "AM" else "PM"
        val h12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return String.format(Locale.ENGLISH, "%d:%02d %s", h12, minute, suffix)
    }

    private fun humanDuration(seconds: Int): String {
        val minutes = seconds / 60
        val rest = seconds % 60
        return when {
            minutes == 0 -> "$rest seconds"
            rest == 0 -> "$minutes minutes"
            else -> "$minutes minutes $rest seconds"
        }
    }

    companion object {
        const val DEFAULT_COUNTRY_CODE = "+91"
        private const val MAX_CALENDAR_ROWS = 10

        private val COORDS_REGEX = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*$""")

        private val EVENT_DATE_FORMATS = listOf(
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.ENGLISH),
        )

        data class NavigationSpec(
            val isCoordinates: Boolean,
            val primaryUri: String,
            val fallbackUri: String,
        )

        /**
         * Normalises a phone string to E.164 (e.g. "+919876543210").
         * Strips spaces/dashes/parens, drops leading 0s, and prefixes [defaultCountryCode]
         * when a 10-digit local number is supplied.
         */
        fun normalizeToE164(
            raw: String,
            defaultCountryCode: String = DEFAULT_COUNTRY_CODE,
        ): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val hasLeadingPlus = trimmed.startsWith("+")
            val digits = trimmed.filter { it.isDigit() }
            if (digits.length < 7) return null

            val normalized = when {
                hasLeadingPlus -> "+$digits"
                digits.startsWith("00") && digits.length > 9 -> "+${digits.drop(2)}"
                else -> {
                    val noZero = digits.trimStart('0')
                    when {
                        noZero.length == 10 -> "$defaultCountryCode$noZero"
                        noZero.length in 11..15 -> "+$noZero"
                        else -> return null
                    }
                }
            }
            return normalized
        }

        /** Pure JVM-safe URL builder for WhatsApp `wa.me` links. */
        fun buildWhatsAppUrl(e164Number: String, message: String): String {
            val bare = e164Number.removePrefix("+").filter { it.isDigit() }
            val encodedText = java.net.URLEncoder.encode(message.trim(), "UTF-8").replace("+", "%20")
            return "https://wa.me/$bare?text=$encodedText"
        }

        /** Pure JVM-safe URI builder for coordinate or place-name turn-by-turn navigation. */
        fun buildNavigationSpec(place: String): NavigationSpec {
            val cleaned = place.trim()
            val match = COORDS_REGEX.matchEntire(cleaned)
            if (match != null) {
                val lat = match.groupValues[1]
                val lon = match.groupValues[2]
                val uri = "geo:$lat,$lon?q=$lat,$lon(Destination)"
                return NavigationSpec(isCoordinates = true, primaryUri = uri, fallbackUri = uri)
            }
            val encoded = java.net.URLEncoder.encode(cleaned, "UTF-8").replace("+", "%20")
            return NavigationSpec(
                isCoordinates = false,
                primaryUri = "google.navigation:q=$encoded",
                fallbackUri = "geo:0,0?q=$encoded",
            )
        }

        /** Parses ISO (`2026-12-12T16:00`), `yyyy-MM-dd HH:mm`, or `dd/MM/yyyy HH:mm` into epoch millis. */
        fun parseEventStartMillis(
            raw: String,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): Long? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            // Accept instant timestamps with explicit offset/Z too
            runCatching { return Instant.parse(trimmed).toEpochMilli() }
            for (fmt in EVENT_DATE_FORMATS) {
                val parsed = runCatching { LocalDateTime.parse(trimmed, fmt) }.getOrNull()
                if (parsed != null) {
                    return parsed.atZone(zoneId).toInstant().toEpochMilli()
                }
            }
            return null
        }

        /** Formats a calendar row like `"• 14:30 — Project review (Conference room)"`. */
        fun formatCalendarEvent(
            title: String,
            startMillis: Long,
            location: String = "",
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): String {
            val time = Instant.ofEpochMilli(startMillis)
                .atZone(zoneId)
                .format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH))
            val locSuffix = if (location.isNotBlank()) " (${location.trim()})" else ""
            return "• $time — $title$locSuffix"
        }

        /** Human-readable confirmation summary for `create_event`. */
        fun formatEventConfirmation(title: String, startIso: String, minutes: Int): String {
            val startMs = parseEventStartMillis(startIso)
            val whenText = if (startMs != null) {
                Instant.ofEpochMilli(startMs)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMM 'at' HH:mm", Locale.ENGLISH))
            } else {
                startIso.ifBlank { "the requested time" }
            }
            val dur = if (minutes > 0) minutes else 60
            return "Create a $dur-minute event '$title' on $whenText"
        }
    }
}
