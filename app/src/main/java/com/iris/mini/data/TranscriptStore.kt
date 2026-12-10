package com.iris.mini.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import com.iris.mini.tools.Workspace
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * F10 — Local SQLite transcript persistence, search, Markdown export, retention pruning,
 * and single-click DPDP "Delete all" clearing transcript + audit + memory.
 */
object TranscriptStore {

    private const val MAX_TEXT_CHARS = 4_000
    private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L

    data class Row(
        val id: Long,
        val sessionId: String,
        val role: String,
        val text: String,
        val ts: Long,
    )

    fun append(context: Context, sessionId: String, role: String, text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val capped = cleaned.take(MAX_TEXT_CHARS)
        runCatching {
            IrisDb.get(context).writableDatabase.insert(
                "transcript",
                null,
                ContentValues().apply {
                    put("session_id", sessionId.ifBlank { "default" })
                    put("role", role.ifBlank { "SYSTEM" })
                    put("text", capped)
                    put("ts", System.currentTimeMillis())
                },
            )
        }
    }

    fun search(context: Context, query: String, limit: Int = 50): List<Row> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return recent(context, limit)
        val out = mutableListOf<Row>()
        val safeLimit = limit.coerceIn(1, 500)
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, session_id, role, text, ts FROM transcript " +
                    "WHERE lower(text) LIKE lower(?) ORDER BY ts DESC, id DESC LIMIT ?",
                arrayOf("%$trimmed%", safeLimit.toString()),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    out += Row(
                        id = cursor.getLong(0),
                        sessionId = cursor.getString(1) ?: "",
                        role = cursor.getString(2) ?: "SYSTEM",
                        text = cursor.getString(3) ?: "",
                        ts = cursor.getLong(4),
                    )
                }
            }
        }
        return out
    }

    fun recent(context: Context, limit: Int = 100): List<Row> {
        val out = mutableListOf<Row>()
        val safeLimit = limit.coerceIn(1, 500)
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, session_id, role, text, ts FROM transcript ORDER BY ts DESC, id DESC LIMIT ?",
                arrayOf(safeLimit.toString()),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    out += Row(
                        id = cursor.getLong(0),
                        sessionId = cursor.getString(1) ?: "",
                        role = cursor.getString(2) ?: "SYSTEM",
                        text = cursor.getString(3) ?: "",
                        ts = cursor.getLong(4),
                    )
                }
            }
        }
        return out
    }

    /** Exports saved transcript rows as Markdown to a specific DocumentFile URI. */
    fun export(context: Context, to: Uri): Boolean {
        val rows = recent(context, limit = 500).reversed()
        val markdown = formatMarkdown(rows)
        return runCatching {
            context.contentResolver.openOutputStream(to, "wt")?.use { stream ->
                stream.write(markdown.toByteArray(Charsets.UTF_8))
                true
            } ?: false
        }.getOrDefault(false)
    }

    /**
     * Exports saved transcript rows into the user's granted SAF workspace as
     * `iris-transcript-<yyyy-MM-dd>.md`. Returns the filename on success, or null on failure.
     */
    fun exportToWorkspace(context: Context): String? {
        if (!Workspace.isSet(context)) return null
        val filename = exportFileName()
        val file = Workspace.resolve(context, filename, create = true, fileTarget = true) ?: return null
        val rows = recent(context, limit = 500).reversed()
        val ok = Workspace.writeText(context, file, formatMarkdown(rows))
        return if (ok) filename else null
    }

    fun prune(context: Context, keepDays: Int, nowMs: Long = System.currentTimeMillis()) {
        if (keepDays <= 0) return
        val cutoff = cutoffMillis(keepDays, nowMs)
        runCatching {
            IrisDb.get(context).writableDatabase.delete(
                "transcript",
                "ts < ?",
                arrayOf(cutoff.toString()),
            )
        }
    }

    fun clear(context: Context) {
        runCatching { IrisDb.get(context).writableDatabase.delete("transcript", null, null) }
    }

    /** DPDP single-action wipe: clears transcript, audit log, and all saved memory together. */
    fun deleteAllUserData(context: Context) {
        clear(context)
        AuditLog.clear(context)
        Memory.clear(context)
        com.iris.mini.memory.MemoryStore.forgetAll(context)
    }

    internal fun cutoffMillis(keepDays: Int, nowMs: Long = System.currentTimeMillis()): Long =
        nowMs - keepDays.toLong() * MILLIS_PER_DAY

    internal fun exportFileName(date: LocalDate = LocalDate.now()): String =
        "iris-transcript-${date.format(DateTimeFormatter.ISO_LOCAL_DATE)}.md"

    internal fun formatMarkdown(
        rows: List<Row>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH)
        return buildString {
            appendLine("# IRIS Transcript")
            appendLine()
            if (rows.isEmpty()) {
                appendLine("_No saved transcript entries._")
                return@buildString
            }
            var currentSession = ""
            for (row in rows) {
                if (row.sessionId != currentSession) {
                    currentSession = row.sessionId
                    appendLine("## Session `${currentSession.take(8)}`")
                    appendLine()
                }
                val time = Instant.ofEpochMilli(row.ts).atZone(zoneId).format(fmt)
                val speaker = when (row.role.uppercase(Locale.ROOT)) {
                    "USER" -> "You"
                    "AGENT" -> "IRIS"
                    else -> "System"
                }
                appendLine("- **[$time] $speaker:** ${row.text}")
            }
        }
    }
}
