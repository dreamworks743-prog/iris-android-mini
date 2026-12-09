package com.iris.mini.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.iris.mini.data.Memory
import com.iris.mini.data.RoutineStore
import com.iris.mini.powers.PowersCatalog
import com.iris.mini.powers.PowersRuntime
import com.iris.mini.routines.RoutineRunner
import com.iris.mini.voice.OrbAiBridge
import com.iris.mini.voice.SessionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a tool hands back to the model: a short spoken string plus a success flag. */
data class ToolResult(val ok: Boolean, val text: String)

/**
 * Tool layer — the Android port of app-agent.ts, browser-agent.ts and nexus-agent.ts.
 *
 * Every function returns a short human-readable string so the model can speak the outcome,
 * exactly like the desktop build. File tools work only inside the user's chosen workspace
 * folder (see [Workspace]); destructive/outbound tools additionally require a confirmation tap.
 */
class ToolRegistry(private val context: Context) {

    private val device = DeviceTools(context)
    private val weather = WeatherTool(context)

    fun declarations(): JSONArray = cachedDeclarations

    /** Tools that must be approved by the user before they run (plan section 4.6). */
    fun requiresConfirmation(name: String): Boolean = name in CONFIRM_REQUIRED

    /** One line the confirmation sheet can show, in plain language. */
    fun describe(name: String, args: JSONObject): String = when (name) {
        "write_file" -> {
            val path = args.optString("path").ifBlank { "(no path)" }
            val size = args.optString("content").length
            "Write $size characters to \"$path\" in ${Workspace.label(context)}"
        }
        "call_contact" -> "Call ${args.optString("name")} — your dialer opens so you make the final tap"
        "create_event" -> DeviceTools.formatEventConfirmation(
            title = args.optString("title").ifBlank { "Untitled event" },
            startIso = args.optString("start"),
            minutes = args.optInt("minutes", 60),
        )
        "run_routine" -> "Run routine '${args.optString("name").ifBlank { "(unnamed)" }}' (executes all safe steps in order)"
        "express_emotion" -> "Expressing ${args.optString("emotion").ifBlank { "calm" }} emotion"
        else -> "$name ${args.toString().take(120)}"
    }

    fun execute(name: String, args: JSONObject): ToolResult = try {
        when (name) {
            "open_url" -> openUrl(args.optString("url"))
            "search_google" -> openUrl("https://www.google.com/search?q=" + encode(args.optString("query")))
            "search_youtube" -> openUrl("https://www.youtube.com/results?search_query=" + encode(args.optString("query")))
            "open_app" -> openApp(args.optString("app_name"))
            "get_time" -> getTime()
            "remember" -> remember(args.optString("text"))
            "recall" -> recall()
            "list_files" -> listFiles(args.optString("path"))
            "read_file" -> readFile(args.optString("path"))
            "create_folder" -> createFolder(args.optString("path"))
            "write_file" -> writeFile(args.optString("path"), args.optString("content"))
            "set_alarm" -> device.setAlarm(args.optInt("hour"), args.optInt("minute"), args.optString("label"))
            "set_timer" -> device.setTimer(args.optInt("seconds"), args.optString("label"))
            "find_contact" -> device.findContact(args.optString("name"))
            "call_contact" -> device.callContact(args.optString("name"))
            "draft_message" -> device.draftMessage(args.optString("name"), args.optString("body"))
            "set_volume" -> device.setVolume(args.optString("level"))
            "media_control" -> device.mediaControl(args.optString("action"))
            "open_settings" -> device.openSettings(args.optString("screen"))
            "search_powers" -> searchPowers(args.optString("query"))
            "use_power" -> usePower(args.optString("name"), args.optString("args"))
            "express_emotion" -> expressEmotion(args.optString("emotion"))
            "navigate_to" -> device.navigateTo(args.optString("place"))
            "get_weather" -> {
                val city = args.optString("city")
                if (args.optBoolean("forecast", false)) weather.forecast(city) else weather.current(city)
            }
            "send_whatsapp" -> device.sendWhatsApp(args.optString("name"), args.optString("message"))
            "fix_battery_settings" -> BatteryGuide.openBatterySettings(context)
            "read_calendar" -> device.readCalendar(args.optInt("days", 1).coerceAtLeast(1))
            "create_event" -> device.createEvent(
                title = args.optString("title"),
                startIso = args.optString("start"),
                minutes = args.optInt("minutes", 60),
                location = args.optString("location"),
            )
            "list_routines" -> listRoutines()
            "run_routine" -> runRoutine(args.optString("name"))
            else -> fail("Unknown tool '$name'.")
        }
    } catch (t: Throwable) {
        fail("Error running $name: ${t.message ?: t.javaClass.simpleName}")
    }

