package com.iris.mini.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.iris.mini.data.Prefs
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * The one folder the assistant is allowed to touch.
 *
 * This is the honest Android port of nexus-agent.ts, which wrote to any path it was given.
 * Scoped storage means the user grants a tree once (ACTION_OPEN_DOCUMENT_TREE), the app
 * persists that grant, and every file tool resolves inside it. Paths containing ".." are
 * rejected outright.
 */
object Workspace {

    private const val MAX_READ_CHARS = 8000
    private const val MAX_READ_BYTES = 32_768

    fun set(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        Prefs(context).workspaceUri = uri.toString()
        true
    }.getOrElse { false }

    fun clear(context: Context) {
        val raw = Prefs(context).workspaceUri
        if (raw.isNotBlank()) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(raw),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        Prefs(context).workspaceUri = ""
    }

    fun isSet(context: Context): Boolean = Prefs(context).workspaceUri.isNotBlank()

    fun label(context: Context): String {
        val raw = Prefs(context).workspaceUri
        if (raw.isBlank()) return "No folder selected"
        val decoded = Uri.decode(raw)
        val tail = decoded.substringAfterLast(":", "")
        return tail.ifBlank { decoded.substringAfterLast("/") }.ifBlank { "Selected folder" }
    }

    fun root(context: Context): DocumentFile? {
        val raw = Prefs(context).workspaceUri
        if (raw.isBlank()) return null
        return runCatching { DocumentFile.fromTreeUri(context, Uri.parse(raw)) }.getOrNull()
    }

    /**
     * Walks a relative path from the workspace root.
     * Returns null for an invalid path, a missing entry (when create is false), or no grant.
     */
    fun resolve(
        context: Context,
        path: String,
        create: Boolean,
        fileTarget: Boolean,
    ): DocumentFile? {
        val rootDir = root(context) ?: return null
        val parts = PathGuard.segments(path) ?: return null

        var current = rootDir
        for ((index, name) in parts.withIndex()) {
            val isLast = index == parts.lastIndex
            val existing = current.findFile(name)
            current = when {
                existing != null -> existing
                !create -> return null
                isLast && fileTarget -> current.createFile(mimeFor(name), name) ?: return null
                else -> current.createDirectory(name) ?: return null
            }
        }
        return current
    }

    fun readText(context: Context, file: DocumentFile): String? = runCatching {
        context.contentResolver.openInputStream(file.uri)?.use { stream ->
            readBoundedText(stream)
        }
    }.getOrNull()

    /** Streams at most [maxBytes] bytes from [stream] so oversized files never cause OOM. */
    internal fun readBoundedText(
        stream: InputStream,
        maxBytes: Int = MAX_READ_BYTES,
        maxChars: Int = MAX_READ_CHARS,
    ): String {
        val out = ByteArrayOutputStream(minOf(maxBytes, 4096))
        val buf = ByteArray(4096)
        var remaining = maxBytes
        var bytesTruncated = false

        while (true) {
            val toRead = if (remaining > 0) minOf(buf.size, remaining) else 1
            val read = stream.read(buf, 0, toRead)
            if (read == -1) break
            if (remaining > 0) {
                out.write(buf, 0, read)
                remaining -= read
            } else {
                bytesTruncated = true
                break
            }
        }

        val text = String(out.toByteArray(), Charsets.UTF_8)
        return when {
            text.length > maxChars -> text.take(maxChars) + "\n…(truncated at $maxChars characters)"
            bytesTruncated -> text + "\n…(truncated at $maxBytes bytes)"
            else -> text
        }
    }

    fun writeText(context: Context, file: DocumentFile, content: String): Boolean = runCatching {
        context.contentResolver.openOutputStream(file.uri, "wt")?.use { stream ->
            stream.write(content.toByteArray(Charsets.UTF_8))
            true
        } ?: false
    }.getOrElse { false }

    private fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "json" -> "application/json"
        "md", "txt", "csv", "log", "kt", "js", "html", "xml", "yml", "yaml" -> "text/plain"
        else -> "application/octet-stream"
    }
}
