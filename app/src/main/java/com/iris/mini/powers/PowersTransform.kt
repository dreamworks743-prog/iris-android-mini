package com.iris.mini.powers

/**
 * The rewrite that lets a Node-flavoured plugin run in QuickJS.
 *
 * Extracted from [PowersRuntime] so it can be unit-tested against all 108 real plugin files
 * without a device. Three edits, in order:
 *
 * 1. remove the plugin's own `async function fetchJson(...)` helper (the runtime supplies a
 *    synchronous one instead),
 * 2. drop the `async` keyword from every remaining function,
 * 3. drop `await ` so the calls become synchronous.
 *
 * The plugin files on disk are never modified — this runs on a string in memory.
 */
object PowersTransform {

    private const val FETCH_HEADER = "async function fetchJson("
    private val AWAIT = Regex("""\bawait\s+""")

    fun transform(source: String): String {
        var src = source

        val start = src.indexOf(FETCH_HEADER)
        if (start >= 0) {
            val end = src.indexOf("\n}\n", start)
            if (end > start) {
                src = src.removeRange(start, end + 3)
            } else {
                // No top-level closing brace: cut just the signature so the body still
                // compiles as an ordinary function and the bridge shadows it.
                src = src.removeRange(start, start + FETCH_HEADER.length)
            }
        }

        src = src.replace("async function", "function")
        src = src.replace(AWAIT, "")
        return src
    }

    /** True when the source still looks like a Node plugin this runtime can drive. */
    fun isRunnable(source: String): Boolean {
        // QuickJS has no module system, so any require() is a dead end — not just fs/path.
        val needsNode = source.contains("require(")
        return !needsNode && source.contains("module.exports") && source.contains("handler")
    }
}