    // ---- routines (F11) ----

    private fun listRoutines(): ToolResult {
        val routines = RoutineStore.list(context)
        if (routines.isEmpty()) {
            return ToolResult(true, "You have no saved routines yet. Create one in Quick Tools → Routines.")
        }
        val lines = routines.joinToString("\n") { r ->
            val whenText = if (r.trigger == RoutineStore.TRIGGER_TIME && r.hour != null && r.minute != null) {
                String.format(Locale.ENGLISH, "%02d:%02d", r.hour, r.minute)
            } else {
                "manual"
            }
            val state = if (r.enabled) "enabled" else "paused"
            "- ${r.name} ($whenText, $state)"
        }
        return ToolResult(true, "Saved routines:\n$lines")
    }

    private fun runRoutine(name: String): ToolResult {
        val cleaned = name.trim()
        if (cleaned.isEmpty()) return fail("Which routine should I run?")
        val routine = RoutineStore.findByName(context, cleaned)
            ?: return fail("No routine called \"$cleaned\" found.")
        val result = RoutineRunner.run(
            context = context,
            routineId = routine.id,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )
        return ToolResult(result.ok, result.summary)
    }

    // ---- the 108-skill library ----

    private fun searchPowers(query: String): ToolResult {
        val matches = PowersCatalog.search(context, query)
        if (matches.isEmpty()) return fail("No installed skill matches \"$query\".")
        val body = matches.joinToString("\n") {
            "- ${it.name}: ${it.description} (args: ${it.argsHint.ifBlank { "none" }})"
        }
        return ToolResult(true, "Skills that match:\n$body")
    }

    private fun usePower(name: String, argsJson: String): ToolResult {
        if (name.isBlank()) return fail("Which skill should I use?")
        val power = PowersCatalog.byName(context, name)
            ?: return fail("No skill called \"$name\". Search for it first with search_powers.")
        val result = PowersRuntime(context).run(power, argsJson)
        return ToolResult(result.ok, result.value)
    }

    private fun expressEmotion(emotionName: String): ToolResult {
        val resolved = OrbAiBridge.parseEmotion(emotionName)
            ?: return fail("Unknown emotion '$emotionName'. Use calm, loved, joyful, curious, purring, dizzy, or zen.")
        SessionBus.emitAiEmotion(resolved.name)
        return ToolResult(true, "Orb morphed to ${resolved.name.lowercase(Locale.ROOT)} (${resolved.shape.name}).")
    }

    // ---- web ----

