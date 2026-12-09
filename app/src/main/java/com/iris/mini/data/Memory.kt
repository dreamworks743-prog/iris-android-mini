package com.iris.mini.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Long-term memory: the facts the user asked the assistant to keep.
 *
 * Phase 1 kept these in SharedPreferences as one JSON blob (ported straight from
 * utils/memory.ts). Phase 2 moves them into SQLite so they survive properly, can be
 * listed, and can later be joined by a summarised conversation window.
 */
object Memory {

    private const val MAX = 50

    @Volatile
    private var cachedItems: List<String>? = null

    fun load(context: Context): List<String> {
        cachedItems?.let { return it }
        val out = mutableListOf<String>()
        runCatching {
            IrisDb.get(context).readableDatabase
                .rawQuery("SELECT text FROM memory ORDER BY id ASC", null)
                .use { cursor ->
                    while (cursor.moveToNext()) {
                        val text = cursor.getString(0)
                        if (!text.isNullOrBlank()) out += text
                    }
                }
        }
        val snapshot = out.toList()
        cachedItems = snapshot
        return snapshot
    }

    fun add(context: Context, text: String): List<String> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return load(context)

        val existing = load(context)
        if (existing.any { it.equals(cleaned, ignoreCase = true) }) return existing

        runCatching {
            val db = IrisDb.get(context)
            db.insertMemory(cleaned, System.currentTimeMillis())
            db.writableDatabase.execSQL(
                "DELETE FROM memory WHERE id NOT IN (SELECT id FROM memory ORDER BY id DESC LIMIT $MAX)"
            )
        }
        cachedItems = null
        return load(context)
    }

    fun forget(context: Context, needle: String): Int {
        if (needle.isBlank()) return 0
        var removed = 0
        runCatching {
            removed = IrisDb.get(context).writableDatabase.delete(
                "memory",
                "text LIKE ?",
                arrayOf("%${needle.trim()}%"),
            )
        }
        cachedItems = null
        return removed
    }

    fun clear(context: Context) {
        cachedItems = null
        runCatching { IrisDb.get(context).writableDatabase.delete("memory", null, null) }
    }

    fun asPromptBlock(context: Context): String {
        val items = load(context)
        if (items.isEmpty()) return "None."
        return items.joinToString(separator = "\n") { "- $it" }
    }

    fun asJson(context: Context): String {
        val arr = JSONArray()
        load(context).forEach { arr.put(it) }
        return JSONObject().put("entries", arr).toString()
    }
}
