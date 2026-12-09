package com.iris.mini.data

import android.content.Context

/**
 * Every tool invocation, what it was asked to do, what came back, and whether the user
 * approved it. Plan section 4.6: the log is what turns the assistant from a black box into
 * something a person can inspect and trust.
 */
object AuditLog {

    data class Entry(
        val id: Long,
        val timestamp: Long,
        val tool: String,
        val args: String,
        val result: String,
        val status: String,
    )

    private const val KEEP = 500

    fun record(context: Context, tool: String, args: String, result: String, status: String) {
        val db = IrisDb.get(context)
        runCatching {
            db.insertAudit(System.currentTimeMillis(), tool, args, result, status)
            db.pruneAudit(KEEP)
        }
    }

    fun recent(context: Context, limit: Int = 80): List<Entry> {
        val out = mutableListOf<Entry>()
        runCatching {
            IrisDb.get(context).readableDatabase
                .rawQuery("SELECT id, ts, tool, args, result, status FROM audit ORDER BY id DESC LIMIT $limit", null)
                .use { cursor ->
                    while (cursor.moveToNext()) {
                        out += Entry(
                            id = cursor.getLong(0),
                            timestamp = cursor.getLong(1),
                            tool = cursor.getString(2),
                            args = cursor.getString(3) ?: "",
                            result = cursor.getString(4) ?: "",
                            status = cursor.getString(5) ?: "",
                        )
                    }
                }
        }
        return out
    }

    fun clear(context: Context) {
        runCatching { IrisDb.get(context).writableDatabase.delete("audit", null, null) }
    }
}