    private fun openUrl(rawUrl: String): ToolResult {
        val url = rawUrl.trim().let { if (it.startsWith("http")) it else "https://$it" }
        if (url.length < 10) return fail("That does not look like a URL.")

        val intent = CustomTabsIntent.Builder().setShowTitle(true).build().intent
        intent.data = Uri.parse(url)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return runCatching {
            context.startActivity(intent)
            ToolResult(true, "Success: opened $url in the browser.")
        }.getOrElse {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                ToolResult(true, "Success: opened $url in the browser.")
            }.getOrElse { fail("No browser available to open $url.") }
        }
    }

    private fun openApp(requested: String): ToolResult {
        val wanted = requested.trim().lowercase(Locale.ROOT)
        if (wanted.isEmpty()) return fail("app_name is required.")

        val pm = context.packageManager
        val installed = pm.getInstalledApplications(0)

        val match = installed.firstOrNull { info ->
            val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault("")
            label.lowercase(Locale.ROOT) == wanted || info.packageName.lowercase(Locale.ROOT).contains(wanted)
        } ?: return fail(
            "I could not find an app called '$requested' among the apps this phone shows me. " +
                "Android hides most installed apps from other apps unless they have a launcher icon."
        )

        val launch = pm.getLaunchIntentForPackage(match.packageName)
            ?: return fail("'$requested' is installed but has no launch screen.")

        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launch)
            ToolResult(true, "Success: launched $requested.")
        }.getOrElse { fail("Could not launch $requested (${it.message}).") }
    }

    // ---- device / memory ----

    private fun getTime(): ToolResult {
        val now = LocalDateTime.now()
        val formatted = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH))
        return ToolResult(true, "It is $formatted (device local time).")
    }

    private fun remember(text: String): ToolResult {
        if (text.isBlank()) return fail("Nothing to remember.")
        val all = Memory.add(context, text)
        return ToolResult(true, "Saved. I now remember ${all.size} thing${if (all.size == 1) "" else "s"}.")
    }

    private fun recall(): ToolResult {
        val all = Memory.load(context)
        if (all.isEmpty()) return ToolResult(true, "I have not been asked to remember anything yet.")
        return ToolResult(true, "Saved memories:\n" + all.joinToString("\n") { "- $it" })
    }

    // ---- workspace files ----

    private fun listFiles(path: String): ToolResult {
        if (!Workspace.isSet(context)) return noWorkspace()

        val dir = Workspace.resolve(context, path, create = false, fileTarget = false)
            ?: return fail("I could not find that folder in ${Workspace.label(context)}.")

        if (!dir.isDirectory) return fail("That path is a file, not a folder.")

        val children = dir.listFiles().sortedBy { it.name?.lowercase(Locale.ROOT) ?: "" }
        if (children.isEmpty()) return ToolResult(true, "That folder is empty.")

        val listing = children.take(40).joinToString("\n") { child ->
            if (child.isDirectory) {
                "- ${child.name}/"
            } else {
                "- ${child.name} (${child.length()} bytes)"
            }
        }
        val extra = if (children.size > 40) "\n…and ${children.size - 40} more." else ""
        return ToolResult(true, "Contents of ${Workspace.label(context)}:\n$listing$extra")
    }

    private fun readFile(path: String): ToolResult {
        if (!Workspace.isSet(context)) return noWorkspace()
        if (path.isBlank()) return fail("A file path is required.")

        val file = Workspace.resolve(context, path, create = false, fileTarget = true)
            ?: return fail("I could not find \"$path\" in ${Workspace.label(context)}.")
        if (file.isDirectory) return fail("\"$path\" is a folder.")

        val text = Workspace.readText(context, file)
            ?: return fail("I could not read \"$path\" — it may not be a text file.")
        return ToolResult(true, "Contents of $path:\n$text")
    }

    private fun createFolder(path: String): ToolResult {
        if (!Workspace.isSet(context)) return noWorkspace()
        if (path.isBlank()) return fail("A folder path is required.")

        val dir = Workspace.resolve(context, path, create = true, fileTarget = false)
            ?: return fail("I could not create \"$path\" in ${Workspace.label(context)}.")
        return ToolResult(true, "Success: folder \"${dir.name}\" is ready.")
    }

    private fun writeFile(path: String, content: String): ToolResult {
        if (!Workspace.isSet(context)) return noWorkspace()
        if (path.isBlank()) return fail("A file path is required.")

        val file = Workspace.resolve(context, path, create = true, fileTarget = true)
            ?: return fail("I could not create \"$path\" in ${Workspace.label(context)}.")

        return if (Workspace.writeText(context, file, content)) {
            ToolResult(true, "Success: wrote ${content.length} characters to \"$path\".")
        } else {
            fail("The write to \"$path\" failed — the folder may be read-only.")
        }
    }

    private fun noWorkspace() = fail(
        "No workspace folder is set. Ask the user to pick one in Settings before I use file tools."
    )

    private fun fail(message: String) = ToolResult(false, "Error: $message")

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        private val CONFIRM_REQUIRED = setOf("write_file", "call_contact", "create_event", "run_routine")

        private val cachedDeclarations: JSONArray by lazy { JSONArray(DECLARATIONS) }

        fun warmDeclarations() {
            cachedDeclarations
        }

        fun isConfirmationRequired(name: String): Boolean = name in CONFIRM_REQUIRED

        /** Declared tool names in schema order, usable from Routines UI and pure JVM tests. */
        fun declaredToolNames(): List<String> =
            Regex(""""name"\s*:\s*"([^"]+)"\s*,\s*"description"""")
                .findAll(DECLARATIONS)
                .map { it.groupValues[1] }
                .toList()

        /** Compact 30-tool JSON schema preserving all 22 original tools in order plus 8 upgraded tools. */
        private const val DECLARATIONS = """[
{"name":"open_url","description":"Open a URL in the browser.","parameters":{"type":"OBJECT","properties":{"url":{"type":"STRING","description":"Full URL."}},"required":["url"]}},
{"name":"search_google","description":"Search Google in the browser.","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING","description":"Query."}},"required":["query"]}},
{"name":"search_youtube","description":"Search YouTube in the browser.","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING","description":"Query."}},"required":["query"]}},
{"name":"open_app","description":"Open an installed app by name.","parameters":{"type":"OBJECT","properties":{"app_name":{"type":"STRING","description":"App name."}},"required":["app_name"]}},
{"name":"get_time","description":"Get current local date and time.","parameters":{"type":"OBJECT","properties":{}}},
{"name":"remember","description":"Save a durable user fact.","parameters":{"type":"OBJECT","properties":{"text":{"type":"STRING","description":"Short fact."}},"required":["text"]}},
{"name":"recall","description":"List saved user facts.","parameters":{"type":"OBJECT","properties":{}}},
{"name":"list_files","description":"List files in workspace folder.","parameters":{"type":"OBJECT","properties":{"path":{"type":"STRING","description":"Relative folder path."}}}},
{"name":"read_file","description":"Read a workspace text file.","parameters":{"type":"OBJECT","properties":{"path":{"type":"STRING","description":"Relative file path."}},"required":["path"]}},
{"name":"create_folder","description":"Create a workspace folder.","parameters":{"type":"OBJECT","properties":{"path":{"type":"STRING","description":"Relative folder path."}},"required":["path"]}},
{"name":"write_file","description":"Write a workspace text file (asks approval).","parameters":{"type":"OBJECT","properties":{"path":{"type":"STRING","description":"Relative file path."},"content":{"type":"STRING","description":"Text content."}},"required":["path","content"]}},
{"name":"set_alarm","description":"Set a clock alarm.","parameters":{"type":"OBJECT","properties":{"hour":{"type":"INTEGER","description":"0-23"},"minute":{"type":"INTEGER","description":"0-59"},"label":{"type":"STRING","description":"Optional label."}},"required":["hour","minute"]}},
{"name":"set_timer","description":"Start a countdown timer.","parameters":{"type":"OBJECT","properties":{"seconds":{"type":"INTEGER","description":"Seconds."},"label":{"type":"STRING","description":"Optional label."}},"required":["seconds"]}},
{"name":"find_contact","description":"Find a contact phone number.","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Contact name."}},"required":["name"]}},
{"name":"call_contact","description":"Call a contact or number (asks approval).","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Name or number."}},"required":["name"]}},
{"name":"draft_message","description":"Draft an SMS (user taps send).","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Name or number."},"body":{"type":"STRING","description":"SMS text."}},"required":["name","body"]}},
{"name":"set_volume","description":"Set media volume: up, down, mute, unmute, max, or 0-100.","parameters":{"type":"OBJECT","properties":{"level":{"type":"STRING","description":"Target level."}},"required":["level"]}},
{"name":"media_control","description":"Control playback: play, pause, next, previous, stop.","parameters":{"type":"OBJECT","properties":{"action":{"type":"STRING","description":"Playback action."}},"required":["action"]}},
{"name":"search_powers","description":"Search 108 installed skills (EMI, BMI, units, crypto, etc.).","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING","description":"Skill query."}},"required":["query"]}},
{"name":"use_power","description":"Run an installed skill found by search_powers.","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Exact skill name."},"args":{"type":"STRING","description":"JSON args object or {}."}},"required":["name"]}},
{"name":"open_settings","description":"Open settings: wifi, bluetooth, display, sound, apps, location, data, battery.","parameters":{"type":"OBJECT","properties":{"screen":{"type":"STRING","description":"Settings screen."}},"required":["screen"]}},
{"name":"express_emotion","description":"Morph 3D orb emotion while speaking.","parameters":{"type":"OBJECT","properties":{"emotion":{"type":"STRING","description":"calm, loved, joyful, curious, purring, dizzy, or zen."}},"required":["emotion"]}},
{"name":"navigate_to","description":"Start navigation to a place or lat,lon.","parameters":{"type":"OBJECT","properties":{"place":{"type":"STRING","description":"Place or coordinates."}},"required":["place"]}},
{"name":"get_weather","description":"Get live weather and 3-day forecast via Open-Meteo.","parameters":{"type":"OBJECT","properties":{"city":{"type":"STRING","description":"City name."},"forecast":{"type":"BOOLEAN","description":"Include 3-day forecast."}}}},
{"name":"send_whatsapp","description":"Open prefilled WhatsApp chat (user taps send).","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Name or number."},"message":{"type":"STRING","description":"Message text."}},"required":["name","message"]}},
{"name":"fix_battery_settings","description":"Open OEM battery/autostart settings.","parameters":{"type":"OBJECT","properties":{}}},
{"name":"read_calendar","description":"Read upcoming calendar events.","parameters":{"type":"OBJECT","properties":{"days":{"type":"INTEGER","description":"Days ahead (1-30)."}}}},
{"name":"create_event","description":"Draft calendar event (asks approval; pass ISO yyyy-MM-ddTHH:mm).","parameters":{"type":"OBJECT","properties":{"title":{"type":"STRING","description":"Title."},"start":{"type":"STRING","description":"ISO yyyy-MM-ddTHH:mm."},"minutes":{"type":"INTEGER","description":"Duration mins."},"location":{"type":"STRING","description":"Optional location."}},"required":["title","start"]}},
{"name":"list_routines","description":"List saved user routines.","parameters":{"type":"OBJECT","properties":{}}},
{"name":"run_routine","description":"Run a saved routine by name (asks approval).","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Routine name."}},"required":["name"]}}
]"""
    }
}
