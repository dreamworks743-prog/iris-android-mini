package com.iris.mini.tools

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Phase 3: the things a phone can do that a laptop cannot.
 *
 * Everything here is an intent or an AudioManager call — no new libraries. Calls and
 * messages resolve a contact name, then hand off to the system dialer / messaging app with
 * the fields prefilled, so the user always makes the final tap. That is also what keeps the
 * app inside Play's SMS and call-log policy (plan section 5.3).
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
}
