package com.iris.mini.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local store for the audit log and long-term memory.
 *
 * Hand-rolled SQLite rather than Room: Room would add the KSP code generator and two more
 * plugin versions to a build that already has to compile on modest hardware. The schema and
 * the access objects below are shaped so Room can replace this file later without touching
 * callers (plan section 4.7).
 */
class IrisDb private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, NAME, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE audit (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                tool TEXT NOT NULL,
                args TEXT NOT NULL,
                result TEXT NOT NULL,
                status TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE memory (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_audit_ts ON audit(ts)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 is the first schema. Future migrations go here, never a drop.
    }

    fun insertAudit(ts: Long, tool: String, args: String, result: String, status: String) {
        writableDatabase.insert("audit", null, ContentValues().apply {
            put("ts", ts)
            put("tool", tool)
            put("args", args.take(2000))
            put("result", result.take(2000))
            put("status", status)
        })
    }

    fun pruneAudit(keep: Int) {
        writableDatabase.execSQL(
            "DELETE FROM audit WHERE id NOT IN (SELECT id FROM audit ORDER BY id DESC LIMIT $keep)"
        )
    }

    fun insertMemory(text: String, createdAt: Long) {
        writableDatabase.insert("memory", null, ContentValues().apply {
            put("text", text)
            put("created_at", createdAt)
        })
    }

    companion object {
        private const val NAME = "iris.db"
        private const val VERSION = 1

        @Volatile
        private var instance: IrisDb? = null

        fun get(context: Context): IrisDb =
            instance ?: synchronized(this) {
                instance ?: IrisDb(context).also { instance = it }
            }
    }
}
