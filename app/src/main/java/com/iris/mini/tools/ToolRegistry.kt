package com.iris.mini.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.iris.mini.data.Memory
import com.iris.mini.data.RoutineStore
import com.iris.mini.memory.MemoryTools
import com.iris.mini.powers.PowersCatalog
import com.iris.mini.powers.PowersRuntime
import com.iris.mini.presence.PresenceTools
import com.iris.mini.routines.RoutineRunner
import com.iris.mini.selfmodel.SelfTools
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
    private val selfTools = SelfTools(context)
    private val memoryTools = MemoryTools(context)
    private val presenceTools = PresenceTools(context)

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
        "open_app" -> "Opening ${args.optString("app_name").ifBlank { "app" }}…"
        "open_url" -> "Opening link…"
        "search_youtube" -> "Searching YouTube for \"${args.optString("query")}\"…"
        "search_google" -> "Searching Google for \"${args.optString("query")}\"…"
        "get_weather" -> "Checking weather…"
        "navigate_to" -> "Opening navigation to ${args.optString("place")}…"
        "send_whatsapp" -> "Opening WhatsApp for ${args.optString("name")}…"
        "search_own_source" -> "Searching IRIS source for \"${args.optString("query")}\"…"
        "read_own_file" -> "Reading ${args.optString("path")}…"
        "get_runtime_diagnostics" -> "Collecting runtime diagnostics…"
        "write_bug_report" -> "Writing bug report \"${args.optString("title")}\"…"
        "capture_memory" -> "Saving memory (${args.optString("predicate")})…"
        "memory_search" -> "Searching memory for \"${args.optString("query")}\"…"
        "memory_about" -> "Checking memories about ${args.optString("person")}…"
        "memory_forget" -> "Forgetting memory for ${args.optString("subject")}…"
        "presence_status" -> "Checking Presence status…"
        "presence_nudge" -> "Delivering gentle nudge…"
        "presence_set_quiet" -> "Updating Presence quiet hours…"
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
            "search_own_source" -> selfTools.searchOwnSource(args.optString("query"), args.optInt("limit", 5))
            "read_own_file" -> selfTools.readOwnFile(
                path = args.optString("path"),
                fromLine = args.optInt("from_line", 1),
                toLine = args.optInt("to_line", 60),
            )
            "get_runtime_diagnostics" -> selfTools.getRuntimeDiagnostics()
            "write_bug_report" -> selfTools.writeBugReport(
                title = args.optString("title"),
                symptom = args.optString("symptom"),
                evidence = args.optString("evidence"),
                rootCause = args.optString("root_cause"),
                fix = args.optString("fix"),
                verify = args.optString("verify"),
            )
            "capture_memory" -> memoryTools.captureMemory(
                subject = args.optString("subject"),
                predicate = args.optString("predicate"),
                value = args.optString("object"),
                confidence = args.optDouble("confidence", 0.8),
            )
            "memory_search" -> memoryTools.memorySearch(args.optString("query"))
            "memory_about" -> memoryTools.memoryAbout(args.optString("person"))
            "memory_forget" -> memoryTools.memoryForget(
                subject = args.optString("subject"),
                predicate = args.optString("predicate"),
            )
            "presence_status" -> presenceTools.presenceStatus()
            "presence_nudge" -> presenceTools.presenceNudge(args.optString("text"))
            "presence_set_quiet" -> presenceTools.presenceSetQuiet(
                startHour = args.optInt("start_hour", 23),
                endHour = args.optInt("end_hour", 7),
            )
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
        val url = sanitizeHttpUrl(rawUrl)
            ?: return fail("That does not look like a valid web URL (only http and https links are allowed).")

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
        val cleaned = requested.trim()
        if (cleaned.isEmpty()) return fail("app_name is required.")

        val pm = context.packageManager

        // 1. Query real launcher activities first (60s TTL cache to avoid repeated binder IPC,
        //    with automatic refresh on cache miss so newly installed apps still open immediately).
        val cached = cachedLauncherApps
        val now = System.currentTimeMillis()
        val fromCache = cached != null && (now - cached.first) < LAUNCHER_CACHE_TTL_MS
        val initialApps = if (fromCache) cached!!.second else queryLauncherApps(pm, now)

        var launcherMatch = findBestAppMatch(cleaned, initialApps)
        if (launcherMatch == null && fromCache) {
            val refreshedApps = queryLauncherApps(pm, now)
            launcherMatch = findBestAppMatch(cleaned, refreshedApps)
        }
        if (launcherMatch != null) {
            val launch = pm.getLaunchIntentForPackage(launcherMatch.packageName)
                ?: Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(launcherMatch.packageName, launcherMatch.activityName)
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(launch)
                ToolResult(true, "Success: launched ${launcherMatch.label}.")
            }.getOrElse { fail("Could not launch ${launcherMatch.label} (${it.message}).") }
        }

        // 2. Fallback scan of visible installed packages that actually expose a launch intent
        val fallbackApps = runCatching {
            pm.getInstalledApplications(0).mapNotNull { info ->
                if (pm.getLaunchIntentForPackage(info.packageName) == null) return@mapNotNull null
                val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault("")
                LaunchableApp(label = label.ifBlank { info.packageName }, packageName = info.packageName)
            }
        }.getOrDefault(emptyList())

        val fallbackMatch = findBestAppMatch(cleaned, fallbackApps)
        if (fallbackMatch != null) {
            val launch = pm.getLaunchIntentForPackage(fallbackMatch.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return runCatching {
                    context.startActivity(launch)
                    ToolResult(true, "Success: launched ${fallbackMatch.label}.")
                }.getOrElse { fail("Could not launch ${fallbackMatch.label} (${it.message}).") }
            }
        }

        // 3. Web fallback for popular web-backed apps (e.g. YouTube on emulators/devices without the APK)
        val fallbackUrl = webFallbackUrlForApp(cleaned)
        if (fallbackUrl != null) {
            val opened = openUrl(fallbackUrl)
            if (opened.ok) {
                return ToolResult(true, "Success: $cleaned app is not installed, so I opened $fallbackUrl in the browser.")
            }
        }

        return fail("I could not find an app called '$cleaned' on this phone.")
    }

    private fun queryLauncherApps(pm: android.content.pm.PackageManager, nowMs: Long): List<LaunchableApp> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = runCatching {
            pm.queryIntentActivities(launcherIntent, 0).mapNotNull { info ->
                val act = info.activityInfo ?: return@mapNotNull null
                val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault("")
                LaunchableApp(
                    label = label.ifBlank { act.packageName },
                    packageName = act.packageName,
                    activityName = act.name,
                )
            }
        }.getOrDefault(emptyList())
        cachedLauncherApps = nowMs to apps
        return apps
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
        private const val LAUNCHER_CACHE_TTL_MS = 60_000L
        @Volatile private var cachedLauncherApps: Pair<Long, List<LaunchableApp>>? = null
        private val SCHEME_PREFIX_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")

        /** Strictly validates http/https URLs (or bare domains prefixed with https://) and rejects dangerous schemes. */
        internal fun sanitizeHttpUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return null
            val candidate = if (SCHEME_PREFIX_REGEX.containsMatchIn(trimmed)) {
                trimmed
            } else {
                "https://$trimmed"
            }.replace(" ", "%20")
            val uri = runCatching { java.net.URI(candidate) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.trim().orEmpty()
            if (host.isEmpty() || !host.contains('.')) return null
            return candidate
        }

        internal data class LaunchableApp(
            val label: String,
            val packageName: String,
            val activityName: String = "",
        )

        private val APP_ALIASES = mapOf(
            "yt" to "youtube",
            "you tube" to "youtube",
            "wa" to "whatsapp",
            "whats app" to "whatsapp",
            "insta" to "instagram",
            "ig" to "instagram",
            "fb" to "facebook",
            "gmaps" to "maps",
            "google maps" to "maps",
            "playstore" to "play store",
            "google play" to "play store",
            "browser" to "chrome",
        )

        private val KNOWN_PACKAGES = mapOf(
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "chrome" to "com.android.chrome",
            "maps" to "com.google.android.apps.maps",
            "instagram" to "com.instagram.android",
            "spotify" to "com.spotify.music",
            "gmail" to "com.google.android.gm",
            "telegram" to "org.telegram.messenger",
            "settings" to "com.android.settings",
            "play store" to "com.android.vending",
        )

        private val WEB_FALLBACK_URLS = mapOf(
            "youtube" to "https://www.youtube.com",
            "google" to "https://www.google.com",
            "gmail" to "https://mail.google.com",
            "maps" to "https://maps.google.com",
            "instagram" to "https://www.instagram.com",
            "twitter" to "https://x.com",
            "x" to "https://x.com",
            "reddit" to "https://www.reddit.com",
            "wikipedia" to "https://www.wikipedia.org",
            "wiki" to "https://www.wikipedia.org",
        )

        private fun normalizeAppQuery(raw: String): String {
            val base = raw.trim()
                .lowercase(Locale.ROOT)
                .removePrefix("the ")
                .removeSuffix(" app")
                .replace(Regex("""\s+"""), " ")
                .trim()
            return APP_ALIASES[base] ?: base
        }

        private fun compactAlnum(raw: String): String =
            raw.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

        /** Pure JVM-testable prioritized launcher app matcher. */
        internal fun findBestAppMatch(requested: String, apps: List<LaunchableApp>): LaunchableApp? {
            if (apps.isEmpty()) return null
            val target = normalizeAppQuery(requested)
            val targetCompact = compactAlnum(target)
            if (target.isEmpty() || targetCompact.isEmpty()) return null

            val knownPkg = KNOWN_PACKAGES[target]

            // Priority 1: Exact label match
            apps.firstOrNull { app ->
                val lbl = app.label.trim().lowercase(Locale.ROOT)
                lbl == target || compactAlnum(lbl) == targetCompact
            }?.let { return it }

            // Priority 2: Known exact package name match
            if (knownPkg != null) {
                apps.firstOrNull { it.packageName.equals(knownPkg, ignoreCase = true) }?.let { return it }
            }

            // Priority 3: Label starts with query
            apps.firstOrNull { app ->
                val lbl = app.label.trim().lowercase(Locale.ROOT)
                lbl.startsWith(target) || compactAlnum(lbl).startsWith(targetCompact)
            }?.let { return it }

            // Priority 4: Label contains query
            apps.firstOrNull { app ->
                val lbl = app.label.trim().lowercase(Locale.ROOT)
                lbl.contains(target) || compactAlnum(lbl).contains(targetCompact)
            }?.let { return it }

            // Priority 5: Package name contains query
            return apps.firstOrNull { app ->
                app.packageName.lowercase(Locale.ROOT).contains(targetCompact)
            }
        }

        /** Browser URL fallback when a popular web-backed app is not installed on the device. */
        internal fun webFallbackUrlForApp(requested: String): String? {
            val target = normalizeAppQuery(requested)
            return WEB_FALLBACK_URLS[target]
        }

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

        /** Full 30-tool JSON schema preserving all 22 original tools in order plus 8 upgraded tools. */
        private const val DECLARATIONS = """[
{"name":"open_url","description":"Open a website URL in the user's browser on Android.","parameters":{"type":"OBJECT","properties":{"url":{"type":"STRING","description":"Full URL including https:// (e.g. https://www.youtube.com)."}},"required":["url"]}},
{"name":"search_google","description":"Open a Google web search in the user's browser.","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING","description":"Search query words."}},"required":["query"]}},
{"name":"search_youtube","description":"Search YouTube and open matching video results on the phone.","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING","description":"Video, song, or topic to search on YouTube."}},"required":["query"]}},
{"name":"open_app","description":"Launch an installed Android app by name (e.g. YouTube, WhatsApp, Chrome, Instagram, Maps, Spotify, Settings). Falls back to browser for web apps like YouTube if not installed.","parameters":{"type":"OBJECT","properties":{"app_name":{"type":"STRING","description":"Human-readable name of the app to open."}},"required":["app_name"]}},
{"name":"get_time","description":"Read the current local date, day of week, and time from the phone.","parameters":{"type":"OBJECT","properties":{}}},
{"name":"remember","description":"Save a short, durable fact about the user so IRIS remembers it across sessions.","parameters":{"type":"OBJECT","properties":{"text":{"type":"STRING","description":"Concise fact to remember."}},"required":["text"]}},
{"name":"recall","description":"List all saved facts the user previously asked IRIS to remember.","parameters":{"type":"OBJECT","properties":{}}},
{"name":"list_files","description":"List files and folders inside the user's chosen workspace folder.","parameters":{"type":"OBJECT","properties":{"path":{"type":"STRING","description":"Optional relative subfolder path inside the workspace (empty for root)."}}}},
{"name":"read_file","description":"Read the text contents of a file inside the user's chosen workspace folder.","parameters":{"type":"OBJECT","properties":{"path":{"type":"STRING","description":"Relative file path inside the workspace."}},"required":["path"]}},
{"name":"create_folder","description":"Create a new subfolder inside the user's chosen workspace folder.","parameters":{"type":"OBJECT","properties":{"path":{"type":"STRING","description":"Relative folder path to create."}},"required":["path"]}},
{"name":"write_file","description":"Create or overwrite a text file inside the user's chosen workspace folder. Asks the user for confirmation first.","parameters":{"type":"OBJECT","properties":{"path":{"type":"STRING","description":"Relative file path inside the workspace."},"content":{"type":"STRING","description":"Full text content to write."}},"required":["path","content"]}},
{"name":"set_alarm","description":"Set a clock alarm on the phone using 24-hour time.","parameters":{"type":"OBJECT","properties":{"hour":{"type":"INTEGER","description":"Hour in 24-hour format (0 to 23)."},"minute":{"type":"INTEGER","description":"Minute (0 to 59)."},"label":{"type":"STRING","description":"Optional short alarm label."}},"required":["hour","minute"]}},
{"name":"set_timer","description":"Start a countdown timer in the phone's Clock app.","parameters":{"type":"OBJECT","properties":{"seconds":{"type":"INTEGER","description":"Total duration in seconds."},"label":{"type":"STRING","description":"Optional timer label."}},"required":["seconds"]}},
{"name":"find_contact","description":"Look up a contact's phone number from the user's address book.","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Contact name to search."}},"required":["name"]}},
{"name":"call_contact","description":"Place or open a phone call to a contact name or phone number. Asks the user for confirmation first.","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Contact name or phone number."}},"required":["name"]}},
{"name":"draft_message","description":"Open the phone's SMS app with a prefilled recipient and message so the user can review and tap send.","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Recipient contact name or phone number."},"body":{"type":"STRING","description":"Message text to prefill."}},"required":["name","body"]}},
{"name":"set_volume","description":"Adjust the phone's media volume level.","parameters":{"type":"OBJECT","properties":{"level":{"type":"STRING","description":"Use up, down, mute, unmute, max, or a percentage 0-100."}},"required":["level"]}},
{"name":"media_control","description":"Control active music or video playback on the phone.","parameters":{"type":"OBJECT","properties":{"action":{"type":"STRING","description":"One of: play, pause, next, previous, stop."}},"required":["action"]}},
{"name":"search_powers","description":"Search IRIS's 108 installed skills library (EMI, BMI, unit converters, crypto, finance, developer utilities, etc.) to find the exact skill name before running it.","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING","description":"Keywords describing the skill needed."}},"required":["query"]}},
{"name":"use_power","description":"Execute a specific installed skill discovered via search_powers.","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Exact skill name returned by search_powers."},"args":{"type":"STRING","description":"JSON object string of skill arguments, or {} if none."}},"required":["name"]}},
{"name":"open_settings","description":"Open a specific Android Settings page on the phone.","parameters":{"type":"OBJECT","properties":{"screen":{"type":"STRING","description":"One of: wifi, bluetooth, display, sound, apps, location, data, battery."}},"required":["screen"]}},
{"name":"express_emotion","description":"Morph IRIS's glowing 3D crystal orb into an emotional shape while speaking.","parameters":{"type":"OBJECT","properties":{"emotion":{"type":"STRING","description":"One of: calm, loved, joyful, curious, purring, dizzy, or zen."}},"required":["emotion"]}},
{"name":"navigate_to","description":"Start turn-by-turn navigation in Maps to a destination address, landmark, or latitude,longitude pair.","parameters":{"type":"OBJECT","properties":{"place":{"type":"STRING","description":"Destination place name, address, or 'lat,lon' coordinates."}},"required":["place"]}},
{"name":"get_weather","description":"Fetch real-time current weather and optional 3-day forecast via Open-Meteo. Always use this tool instead of guessing weather.","parameters":{"type":"OBJECT","properties":{"city":{"type":"STRING","description":"City or locality name."},"forecast":{"type":"BOOLEAN","description":"Set true to include a 3-day daily forecast."}}}},
{"name":"send_whatsapp","description":"Open WhatsApp with a prefilled message to a contact or phone number so the user reviews and taps send.","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Contact name or phone number."},"message":{"type":"STRING","description":"Message text to prefill in WhatsApp."}},"required":["name","message"]}},
{"name":"fix_battery_settings","description":"Open the phone manufacturer's battery optimization or autostart settings so IRIS stays reliable in the background.","parameters":{"type":"OBJECT","properties":{}}},
{"name":"read_calendar","description":"Read the user's upcoming Android calendar events.","parameters":{"type":"OBJECT","properties":{"days":{"type":"INTEGER","description":"Number of days ahead to check (1 to 30, default 1)."}}}},
{"name":"create_event","description":"Open the calendar app prefilled with a new event for the user to save. Asks confirmation first; resolve relative dates into ISO format.","parameters":{"type":"OBJECT","properties":{"title":{"type":"STRING","description":"Event title."},"start":{"type":"STRING","description":"Start date and time in ISO format yyyy-MM-ddTHH:mm."},"minutes":{"type":"INTEGER","description":"Duration in minutes (default 60)."},"location":{"type":"STRING","description":"Optional event location."}},"required":["title","start"]}},
{"name":"list_routines","description":"List the user's saved multi-step automation routines.","parameters":{"type":"OBJECT","properties":{}}},
{"name":"run_routine","description":"Execute a saved multi-step routine by name. Asks the user for confirmation first.","parameters":{"type":"OBJECT","properties":{"name":{"type":"STRING","description":"Exact name of the saved routine to run."}},"required":["name"]}},
{"name":"search_own_source","description":"Read-only search over IRIS's own bundled Kotlin source symbols and surrounding lines.","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING","description":"Keywords or symbol name to search in IRIS's source code."},"limit":{"type":"INTEGER","description":"Max matching blocks to return (1 to 5, default 5)."}},"required":["query"]}},
{"name":"read_own_file","description":"Read numbered lines (capped at 120 lines) from one of IRIS's own bundled source files under source/.","parameters":{"type":"OBJECT","properties":{"path":{"type":"STRING","description":"Relative path starting with source/ and ending with .kt."},"from_line":{"type":"INTEGER","description":"1-based starting line number."},"to_line":{"type":"INTEGER","description":"1-based ending line number (max 120 lines from from_line)."}},"required":["path","from_line","to_line"]}},
{"name":"get_runtime_diagnostics","description":"Read live IRIS runtime diagnostics (version, session state, model, voice, DB counts, recent audit rows, last crash).","parameters":{"type":"OBJECT","properties":{}}},
{"name":"write_bug_report","description":"Write an evidence-backed Markdown bug report to app storage and copy it to the clipboard.","parameters":{"type":"OBJECT","properties":{"title":{"type":"STRING","description":"Short bug report title."},"symptom":{"type":"STRING","description":"Observed user symptom."},"evidence":{"type":"STRING","description":"Exact path:line quotes returned by tools (never invented)."},"root_cause":{"type":"STRING","description":"Root cause with confidence: high, medium, or low."},"fix":{"type":"STRING","description":"Minimal targeted fix."},"verify":{"type":"STRING","description":"How to verify the fix."}},"required":["title","symptom","evidence","root_cause","fix","verify"]}},
{"name":"capture_memory","description":"Save a durable structured fact about the user, a person, a date, a preference, or a goal. Flags contradictions instead of overwriting.","parameters":{"type":"OBJECT","properties":{"subject":{"type":"STRING","description":"Entity key like user, person:rahul, boss:rahul, or project:iris."},"predicate":{"type":"STRING","description":"Fact attribute like exam_date, works_at, prefers, or study_goal."},"object":{"type":"STRING","description":"Fact value to remember."},"confidence":{"type":"NUMBER","description":"Confidence 0.1 to 1.0 (default 0.8)."}},"required":["subject","predicate","object"]}},
{"name":"memory_search","description":"Search structured long-term memories by keyword.","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING","description":"Keyword to search across subjects, predicates, and values."}},"required":["query"]}},
{"name":"memory_about","description":"Retrieve saved role, notes, and structured facts about a specific person.","parameters":{"type":"OBJECT","properties":{"person":{"type":"STRING","description":"Person name to look up."}},"required":["person"]}},
{"name":"memory_forget","description":"Delete one structured memory key or all memories for a subject.","parameters":{"type":"OBJECT","properties":{"subject":{"type":"STRING","description":"Subject key to forget."},"predicate":{"type":"STRING","description":"Optional predicate key; omit to forget the whole subject."}},"required":["subject"]}},
{"name":"presence_status","description":"Check current Presence signals (foreground app category, duration, screen, headphones) and whether Presence would speak right now.","parameters":{"type":"OBJECT","properties":{}}},
{"name":"presence_nudge","description":"Manually deliver one gentle, non-shaming Presence nudge line right now.","parameters":{"type":"OBJECT","properties":{"text":{"type":"STRING","description":"Short one-sentence gentle nudge."}},"required":["text"]}},
{"name":"presence_set_quiet","description":"Update the Presence quiet-hours window (24-hour clock, wraps midnight).","parameters":{"type":"OBJECT","properties":{"start_hour":{"type":"INTEGER","description":"Quiet window start hour (0 to 23)."},"end_hour":{"type":"INTEGER","description":"Quiet window end hour (0 to 23)."}},"required":["start_hour","end_hour"]}}
]"""
    }
}
