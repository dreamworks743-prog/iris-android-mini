package com.iris.mini.selfmodel

import android.content.Context
import java.util.Locale

/**
 * Feature A2 — Read-only index over IRIS's own Kotlin source files bundled into APK assets.
 *
 * Parses function and type declarations once and caches them in memory. Enforces strict
 * path safety (`source/**/*.kt` only, never `..` or absolute paths) and a hard 120-line
 * read cap so the model inspects narrow evidence instead of dumping whole files.
 */
object SourceIndex {

    const val ROOT = "source"
    private const val MAX_READ_LINES = 120

    data class Symbol(
        val path: String,
        val line: Int,
        val kind: String,
        val name: String,
        val signature: String,
    )

    private val FUN_REGEX = Regex(
        """^\s*(?:(?:private|internal|public|protected|suspend|inline|operator|override|open|tailrec)\s+)*fun\s+(?:<[^>]+>\s*)?([A-Za-z0-9_]+)"""
    )
    private val TYPE_REGEX = Regex(
        """^\s*(?:(?:data|sealed|abstract|open|enum|annotation|value)\s+)*(class|object|interface)\s+([A-Za-z0-9_]+)"""
    )
    private val SAFE_PATH_REGEX = Regex("""^source/[A-Za-z0-9_./-]+\.kt$""")
    private val CAMEL_BOUNDARY = Regex("""(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])""")

    @Volatile
    private var cachedFiles: List<String>? = null

    @Volatile
    private var cachedSymbols: List<Symbol>? = null

    fun files(context: Context): List<String> {
        cachedFiles?.let { return it }
        val collected = mutableListOf<String>()
        val assets = context.applicationContext.assets

        fun walk(dir: String) {
            val children = runCatching { assets.list(dir) }.getOrNull() ?: return
            for (child in children) {
                val full = "$dir/$child"
                if (child.endsWith(".kt")) {
                    if (isSafePath(full)) collected += full
                } else if (!child.contains('.')) {
                    walk(full)
                }
            }
        }

        walk(ROOT)
        val sorted = collected.sorted()
        if (sorted.isNotEmpty()) {
            cachedFiles = sorted
        }
        return sorted
    }

    fun symbols(context: Context): List<Symbol> {
        cachedSymbols?.let { return it }
        val assets = context.applicationContext.assets
        val out = mutableListOf<Symbol>()
        for (path in files(context)) {
            val lines = runCatching {
                assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readLines() }
            }.getOrNull() ?: continue
            out += parseSymbols(path, lines)
        }
        val snapshot = out.toList()
        if (snapshot.isNotEmpty()) {
            cachedSymbols = snapshot
        }
        return snapshot
    }

    fun search(context: Context, query: String, limit: Int = 5): List<Symbol> =
        scoreSymbols(symbols(context), query, limit)

    fun snippet(context: Context, symbol: Symbol, contextLines: Int = 3): String? {
        val pad = contextLines.coerceIn(0, 20)
        val from = (symbol.line - pad).coerceAtLeast(1)
        val to = symbol.line + pad
        return read(context, symbol.path, from, to)
    }

    fun read(context: Context, path: String, from: Int, to: Int): String? {
        val normalized = normalizePath(path)
        if (!isSafePath(normalized)) return null
        val start = from.coerceAtLeast(1)
        val requestedEnd = to.coerceAtLeast(start)
        val cappedEnd = minOf(requestedEnd, start + MAX_READ_LINES - 1)

        val lines = runCatching {
            context.applicationContext.assets.open(normalized).bufferedReader(Charsets.UTF_8).use {
                it.readLines()
            }
        }.getOrNull() ?: return null

        if (lines.isEmpty() || start > lines.size) return null
        val actualEnd = minOf(cappedEnd, lines.size)
        return buildString {
            for (lineNum in start..actualEnd) {
                if (isNotEmpty()) append('\n')
                append(lineNum)
                append(": ")
                append(lines[lineNum - 1])
            }
            if (requestedEnd > cappedEnd && cappedEnd < lines.size) {
                append("\n…(capped at $MAX_READ_LINES lines)")
            }
        }
    }

    fun isSafePath(path: String): Boolean {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("/") || trimmed.contains("\\") || trimmed.contains('\u0000')) return false
        if (trimmed.contains("..") || trimmed.contains("//")) return false
        return SAFE_PATH_REGEX.matches(trimmed)
    }

    internal fun normalizePath(raw: String): String {
        val trimmed = raw.trim().removePrefix("./")
        return when {
            trimmed.startsWith("$ROOT/") -> trimmed
            trimmed.startsWith("/") || trimmed.contains("..") || trimmed.contains("\\") -> trimmed
            trimmed.endsWith(".kt") -> "$ROOT/$trimmed"
            else -> trimmed
        }
    }

    internal fun tokenize(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(Regex("""[^A-Za-z0-9]+"""))
            .flatMap { chunk ->
                if (chunk.isBlank()) emptyList()
                else CAMEL_BOUNDARY.split(chunk)
            }
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.length >= 2 }
            .distinct()
    }

    internal fun parseSymbols(path: String, lines: List<String>): List<Symbol> {
        val out = mutableListOf<Symbol>()
        lines.forEachIndexed { index, rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
            val lineNumber = index + 1
            val funMatch = FUN_REGEX.find(rawLine)
            if (funMatch != null) {
                out += Symbol(
                    path = path,
                    line = lineNumber,
                    kind = "fun",
                    name = funMatch.groupValues[1],
                    signature = trimmed.take(160),
                )
                return@forEachIndexed
            }
            val typeMatch = TYPE_REGEX.find(rawLine)
            if (typeMatch != null) {
                out += Symbol(
                    path = path,
                    line = lineNumber,
                    kind = typeMatch.groupValues[1],
                    name = typeMatch.groupValues[2],
                    signature = trimmed.take(160),
                )
            }
        }
        return out
    }

    internal fun scoreSymbols(
        allSymbols: List<Symbol>,
        query: String,
        limit: Int = 5,
    ): List<Symbol> {
        val safeLimit = limit.coerceIn(1, 20)
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()

        return allSymbols.mapNotNull { symbol ->
            val nameLower = symbol.name.lowercase(Locale.ROOT)
            val nameTokens = tokenize(symbol.name).toSet()
            val sigLower = symbol.signature.lowercase(Locale.ROOT)
            val pathLower = symbol.path.lowercase(Locale.ROOT)
            val pathTokens = tokenize(symbol.path).toSet()

            var score = 0
            for (token in tokens) {
                when {
                    nameLower == token -> score += 5
                    token in nameTokens || nameLower.contains(token) -> score += 3
                }
                if (sigLower.contains(token)) score += 1
                if (token in pathTokens || pathLower.contains(token)) score += 1
            }
            if (score > 0) symbol to score else null
        }
            .sortedWith(compareByDescending<Pair<Symbol, Int>> { it.second }.thenBy { it.first.path }.thenBy { it.first.line })
            .take(safeLimit)
            .map { it.first }
    }
}
