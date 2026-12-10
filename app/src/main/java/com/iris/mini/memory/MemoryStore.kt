package com.iris.mini.memory

import android.content.ContentValues
import android.content.Context
import com.iris.mini.data.IrisDb
import com.iris.mini.tools.Workspace
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Feature C2/C3 — Structured long-term memory with contradiction protection, pinning,
 * provenance-aware decay, workspace JSON export, and relationship scoring for Presence.
 */
object MemoryStore {

    private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
    internal const val CONSOLIDATED_DECAY_DAYS = 90L

    data class Fact(
        val id: Long,
        val subject: String,
        val predicate: String,
        val value: String,
        val confidence: Double,
        val pinned: Boolean,
        val updatedAt: Long,
        val source: String,
    )

    data class Conflict(
        val id: Long,
        val subject: String,
        val predicate: String,
        val oldValue: String,
        val newValue: String,
    )

    data class Relation(
        val id: Long,
        val person: String,
        val role: String,
        val notes: String,
        val sentiment: Int,
        val updatedAt: Long,
    )

    sealed interface Capture {
        data class Stored(val fact: Fact, val reinforced: Boolean) : Capture
        data class Contradiction(val conflict: Conflict) : Capture
    }

    internal fun normalizeKey(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), "_")

    fun capture(
        context: Context,
        subject: String,
        predicate: String,
        value: String,
        confidence: Double = 0.8,
        source: String = "said",
        nowMs: Long = System.currentTimeMillis(),
    ): Capture? {
        val normSubject = normalizeKey(subject).ifBlank { return null }
        val normPredicate = normalizeKey(predicate).ifBlank { return null }
        val cleanValue = value.trim().take(1_000)
        if (cleanValue.isEmpty()) return null
        val safeConfidence = confidence.coerceIn(0.1, 1.0)
        val safeSource = source.trim().ifBlank { "said" }

        val db = IrisDb.get(context).writableDatabase
        val existing = findExact(context, normSubject, normPredicate)

        if (existing == null) {
            val id = runCatching {
                db.insert(
                    "fact",
                    null,
                    ContentValues().apply {
                        put("subject", normSubject)
                        put("predicate", normPredicate)
                        put("object", cleanValue)
                        put("confidence", safeConfidence)
                        put("source", safeSource)
                        put("pinned", 0)
                        put("created_at", nowMs)
                        put("updated_at", nowMs)
                        put("last_used_at", nowMs)
                    },
                )
            }.getOrDefault(-1L)
            if (id < 0L) return null
            maybeUpsertRelation(context, normSubject, normPredicate, cleanValue, nowMs)
            return Capture.Stored(
                fact = Fact(
                    id = id,
                    subject = normSubject,
                    predicate = normPredicate,
                    value = cleanValue,
                    confidence = safeConfidence,
                    pinned = false,
                    updatedAt = nowMs,
                    source = safeSource,
                ),
                reinforced = false,
            )
        }

        if (existing.value.trim().equals(cleanValue, ignoreCase = true)) {
            val bumped = minOf(1.0, maxOf(existing.confidence, safeConfidence) + 0.05)
            runCatching {
                db.update(
                    "fact",
                    ContentValues().apply {
                        put("confidence", bumped)
                        put("updated_at", nowMs)
                        put("last_used_at", nowMs)
                    },
                    "id = ?",
                    arrayOf(existing.id.toString()),
                )
            }
            maybeUpsertRelation(context, normSubject, normPredicate, cleanValue, nowMs)
            return Capture.Stored(
                fact = existing.copy(confidence = bumped, updatedAt = nowMs),
                reinforced = true,
            )
        }

        // Contradiction: record in fact_conflict and leave existing fact untouched!
        val conflictId = runCatching {
            db.insert(
                "fact_conflict",
                null,
                ContentValues().apply {
                    put("subject", normSubject)
                    put("predicate", normPredicate)
                    put("old_object", existing.value)
                    put("new_object", cleanValue)
                    put("created_at", nowMs)
                    put("resolved", 0)
                },
            )
        }.getOrDefault(-1L)
        if (conflictId < 0L) return null
        return Capture.Contradiction(
            Conflict(
                id = conflictId,
                subject = normSubject,
                predicate = normPredicate,
                oldValue = existing.value,
                newValue = cleanValue,
            ),
        )
    }

    fun all(context: Context): List<Fact> {
        val out = mutableListOf<Fact>()
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, subject, predicate, object, confidence, pinned, updated_at, source " +
                    "FROM fact ORDER BY pinned DESC, confidence DESC, updated_at DESC",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    out += readFact(cursor)
                }
            }
        }
        return out
    }

    fun factsAbout(context: Context, subject: String): List<Fact> {
        val norm = normalizeKey(subject)
        if (norm.isEmpty()) return emptyList()
        val bare = norm.substringAfterLast(':')
        val out = mutableListOf<Fact>()
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, subject, predicate, object, confidence, pinned, updated_at, source " +
                    "FROM fact WHERE subject = ? OR subject = ? OR subject LIKE ? " +
                    "ORDER BY pinned DESC, confidence DESC, updated_at DESC",
                arrayOf(norm, "person:$bare", "%:$bare"),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    out += readFact(cursor)
                }
            }
        }
        touchLastUsed(context, out.map { it.id })
        return out
    }

    fun relationAbout(context: Context, person: String): Relation? {
        val norm = normalizeKey(person).substringAfterLast(':')
        if (norm.isEmpty()) return null
        return runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, person, role, notes, sentiment, updated_at FROM relation " +
                    "WHERE lower(person) = ? OR lower(person) LIKE ? ORDER BY updated_at DESC LIMIT 1",
                arrayOf(norm, "%$norm%"),
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    Relation(
                        id = cursor.getLong(0),
                        person = cursor.getString(1) ?: norm,
                        role = cursor.getString(2) ?: "",
                        notes = cursor.getString(3) ?: "",
                        sentiment = cursor.getInt(4),
                        updatedAt = cursor.getLong(5),
                    )
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    fun search(context: Context, text: String, limit: Int = 12): List<Fact> {
        val trimmed = text.trim()
        val safeLimit = limit.coerceIn(1, 50)
        if (trimmed.isEmpty()) return all(context).take(safeLimit)
        val norm = normalizeKey(trimmed)
        val likeRaw = "%$trimmed%"
        val likeNorm = "%$norm%"
        val out = mutableListOf<Fact>()
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, subject, predicate, object, confidence, pinned, updated_at, source " +
                    "FROM fact WHERE lower(subject) LIKE lower(?) OR lower(predicate) LIKE lower(?) " +
                    "OR lower(object) LIKE lower(?) OR lower(subject) LIKE lower(?) OR lower(predicate) LIKE lower(?) " +
                    "ORDER BY pinned DESC, confidence DESC, updated_at DESC LIMIT ?",
                arrayOf(likeRaw, likeRaw, likeRaw, likeNorm, likeNorm, safeLimit.toString()),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    out += readFact(cursor)
                }
            }
        }
        touchLastUsed(context, out.map { it.id })
        return out
    }

    fun promptBlock(context: Context, limit: Int = 8): String =
        formatPromptBlock(all(context), conflicts(context), limit)

    internal fun formatPromptBlock(
        facts: List<Fact>,
        unresolvedConflicts: List<Conflict>,
        limit: Int = 8,
    ): String {
        val sorted = facts
            .sortedWith(
                compareByDescending<Fact> { it.pinned }
                    .thenByDescending { it.confidence }
                    .thenByDescending { it.updatedAt },
            )
            .take(limit.coerceIn(1, 30))

        if (sorted.isEmpty() && unresolvedConflicts.isEmpty()) return "None yet."

        return buildString {
            sorted.forEach { f ->
                val pinMark = if (f.pinned) "[pinned] " else ""
                val conf = String.format(Locale.ENGLISH, "%.2f", f.confidence)
                appendLine("- $pinMark${f.subject}.${f.predicate} = ${f.value} (conf $conf)")
            }
            if (unresolvedConflicts.isNotEmpty()) {
                appendLine("Unresolved memory conflicts (ask gently at most once to clarify):")
                unresolvedConflicts.take(3).forEach { c ->
                    appendLine("- #${c.id} ${c.subject}.${c.predicate}: old=\"${c.oldValue}\" vs new=\"${c.newValue}\"")
                }
            }
        }.trimEnd()
    }

    fun conflicts(context: Context): List<Conflict> {
        val out = mutableListOf<Conflict>()
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, subject, predicate, old_object, new_object FROM fact_conflict " +
                    "WHERE resolved = 0 ORDER BY created_at DESC, id DESC",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    out += Conflict(
                        id = cursor.getLong(0),
                        subject = cursor.getString(1) ?: "",
                        predicate = cursor.getString(2) ?: "",
                        oldValue = cursor.getString(3) ?: "",
                        newValue = cursor.getString(4) ?: "",
                    )
                }
            }
        }
        return out
    }

    fun resolveConflict(context: Context, id: Long, useNew: Boolean) {
        val db = IrisDb.get(context).writableDatabase
        val now = System.currentTimeMillis()
        runCatching {
            var subject = ""
            var predicate = ""
            var newValue = ""
            db.rawQuery(
                "SELECT subject, predicate, new_object FROM fact_conflict WHERE id = ?",
                arrayOf(id.toString()),
            ).use { c ->
                if (c.moveToFirst()) {
                    subject = c.getString(0) ?: ""
                    predicate = c.getString(1) ?: ""
                    newValue = c.getString(2) ?: ""
                }
            }

            db.update(
                "fact_conflict",
                ContentValues().apply { put("resolved", 1) },
                "id = ?",
                arrayOf(id.toString()),
            )

            if (useNew && subject.isNotBlank() && predicate.isNotBlank() && newValue.isNotBlank()) {
                val updated = db.update(
                    "fact",
                    ContentValues().apply {
                        put("object", newValue)
                        put("confidence", 0.9)
                        put("updated_at", now)
                        put("last_used_at", now)
                    },
                    "subject = ? AND predicate = ?",
                    arrayOf(subject, predicate),
                )
                if (updated == 0) {
                    db.insert(
                        "fact",
                        null,
                        ContentValues().apply {
                            put("subject", subject)
                            put("predicate", predicate)
                            put("object", newValue)
                            put("confidence", 0.9)
                            put("source", "said")
                            put("pinned", 0)
                            put("created_at", now)
                            put("updated_at", now)
                            put("last_used_at", now)
                        },
                    )
                }
            }
        }
    }

    fun pin(context: Context, id: Long, pinned: Boolean) {
        runCatching {
            IrisDb.get(context).writableDatabase.update(
                "fact",
                ContentValues().apply { put("pinned", if (pinned) 1 else 0) },
                "id = ?",
                arrayOf(id.toString()),
            )
        }
    }

    fun forget(context: Context, id: Long) {
        runCatching {
            IrisDb.get(context).writableDatabase.delete("fact", "id = ?", arrayOf(id.toString()))
        }
    }

    fun forgetKey(context: Context, subject: String, predicate: String?): Int {
        val normSubject = normalizeKey(subject)
        if (normSubject.isEmpty()) return 0
        val normPred = predicate?.let { normalizeKey(it) }.orEmpty()
        return runCatching {
            val db = IrisDb.get(context).writableDatabase
            if (normPred.isEmpty()) {
                db.delete("fact_conflict", "subject = ?", arrayOf(normSubject))
                db.delete("fact", "subject = ?", arrayOf(normSubject))
            } else {
                db.delete(
                    "fact_conflict",
                    "subject = ? AND predicate = ?",
                    arrayOf(normSubject, normPred),
                )
                db.delete(
                    "fact",
                    "subject = ? AND predicate = ?",
                    arrayOf(normSubject, normPred),
                )
            }
        }.getOrDefault(0)
    }

    fun forgetAll(context: Context) {
        runCatching {
            val db = IrisDb.get(context).writableDatabase
            db.delete("fact", null, null)
            db.delete("fact_conflict", null, null)
            db.delete("episode", null, null)
            db.delete("relation", null, null)
        }
    }

    /** Decay old unpinned consolidated facts (>90d untouched); never deletes pinned or 'said' facts. */
    fun prune(context: Context, nowMs: Long = System.currentTimeMillis()): Int {
        val cutoff = nowMs - CONSOLIDATED_DECAY_DAYS * MILLIS_PER_DAY
        return runCatching {
            IrisDb.get(context).writableDatabase.delete(
                "fact",
                "pinned = 0 AND source = 'consolidated' AND COALESCE(last_used_at, updated_at) < ?",
                arrayOf(cutoff.toString()),
            )
        }.getOrDefault(0)
    }

    internal fun shouldPruneFact(
        source: String,
        pinned: Boolean,
        lastTouchedMs: Long,
        nowMs: Long,
    ): Boolean {
        if (pinned) return false
        if (!source.equals("consolidated", ignoreCase = true)) return false
        return lastTouchedMs < (nowMs - CONSOLIDATED_DECAY_DAYS * MILLIS_PER_DAY)
    }

    fun export(context: Context): String {
        val factsArr = JSONArray()
        all(context).forEach { f ->
            factsArr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("subject", f.subject)
                    .put("predicate", f.predicate)
                    .put("value", f.value)
                    .put("confidence", f.confidence)
                    .put("pinned", f.pinned)
                    .put("source", f.source)
                    .put("updatedAt", f.updatedAt),
            )
        }

        val conflictsArr = JSONArray()
        conflicts(context).forEach { c ->
            conflictsArr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("subject", c.subject)
                    .put("predicate", c.predicate)
                    .put("oldValue", c.oldValue)
                    .put("newValue", c.newValue),
            )
        }

        val episodesArr = JSONArray()
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, ts, summary, tags FROM episode ORDER BY ts DESC LIMIT 200",
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    episodesArr.put(
                        JSONObject()
                            .put("id", c.getLong(0))
                            .put("ts", c.getLong(1))
                            .put("summary", c.getString(2) ?: "")
                            .put("tags", c.getString(3) ?: ""),
                    )
                }
            }
        }

        val relationsArr = JSONArray()
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, person, role, notes, sentiment, updated_at FROM relation ORDER BY updated_at DESC",
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    relationsArr.put(
                        JSONObject()
                            .put("id", c.getLong(0))
                            .put("person", c.getString(1) ?: "")
                            .put("role", c.getString(2) ?: "")
                            .put("notes", c.getString(3) ?: "")
                            .put("sentiment", c.getInt(4))
                            .put("updatedAt", c.getLong(5)),
                    )
                }
            }
        }

        return JSONObject()
            .put("exportedAt", Instant.now().toString())
            .put("facts", factsArr)
            .put("conflicts", conflictsArr)
            .put("episodes", episodesArr)
            .put("relations", relationsArr)
            .toString(2)
    }

    fun exportToWorkspace(context: Context): String? {
        if (!Workspace.isSet(context)) return null
        val filename = "iris-memory-${LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)}.json"
        val file = Workspace.resolve(context, filename, create = true, fileTarget = true) ?: return null
        return if (Workspace.writeText(context, file, export(context))) filename else null
    }

    fun rememberEpisode(context: Context, summary: String, tags: String = "") {
        val cleaned = summary.trim().take(1_000)
        if (cleaned.isEmpty()) return
        runCatching {
            IrisDb.get(context).writableDatabase.insert(
                "episode",
                null,
                ContentValues().apply {
                    put("ts", System.currentTimeMillis())
                    put("summary", cleaned)
                    put("tags", tags.trim().take(300))
                },
            )
        }
    }

    /** True when the user has recorded an active exam, study, or learning goal in structured memory. */
    fun hasActiveStudyGoal(context: Context): Boolean {
        val facts = all(context)
        return facts.any { f ->
            val combined = "${f.subject} ${f.predicate} ${f.value}".lowercase(Locale.ROOT)
            combined.contains("exam") ||
                combined.contains("study") ||
                combined.contains("jee") ||
                combined.contains("neet") ||
                combined.contains("upsc") ||
                combined.contains("gate") ||
                combined.contains("course") ||
                combined.contains("assignment") ||
                combined.contains("syllabus") ||
                combined.contains("padhai") ||
                combined.contains("padai")
        }
    }

    /** Relationship depth score (0.2 fresh -> 1.0 deep) consumed by Feature B PresencePolicy. */
    fun relationshipScore(context: Context): Double {
        val db = IrisDb.get(context)
        val factCount = db.count("fact")
        val episodeCount = db.count("episode")
        val pinnedCount = runCatching {
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM fact WHERE pinned = 1", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }.getOrDefault(0)
        val sessionCount = runCatching {
            db.readableDatabase.rawQuery("SELECT COUNT(DISTINCT session_id) FROM transcript", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }.getOrDefault(0)
        return computeRelationshipScore(factCount, pinnedCount, episodeCount, sessionCount)
    }

    internal fun computeRelationshipScore(
        factCount: Int,
        pinnedCount: Int,
        episodeCount: Int,
        sessionCount: Int,
    ): Double {
        val score = 0.20 +
            factCount.coerceAtLeast(0) * 0.03 +
            pinnedCount.coerceAtLeast(0) * 0.05 +
            episodeCount.coerceAtLeast(0) * 0.02 +
            sessionCount.coerceAtLeast(0) * 0.02
        return score.coerceIn(0.20, 1.0)
    }

    private fun findExact(context: Context, subject: String, predicate: String): Fact? = runCatching {
        IrisDb.get(context).readableDatabase.rawQuery(
            "SELECT id, subject, predicate, object, confidence, pinned, updated_at, source " +
                "FROM fact WHERE subject = ? AND predicate = ? LIMIT 1",
            arrayOf(subject, predicate),
        ).use { cursor ->
            if (cursor.moveToFirst()) readFact(cursor) else null
        }
    }.getOrNull()

    private fun maybeUpsertRelation(
        context: Context,
        subject: String,
        predicate: String,
        value: String,
        nowMs: Long,
    ) {
        if (!subject.contains(':')) return
        val prefix = subject.substringBefore(':')
        if (prefix !in setOf("person", "boss", "friend", "family", "colleague", "teacher", "mentor")) return
        val personName = subject.substringAfter(':').trim()
        if (personName.isEmpty()) return

        runCatching {
            val db = IrisDb.get(context).writableDatabase
            val existingRole = if (predicate == "role") value else if (prefix != "person") prefix else ""
            val existingNotes = if (predicate != "role") "$predicate: $value" else ""
            val updated = db.update(
                "relation",
                ContentValues().apply {
                    if (existingRole.isNotBlank()) put("role", existingRole)
                    if (existingNotes.isNotBlank()) put("notes", existingNotes)
                    put("updated_at", nowMs)
                },
                "person = ?",
                arrayOf(personName),
            )
            if (updated == 0) {
                db.insert(
                    "relation",
                    null,
                    ContentValues().apply {
                        put("person", personName)
                        put("role", existingRole)
                        put("notes", existingNotes)
                        put("sentiment", 0)
                        put("updated_at", nowMs)
                    },
                )
            }
        }
    }

    private fun touchLastUsed(context: Context, ids: List<Long>) {
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        runCatching {
            val db = IrisDb.get(context).writableDatabase
            ids.forEach { id ->
                db.update(
                    "fact",
                    ContentValues().apply { put("last_used_at", now) },
                    "id = ?",
                    arrayOf(id.toString()),
                )
            }
        }
    }

    private fun readFact(cursor: android.database.Cursor): Fact = Fact(
        id = cursor.getLong(0),
        subject = cursor.getString(1) ?: "user",
        predicate = cursor.getString(2) ?: "note",
        value = cursor.getString(3) ?: "",
        confidence = cursor.getDouble(4),
        pinned = cursor.getInt(5) != 0,
        updatedAt = cursor.getLong(6),
        source = cursor.getString(7) ?: "said",
    )
}
