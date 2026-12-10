package com.iris.mini.selfmodel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.iris.mini.BuildConfig
import com.iris.mini.tools.ToolResult
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Feature A4 — Read-only self-inspection tools and Markdown bug report writer.
 *
 * IRIS may search and read its own bundled source and write reports to app-private storage,
 * but never edits, patches, or executes its own code.
 */
class SelfTools(private val context: Context) {

    data class ReportEntry(
        val name: String,
        val timestamp: Long,
        val title: String,
        val content: String,
    )

    fun searchOwnSource(query: String, limit: Int = 5): ToolResult {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return ToolResult(false, "Error: Provide a search query for your own source code.")

        val safeLimit = limit.coerceIn(1, 5)
        val matches = SourceIndex.search(context, cleaned, safeLimit)
        if (matches.isEmpty()) {
            val totalFiles = SourceIndex.files(context).size
            if (totalFiles == 0) {
                return ToolResult(false, "Error: Bundled source assets are not present in this build.")
            }
            return ToolResult(true, "No source symbols matched \"$cleaned\" across $totalFiles Kotlin files.")
        }

        val blocks = matches.map { sym ->
            val snippet = SourceIndex.snippet(context, sym, contextLines = 3) ?: "${sym.line}: ${sym.signature}"
            "${sym.path}:${sym.line}\n$snippet"
        }
        return ToolResult(
            ok = true,
            text = "Found ${matches.size} ${if (matches.size == 1) "match" else "matches"}:\n\n" +
                blocks.joinToString("\n\n"),
        )
    }

    fun readOwnFile(path: String, fromLine: Int, toLine: Int): ToolResult {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return ToolResult(false, "Error: Provide a source file path starting with source/.")
        val normalized = SourceIndex.normalizePath(trimmed)
        if (!SourceIndex.isSafePath(normalized)) {
            return ToolResult(false, "Error: Path must stay inside source/ and end with .kt.")
        }
        val content = SourceIndex.read(context, normalized, fromLine, toLine)
            ?: return ToolResult(false, "Error: Could not read $normalized at lines $fromLine..$toLine.")
        return ToolResult(true, "$normalized:\n$content")
    }

    fun getRuntimeDiagnostics(): ToolResult =
        ToolResult(true, Diagnostics.bundle(context))

    fun writeBugReport(
        title: String,
        symptom: String,
        evidence: String,
        rootCause: String,
        fix: String,
        verify: String,
    ): ToolResult {
        val cleanTitle = title.trim().ifBlank { "Untitled diagnosis" }
        val now = System.currentTimeMillis()
        val iso = DateTimeFormatter.ISO_OFFSET_DATE_TIME
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(now))
        val diagnostics = Diagnostics.bundle(context)

        val markdown = formatBugReport(
            title = cleanTitle,
            symptom = symptom,
            evidence = evidence,
            rootCause = rootCause,
            fix = fix,
            verify = verify,
            diagnostics = diagnostics,
            versionName = runCatching { BuildConfig.VERSION_NAME }.getOrDefault("unknown"),
            versionCode = runCatching { BuildConfig.VERSION_CODE }.getOrDefault(0),
            isoTimestamp = iso,
        )

        val savedFile = runCatching {
            val dir = reportsDir(context)
            dir.mkdirs()
            val out = File(dir, "bug-$now.md")
            out.writeText(markdown, Charsets.UTF_8)
            pruneReports(dir)
            out
        }.getOrNull() ?: return ToolResult(false, "Error: Could not write the bug report to app storage.")

        val copied = runCatching {
            val cm = context.applicationContext.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("IRIS Bug Report — $cleanTitle", markdown))
            cm != null
        }.getOrDefault(false)

        val clipNote = if (copied) " and copied to your clipboard" else ""
        return ToolResult(true, "Saved bug report ${savedFile.name}$clipNote.")
    }

    companion object {
        private const val REPORTS_DIR = "reports"
        private const val MAX_REPORTS = 20

        private fun reportsDir(context: Context): File =
            File(context.applicationContext.filesDir, REPORTS_DIR)

        private fun pruneReports(dir: File) {
            val files = dir.listFiles { f -> f.isFile && f.name.startsWith("bug-") && f.name.endsWith(".md") }
                ?.sortedByDescending { it.lastModified() }
                ?: return
            files.drop(MAX_REPORTS).forEach { runCatching { it.delete() } }
        }

        fun recentReports(context: Context, limit: Int = 3): List<ReportEntry> {
            val dir = reportsDir(context)
            if (!dir.exists()) return emptyList()
            val files = dir.listFiles { f -> f.isFile && f.name.startsWith("bug-") && f.name.endsWith(".md") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(limit.coerceIn(1, 20))
                ?: return emptyList()

            return files.mapNotNull { file ->
                val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@mapNotNull null
                val firstLine = content.lineSequence().firstOrNull().orEmpty()
                val title = firstLine.removePrefix("# Bug report — ").trim().ifBlank { file.name }
                ReportEntry(
                    name = file.name,
                    timestamp = file.lastModified(),
                    title = title,
                    content = content,
                )
            }
        }

        internal fun formatBugReport(
            title: String,
            symptom: String,
            evidence: String,
            rootCause: String,
            fix: String,
            verify: String,
            diagnostics: String,
            versionName: String,
            versionCode: Int,
            isoTimestamp: String,
        ): String {
            val safeTitle = title.trim().ifBlank { "Untitled diagnosis" }
            val safeSymptom = symptom.trim().ifBlank { "Not specified." }
            val safeEvidence = evidence.trim().ifBlank { "Insufficient evidence." }
            val safeCause = rootCause.trim().ifBlank { "Insufficient evidence (confidence: low)." }
            val safeFix = fix.trim().ifBlank { "Collect additional diagnostics before changing code." }
            val safeVerify = verify.trim().ifBlank { "Reproduce the flow and confirm diagnostics." }

            return buildString {
                appendLine("# Bug report — $safeTitle")
                appendLine("$isoTimestamp · IRIS $versionName ($versionCode)")
                appendLine()
                appendLine("## 1. Symptom")
                appendLine(safeSymptom)
                appendLine()
                appendLine("## 2. Evidence")
                appendLine(safeEvidence)
                appendLine()
                appendLine("## 3. Root cause")
                appendLine(safeCause)
                appendLine()
                appendLine("## 4. Minimal fix")
                appendLine(safeFix)
                appendLine()
                appendLine("## 5. How to verify")
                appendLine(safeVerify)
                appendLine("---")
                appendLine("## Diagnostics")
                appendLine(diagnostics.trim())
            }
        }
    }
}
