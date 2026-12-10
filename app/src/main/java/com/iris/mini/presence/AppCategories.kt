package com.iris.mini.presence

import android.content.Context
import com.iris.mini.data.Prefs
import org.json.JSONObject
import java.util.Locale

/**
 * Feature B2 — Strictly local on-device app category classifier and privacy filter.
 * Never uploads installed package names to any server.
 */
object AppCategories {

    const val SOCIAL = "social"
    const val VIDEO = "video"
    const val CHAT = "chat"
    const val STUDY = "study"
    const val WORK = "work"
    const val CODING = "coding"
    const val GAME = "game"
    const val UNKNOWN = "unknown"

    private val VALID_CATEGORIES = setOf(SOCIAL, VIDEO, CHAT, STUDY, WORK, CODING, GAME, UNKNOWN)

    private val SEED_MAP: Map<String, String> = mapOf(
        // Social
        "com.instagram.android" to SOCIAL,
        "com.zhiliaoapp.musically" to SOCIAL,
        "com.ss.android.ugc.trill" to SOCIAL,
        "com.snapchat.android" to SOCIAL,
        "com.facebook.katana" to SOCIAL,
        "com.facebook.lite" to SOCIAL,
        "com.twitter.android" to SOCIAL,
        "com.reddit.frontpage" to SOCIAL,
        "com.instagram.barcelona" to SOCIAL,
        "com.pinterest" to SOCIAL,
        "com.linkedin.android" to SOCIAL,
        // Video
        "com.google.android.youtube" to VIDEO,
        "com.netflix.mediaclient" to VIDEO,
        "com.amazon.avod.thirdpartyclient" to VIDEO,
        "in.startv.hotstar" to VIDEO,
        "com.jio.media.ondemand" to VIDEO,
        "tv.twitch.android.app" to VIDEO,
        // Chat
        "com.whatsapp" to CHAT,
        "com.whatsapp.w4b" to CHAT,
        "org.telegram.messenger" to CHAT,
        "org.thoughtcrime.securesms" to CHAT,
        "com.discord" to CHAT,
        "com.facebook.orca" to CHAT,
        "com.google.android.apps.messaging" to CHAT,
        // Study
        "com.google.android.apps.classroom" to STUDY,
        "com.duolingo" to STUDY,
        "com.ichi2.anki" to STUDY,
        "org.khanacademy.android" to STUDY,
        "org.coursera.android" to STUDY,
        "com.udemy.android" to STUDY,
        "com.byjus.thelearningapp" to STUDY,
        "co.unacademy.app" to STUDY,
        "xyz.penpencil.physicswala" to STUDY,
        // Work
        "notion.id" to WORK,
        "md.obsidian" to WORK,
        "com.google.android.apps.docs" to WORK,
        "com.google.android.apps.docs.editors.docs" to WORK,
        "com.google.android.apps.docs.editors.sheets" to WORK,
        "com.google.android.gm" to WORK,
        "com.Slack" to WORK,
        "com.microsoft.teams" to WORK,
        "com.microsoft.office.word" to WORK,
        // Coding
        "com.termux" to CODING,
        "com.foxdebug.acodefree" to CODING,
        "com.foxdebug.acode" to CODING,
        "com.github.android" to CODING,
        "ru.iiec.pydroid3" to CODING,
        // Games
        "com.pubg.imobile" to GAME,
        "com.tencent.ig" to GAME,
        "com.dts.freefireth" to GAME,
        "com.dts.freefiremax" to GAME,
        "com.supercell.clashroyale" to GAME,
        "com.supercell.clashofclans" to GAME,
        "com.supercell.brawlstars" to GAME,
        "com.roblox.client" to GAME,
        "com.mojang.minecraftpe" to GAME,
        "com.activision.callofduty.shooter" to GAME,
    )

    private val BUILTIN_PRIVATE_TOKENS = listOf(
        "com.iris.mini",
        "keepass",
        "bitwarden",
        "1password",
        "authenticator",
        "phonepe",
        "paytm",
        "nbu.paisa",
        "bank",
    )

    fun categoryFor(context: Context, packageName: String): String {
        val overrides = runCatching { Prefs(context).categoryMap }.getOrDefault("")
        return categoryForPackage(packageName, overrides)
    }

    private val JSON_PAIR_REGEX = Regex(""""([^"\\]+)"\s*:\s*"([^"\\]+)"""")

    internal fun categoryForPackage(packageName: String, overridesJson: String = ""): String {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return UNKNOWN
        val lower = pkg.lowercase(Locale.ROOT)

        if (overridesJson.isNotBlank()) {
            val overridden = lookupOverride(overridesJson, pkg, lower)
            if (!overridden.isNullOrBlank() && overridden in VALID_CATEGORIES) {
                return overridden
            }
        }

        SEED_MAP[pkg]?.let { return it }
        SEED_MAP.entries.firstOrNull { it.key.equals(lower, ignoreCase = true) }?.let { return it.value }
        return UNKNOWN
    }

    private fun lookupOverride(overridesJson: String, pkg: String, lower: String): String? {
        val trimmed = overridesJson.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        val fromOrgJson = runCatching {
            val obj = JSONObject(trimmed)
            obj.optString(pkg, "").ifBlank { obj.optString(lower, "") }.trim().lowercase(Locale.ROOT)
        }.getOrNull()
        if (!fromOrgJson.isNullOrBlank()) return fromOrgJson

        // Pure-JVM fallback when android.jar stubs org.json.JSONObject in local unit tests
        val parsed = buildMap {
            JSON_PAIR_REGEX.findAll(trimmed).forEach { m ->
                put(m.groupValues[1].trim(), m.groupValues[2].trim().lowercase(Locale.ROOT))
            }
        }
        return parsed[pkg] ?: parsed.entries.firstOrNull { it.key.equals(lower, ignoreCase = true) }?.value
    }

    fun isPrivate(context: Context, packageName: String): Boolean {
        val userList = runCatching { Prefs(context).presencePrivateApps }.getOrDefault("")
        return isPrivatePackage(packageName, userList)
    }

    internal fun isPrivatePackage(packageName: String, userPrivateList: String): Boolean {
        val lower = packageName.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return false
        if (BUILTIN_PRIVATE_TOKENS.any { lower.contains(it) }) return true

        val userTokens = userPrivateList
            .split(',', '\n', ';')
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
        return userTokens.any { token -> lower == token || lower.contains(token) }
    }

    fun isDistracting(category: String): Boolean =
        category == SOCIAL || category == VIDEO || category == GAME

    fun friendlyName(packageName: String): String {
        val lower = packageName.trim().lowercase(Locale.ROOT)
        return when {
            lower.contains("instagram") -> "Instagram"
            lower.contains("youtube") -> "YouTube"
            lower.contains("whatsapp") -> "WhatsApp"
            lower.contains("telegram") -> "Telegram"
            lower.contains("reddit") -> "Reddit"
            lower.contains("twitter") -> "X"
            lower.contains("netflix") -> "Netflix"
            lower.contains("classroom") -> "Classroom"
            lower.contains("termux") -> "Termux"
            lower.contains("github") -> "GitHub"
            lower.contains("notion") -> "Notion"
            lower.contains("discord") -> "Discord"
            lower.contains("facebook") -> "Facebook"
            lower.contains("snapchat") -> "Snapchat"
            lower.isEmpty() -> "Unknown app"
            else -> packageName.substringAfterLast('.').replaceFirstChar { it.uppercase(Locale.ROOT) }
        }
    }
}
