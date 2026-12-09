package com.iris.mini.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.iris.mini.data.Memory
import com.iris.mini.powers.PowersCatalog
import com.iris.mini.powers.PowersRuntime
import com.iris.mini.voice.OrbAiBridge
import com.iris.mini.voice.SessionBus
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
 * folder (see [Workspace]); write_file additionally requires a confirmation tap.
 */
class ToolRegistry(private val context: Context) {

    private val device = DeviceTools(context)

    fun declarations(): JSONArray = JSONArray(DECLARATIONS)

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
            else -> fail("Unknown tool '$name'.")
        }
    } catch (t: Throwable) {
        fail("Error running $name: ${t.message ?: t.javaClass.simpleName}")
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
        private val CONFIRM_REQUIRED = setOf("write_file", "call_contact")

        /** Kept as JSON text so the schemas read like the originals in browser-agent.ts. */
        private const val DECLARATIONS = """
        [
          {
            "name": "open_url",
            "description": "Opens a specific web page in the phone's browser.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "url": {"type": "STRING", "description": "The full URL, e.g. https://github.com"}
              },
              "required": ["url"]
            }
          },
          {
            "name": "search_google",
            "description": "Searches Google for a query and opens the results in the browser.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "query": {"type": "STRING", "description": "The search query."}
              },
              "required": ["query"]
            }
          },
          {
            "name": "search_youtube",
            "description": "Searches YouTube for a query and opens the results in the browser.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "query": {"type": "STRING", "description": "The search query, e.g. a song name."}
              },
              "required": ["query"]
            }
          },
          {
            "name": "open_app",
            "description": "Opens an app installed on the phone by its name, e.g. 'WhatsApp' or 'Camera'.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "app_name": {"type": "STRING", "description": "The app name as a person would say it."}
              },
              "required": ["app_name"]
            }
          },
          {
            "name": "get_time",
            "description": "Returns the current date and time on the phone.",
            "parameters": {"type": "OBJECT", "properties": {}}
          },
          {
            "name": "remember",
            "description": "Saves a durable fact about the user for future conversations.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "text": {"type": "STRING", "description": "The fact to remember, written as one short sentence."}
              },
              "required": ["text"]
            }
          },
          {
            "name": "recall",
            "description": "Lists the facts saved with the remember tool.",
            "parameters": {"type": "OBJECT", "properties": {}}
          },
          {
            "name": "list_files",
            "description": "Lists files and folders inside the user's workspace folder.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "path": {"type": "STRING", "description": "Relative folder path, e.g. 'notes'. Leave empty for the top level."}
              }
            }
          },
          {
            "name": "read_file",
            "description": "Reads a text file from the user's workspace folder.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "path": {"type": "STRING", "description": "Relative file path, e.g. 'notes/todo.md'"}
              },
              "required": ["path"]
            }
          },
          {
            "name": "create_folder",
            "description": "Creates a folder inside the user's workspace folder.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "path": {"type": "STRING", "description": "Relative folder path, e.g. 'projects/iris'"}
              },
              "required": ["path"]
            }
          },
          {
            "name": "write_file",
            "description": "Writes a text file inside the user's workspace folder. The user is asked to approve each write.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "path": {"type": "STRING", "description": "Relative file path, e.g. 'notes/idea.md'"},
                "content": {"type": "STRING", "description": "The full text to write."}
              },
              "required": ["path", "content"]
            }
          },
          {
            "name": "set_alarm",
            "description": "Sets an alarm in the phone's clock app.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "hour": {"type": "INTEGER", "description": "Hour in 24-hour time, 0–23."},
                "minute": {"type": "INTEGER", "description": "Minute, 0–59."},
                "label": {"type": "STRING", "description": "Optional label, e.g. 'stand up'."}
              },
              "required": ["hour", "minute"]
            }
          },
          {
            "name": "set_timer",
            "description": "Starts a countdown timer in the phone's clock app.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "seconds": {"type": "INTEGER", "description": "Timer length in seconds."},
                "label": {"type": "STRING", "description": "Optional label for the timer."}
              },
              "required": ["seconds"]
            }
          },
          {
            "name": "find_contact",
            "description": "Looks up a phone number for a contact by name.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "name": {"type": "STRING", "description": "The contact name as the user says it."}
              },
              "required": ["name"]
            }
          },
          {
            "name": "call_contact",
            "description": "Calls a contact by name. The user is asked to approve, then the dialer opens.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "name": {"type": "STRING", "description": "Contact name, or a phone number."}
              },
              "required": ["name"]
            }
          },
          {
            "name": "draft_message",
            "description": "Drafts an SMS to a contact in the phone's messaging app. The user sends it.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "name": {"type": "STRING", "description": "Contact name, or a phone number."},
                "body": {"type": "STRING", "description": "The message text."}
              },
              "required": ["name", "body"]
            }
          },
          {
            "name": "set_volume",
            "description": "Changes the media volume: up, down, mute, unmute, max, or a number 0–100.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "level": {"type": "STRING", "description": "up, down, mute, unmute, max, or 0–100."}
              },
              "required": ["level"]
            }
          },
          {
            "name": "media_control",
            "description": "Controls whatever music or video is playing: play, pause, next, previous, stop.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "action": {"type": "STRING", "description": "play, pause, next, previous or stop."}
              },
              "required": ["action"]
            }
          },
          {
            "name": "search_powers",
            "description": "Searches the installed skill library (EMI, BMI, unit conversion, crypto price, dictionaries, calculators and more) for a skill that matches the request.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "query": {"type": "STRING", "description": "What the user wants to do, e.g. 'emi', 'bmi', 'crypto price', 'convert temperature'."}
              },
              "required": ["query"]
            }
          },
          {
            "name": "use_power",
            "description": "Runs an installed skill by name, after finding it with search_powers.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "name": {"type": "STRING", "description": "The exact skill name returned by search_powers."},
                "args": {"type": "STRING", "description": "A JSON object of arguments, e.g. {\"principal\":100000,\"annual_rate\":12,\"months\":12}. Use {} if the skill takes none."}
              },
              "required": ["name"]
            }
          },
          {
            "name": "open_settings",
            "description": "Opens a settings screen: wifi, bluetooth, display, sound, apps, location, data or battery.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "screen": {"type": "STRING", "description": "Which settings screen to open."}
              },
              "required": ["screen"]
            }
          },
          {
            "name": "express_emotion",
            "description": "Morphs IRIS's living 3D particle orb on screen to visually express an emotion while speaking.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "emotion": {
                  "type": "STRING",
                  "description": "One of: calm (emerald sphere), loved (magenta-pink 3D heart), joyful (golden 3D star), curious (cyan ripple), purring (rose-peach blush), dizzy (violet spiral galaxy), zen (teal torus halo)."
                }
              },
              "required": ["emotion"]
            }
          }
        ]
        """
    }
}
