package com.iris.mini.selfmodel

import android.content.Context
import android.os.Build
import com.iris.mini.BuildConfig
import com.iris.mini.data.AuditLog
import com.iris.mini.data.CrashReporter
import com.iris.mini.data.IrisDb
import com.iris.mini.data.Prefs
import com.iris.mini.powers.PowersCatalog
import com.iris.mini.voice.SessionBus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Feature A3 — Live runtime diagnostics snapshot assembled safely from real device state.
 * Every field is wrapped in runCatching so diagnostics never fail or throw inside tool calls.
 */
object Diagnostics {

    fun bundle(context: Context): String {
        val app = context.applicationContext
        val versionName = runCatching { BuildConfig.VERSION_NAME }.getOrDefault("unknown")
        val versionCode = runCatching { BuildConfig.VERSION_CODE }.getOrDefault(0)
        val manufacturer = runCatching { Build.MANUFACTURER.orEmpty() }.getOrDefault("")
        val modelName = runCatching { Build.MODEL.orEmpty() }.getOrDefault("")
        val sdkInt = runCatching { Build.VERSION.SDK_INT }.getOrDefault(0)
        val device = "$manufacturer $modelName".trim().ifBlank { "unknown" }

        val sessionState = runCatching { SessionBus.state.value.name }.getOrDefault("unknown")
        val activityState = runCatching { SessionBus.activity.value.name }.getOrDefault("unknown")
        val micAvailable = runCatching { SessionBus.micAvailable.value }.getOrDefault(false)
        val canSendText = runCatching { SessionBus.canSendText.value }.getOrDefault(false)

        val prefs = runCatching { Prefs(app) }.getOrNull()
        val liveModel = runCatching { prefs?.model ?: "unknown" }.getOrDefault("unknown")
        val voice = runCatching { prefs?.voice ?: "unknown" }.getOrDefault("unknown")
        val language = runCatching { prefs?.voiceLanguage ?: "unknown" }.getOrDefault("unknown")
        val relayState = runCatching { if (prefs?.serverUrl.isNullOrBlank()) "empty" else "set" }.getOrDefault("empty")
        val workspaceState = runCatching { if (prefs?.workspaceUri.isNullOrBlank()) "empty" else "set" }.getOrDefault("empty")

        val powersSummary = runCatching {
            val all = PowersCatalog.load(app)
            val runnable = all.count { !it.desktopOnly }
            "$runnable/${all.size} runnable"
        }.getOrDefault("0/0 runnable")

        val dbSummary = runCatching {
            val db = IrisDb.get(app)
            "audit=${db.count("audit")} memory=${db.count("memory")} fact=${db.count("fact")} " +
                "episode=${db.count("episode")} transcript=${db.count("transcript")}"
        }.getOrDefault("unavailable")

        val auditSummary = runCatching {
            val rows = AuditLog.recent(app, 10)
            if (rows.isEmpty()) {
                "none"
            } else {
                val fmt = SimpleDateFormat("HH:mm:ss", Locale.ENGLISH)
                rows.joinToString("\n  ") { row ->
                    val ts = fmt.format(Date(row.timestamp))
                    val snippet = row.result.replace('\n', ' ').trim().take(40)
                    "$ts ${row.tool} ${row.status} $snippet"
                }
            }
        }.getOrDefault("unavailable")

        val crashSummary = runCatching {
            val report = CrashReporter.lastCrashReport(app)?.trim()
            if (report.isNullOrBlank()) {
                "none"
            } else {
                report.lineSequence().take(3).joinToString(" | ")
            }
        }.getOrDefault("none")

        return buildString {
            appendLine("IRIS $versionName ($versionCode) · $device · Android $sdkInt")
            appendLine("session: $sessionState · activity: $activityState · mic: $micAvailable · canSendText: $canSendText")
            appendLine("model: $liveModel · voice: $voice · language: $language · relay: $relayState · workspace: $workspaceState")
            appendLine("powers: $powersSummary")
            appendLine("db: $dbSummary")
            if (auditSummary == "none" || auditSummary == "unavailable") {
                appendLine("last audit rows: $auditSummary")
            } else {
                appendLine("last audit rows:\n  $auditSummary")
            }
            append("last crash: $crashSummary")
        }
    }
}
