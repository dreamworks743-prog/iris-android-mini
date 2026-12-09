package com.iris.mini.tools

/**
 * The security boundary for workspace file access, extracted from [Workspace] so it can be
 * unit-tested without a device.
 *
 * Returns null when a path must be refused: absolute paths, `..` climbs, and the empty
 * segment soup that would otherwise let a model escape the granted folder.
 */
object PathGuard {

    fun segments(path: String): List<String>? {
        val cleaned = path.trim().replace('\\', '/')
        if (cleaned.isEmpty() || cleaned == "/" || cleaned == ".") return emptyList()
        if (cleaned.startsWith("/")) return null
        if (cleaned.contains(":")) return null

        val parts = cleaned.split('/').filter { it.isNotEmpty() }
        if (parts.any { it == ".." || it == "." }) return null
        return parts
    }

    fun isSafe(path: String): Boolean = segments(path) != null
}
