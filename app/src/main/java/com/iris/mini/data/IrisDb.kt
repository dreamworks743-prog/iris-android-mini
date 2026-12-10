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

    init {
        runCatching { setWriteAheadLoggingEnabled(true) }
    }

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
        createTranscriptTables(db)
        createRoutineTables(db)
        createMindTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Non-destructive incremental migrations — never drop user tables.
        if (oldVersion < 2) {
            createTranscriptTables(db)
        }
        if (oldVersion < 3) {
            createRoutineTables(db)
        }
        if (oldVersion < 4) {
            createMindTables(db)
            migrateLegacyMemoryToFacts(db)
        }
    }

    private fun createTranscriptTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS transcript (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                session_id TEXT NOT NULL,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                ts INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_transcript_ts ON transcript(ts)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_transcript_text ON transcript(text)")
    }

    private fun createRoutineTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS routine (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                trigger TEXT NOT NULL,
                hour INTEGER,
                minute INTEGER,
                days_mask INTEGER DEFAULT 127,
                enabled INTEGER DEFAULT 1,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS routine_step (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                routine_id INTEGER NOT NULL,
                position INTEGER NOT NULL,
                tool TEXT NOT NULL,
                args TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_routine_step_rid ON routine_step(routine_id, position)")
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

    /** Safe allowlisted row count used by Self-Model Diagnostics. */
    fun count(table: String): Int {
        if (table !in ALLOWED_TABLES) return 0
        return runCatching {
            readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
        }.getOrDefault(0)
    }

    companion object {
        private const val NAME = "iris.db"
        private const val VERSION = 4

        private val ALLOWED_TABLES = setOf(
            "audit",
            "memory",
            "transcript",
            "routine",
            "routine_step",
            "fact",
            "fact_conflict",
            "episode",
            "relation",
            "presence_event",
        )

        @Volatile
        private var instance: IrisDb? = null

        fun get(context: Context): IrisDb =
            instance ?: synchronized(this) {
                instance ?: IrisDb(context).also { instance = it }
            }

        internal fun createMindTables(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS fact (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    subject TEXT NOT NULL,
                    predicate TEXT NOT NULL,
                    object TEXT NOT NULL,
                    confidence REAL NOT NULL DEFAULT 0.7,
                    source TEXT NOT NULL,
                    pinned INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    last_used_at INTEGER
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_fact_sp ON fact(subject, predicate)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS fact_conflict (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    subject TEXT NOT NULL,
                    predicate TEXT NOT NULL,
                    old_object TEXT NOT NULL,
                    new_object TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    resolved INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS episode (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    ts INTEGER NOT NULL,
                    summary TEXT NOT NULL,
                    tags TEXT
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_episode_ts ON episode(ts)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS relation (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    person TEXT NOT NULL UNIQUE,
                    role TEXT,
                    notes TEXT,
                    sentiment INTEGER NOT NULL DEFAULT 0,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent()
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS presence_event (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    ts INTEGER NOT NULL,
                    kind TEXT NOT NULL,
                    package_name TEXT,
                    category TEXT,
                    score REAL,
                    text TEXT
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_presence_event_ts ON presence_event(ts)")
        }

        internal fun migrateLegacyMemoryToFacts(db: SQLiteDatabase) {
            // Distinct predicate ('note_' || id) preserves every legacy row under UNIQUE(subject, predicate)
            // without dropping the legacy memory table.
            db.execSQL(
                """
                INSERT OR IGNORE INTO fact (
                    subject, predicate, object, confidence, source, pinned, created_at, updated_at
                )
                SELECT 'user', 'note_' || id, text, 0.8, 'imported', 0, created_at, created_at
                FROM memory
                """.trimIndent()
            )
        }
    }
}
