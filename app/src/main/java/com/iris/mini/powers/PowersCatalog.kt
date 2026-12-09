package com.iris.mini.powers

import android.content.Context

/** One plugin from the 108-file Powers library, as declared in its own source. */
data class Power(
    val id: String,
    val name: String,
    val description: String,
    val keywords: String,
    val argsHint: String,
    val sampleArgs: String,
    val desktopOnly: Boolean,
)

/**
 * Reads the plugin metadata straight out of the asset sources.
 *
 * Deliberately regex, not evaluation: parsing 108 files must not cost 108 JS runtimes at
 * startup. The metadata fields are literal strings in every generated plugin, so this is
 * reliable, and the self-test screen is what proves the runtime actually works.
 */
object PowersCatalog {

    private const val DIR = "powers"

    @Volatile
    private var cached: List<Power>? = null

    fun load(context: Context): List<Power> {
        cached?.let { return it }

        val assets = context.assets
        val files = runCatching { assets.list(DIR)?.filter { it.endsWith(".js") } ?: emptyList() }
            .getOrDefault(emptyList())

        val list = files.sorted().mapNotNull { file ->
            val source = runCatching {
                assets.open("$DIR/$file").bufferedReader().use { it.readText() }
            }.getOrNull() ?: return@mapNotNull null

            Power(
                id = file.removeSuffix(".js"),
                name = grab(source, "name") ?: file.removeSuffix(".js"),
                description = grab(source, "description") ?: "",
                keywords = keywordList(source),
                argsHint = grab(source, "argsHint") ?: "",
                sampleArgs = sampleArgs(source),
                // QuickJS has no module system: any require() cannot be satisfied.
                desktopOnly = source.contains("require("),
            )
        }

        cached = list
        return list
    }

    fun search(context: Context, query: String, limit: Int = 6): List<Power> {
        val all = load(context)
        val q = query.trim().lowercase()
        if (q.isEmpty()) return all.filter { !it.desktopOnly }.take(limit)

        val terms = q.split(' ', ',', '_').filter { it.length > 1 }
        return all
            .filter { !it.desktopOnly }
            .map { power ->
                val haystack = (power.name + " " + power.description + " " + power.keywords).lowercase()
                var score = 0
                for (term in terms) {
                    if (power.name.lowercase().contains(term)) score += 5
                    if (power.keywords.lowercase().contains(term)) score += 3
                    if (haystack.contains(term)) score += 1
                }
                power to score
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    fun byName(context: Context, name: String): Power? {
        val wanted = name.trim().lowercase()
        return load(context).firstOrNull {
            it.name.lowercase() == wanted || it.id.lowercase() == wanted
        }
    }

    private val keywordsRegex = Regex("""keywords:\s*\[([^\]]*)\]""")
    private val sampleArgsRegex = Regex("""sampleArgs:\s*(\{.*?\}),?\s*\r?\n""")

    private fun grab(source: String, field: String): String? =
        Regex("""$field:\s*"((?:[^"\\]|\\.)*)"""").find(source)?.groupValues?.get(1)

    private fun keywordList(source: String): String {
        val raw = keywordsRegex.find(source)?.groupValues?.get(1) ?: return ""
        return raw.split(',')
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotEmpty() }
            .joinToString(", ")
    }

    private fun sampleArgs(source: String): String {
        val raw = sampleArgsRegex.find(source)?.groupValues?.get(1)
        return raw ?: "{}"
    }
}
