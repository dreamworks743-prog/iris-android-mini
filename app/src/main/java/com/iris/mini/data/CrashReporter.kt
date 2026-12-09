package com.iris.mini.data

import android.content.Context
import android.os.Build
import com.iris.mini.BuildConfig
import com.iris.mini.voice.SessionBus
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * F1 — Local-first crash reporter with optional relay upload.
 *
 * Captures uncaught exceptions into `files/crashes/<ts>.txt` (capped at 20 files),
 * never throws inside the handler, always delegates to the previous default handler,
 * and optionally POSTs pending reports to `<serverUrl>/crash` when configured and enabled.
 */
object CrashReporter {

    internal const val MAX_REPORTS = 20
    private const val DIR_NAME = "crashes"
    private const val UPLOADED_SUFFIX = ".uploaded.txt"

    private val installed = AtomicBoolean(false)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { record(appContext, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun record(context: Context, t: Throwable) {
        runCatching {
            val transcriptLines = SessionBus.messages.value
                .takeLast(20)
                .map { "${it.role.name}: ${it.text.take(300)}" }
            val device = "${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}".trim()
            recordToDirectory(
                dir = crashDir(context),
                t = t,
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                device = device.ifBlank { "unknown" },
                sdkInt = Build.VERSION.SDK_INT,
                transcriptLines = transcriptLines,
            )
        }
    }

    fun pending(context: Context): List<File> =
        pendingInDirectory(crashDir(context))

    fun recent(context: Context, limit: Int = 5): List<String> =
        recentInDirectory(crashDir(context), limit)

    fun lastCrashTimestamp(context: Context): Long? =
        allReportFiles(crashDir(context)).firstOrNull()?.lastModified()

    fun lastCrashReport(context: Context): String? =
        allReportFiles(crashDir(context)).firstOrNull()?.let { file ->
            runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
        }

    fun clear(context: Context) {
        runCatching {
            crashDir(context).listFiles()?.forEach { it.delete() }
        }
    }

    fun uploadIfConfigured(context: Context) {
        val prefs = Prefs(context)
        val server = prefs.serverUrl.trim().trimEnd('/')
        if (server.isBlank() || !prefs.crashUploadEnabled) return

        val files = pending(context)
        if (files.isEmpty()) return

        val httpBase = when {
            server.startsWith("https://") || server.startsWith("http://") -> server
            server.startsWith("wss://") -> "https://" + server.removePrefix("wss://")
            server.startsWith("ws://") -> "http://" + server.removePrefix("ws://")
            else -> "https://$server"
        }
        val endpoint = "$httpBase/crash"
        val device = "${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}".trim()

        files.forEach { file ->
            runCatching {
                val raw = file.readText(Charsets.UTF_8)
                val payload = JSONObject()
                    .put("app", "com.iris.mini")
                    .put("version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    .put("device", device)
                    .put("sdk", Build.VERSION.SDK_INT)
                    .put("trace", raw.substringBefore("\n--- Recent transcript ---").take(12_000))
                    .put("transcript", raw.substringAfter("\n--- Recent transcript ---", "").trim().take(6_000))
                val req = Request.Builder()
                    .url(endpoint)
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { response ->
                    if (response.isSuccessful) {
                        val marked = File(file.parentFile, file.nameWithoutExtension + UPLOADED_SUFFIX)
                        if (!file.renameTo(marked)) {
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    internal fun recordToDirectory(
        dir: File,
        t: Throwable,
        versionName: String = "0.0.0",
        versionCode: Int = 0,
        device: String = "unknown",
        sdkInt: Int = 0,
        transcriptLines: List<String> = emptyList(),
        timestampMs: Long = System.currentTimeMillis(),
    ): File {
        if (!dir.exists()) dir.mkdirs()
        val stack = StringWriter().also { t.printStackTrace(PrintWriter(it)) }.toString()
        val formattedTime = Instant.ofEpochMilli(timestampMs)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z", Locale.ENGLISH))

        val body = buildString {
            appendLine("Timestamp: $formattedTime ($timestampMs)")
            appendLine("Version: $versionName ($versionCode)")
            appendLine("Device: $device")
            appendLine("SDK: $sdkInt")
            appendLine()
            appendLine(stack.trimEnd())
            if (transcriptLines.isNotEmpty()) {
                appendLine()
                appendLine("--- Recent transcript ---")
                transcriptLines.takeLast(20).forEach { appendLine(it) }
            }
        }

        // Ensure unique filenames even when multiple crashes are recorded within the same millisecond
        var target = File(dir, "$timestampMs.txt")
        var suffix = 1
        while (target.exists()) {
            target = File(dir, "${timestampMs}_${suffix++}.txt")
        }
        target.writeText(body, Charsets.UTF_8)
        target.setLastModified(timestampMs)
        pruneDirectory(dir)
        return target
    }

    internal fun pendingInDirectory(dir: File): List<File> {
        pruneDirectory(dir)
        return allReportFiles(dir)
            .filter { !it.name.endsWith(UPLOADED_SUFFIX) }
            .sortedBy { it.name }
    }

    internal fun recentInDirectory(dir: File, limit: Int = 5): List<String> {
        pruneDirectory(dir)
        return allReportFiles(dir)
            .take(limit.coerceAtLeast(0))
            .mapNotNull { file -> runCatching { file.readText(Charsets.UTF_8) }.getOrNull() }
    }

    internal fun pruneDirectory(dir: File, maxFiles: Int = MAX_REPORTS) {
        val files = allReportFiles(dir)
        if (files.size <= maxFiles) return
        files.drop(maxFiles).forEach { runCatching { it.delete() } }
    }

    private fun allReportFiles(dir: File): List<File> {
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".txt") }
            ?.sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
            .orEmpty()
    }

    private fun crashDir(context: Context): File = File(context.applicationContext.filesDir, DIR_NAME)
}
