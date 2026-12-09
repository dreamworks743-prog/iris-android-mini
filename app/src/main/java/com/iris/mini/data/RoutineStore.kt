package com.iris.mini.data

import android.content.ContentValues
import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * F11 — SQLite CRUD for deterministic user-built routines (`routine` and `routine_step`).
 */
object RoutineStore {

    const val TRIGGER_MANUAL = "MANUAL"
    const val TRIGGER_TIME = "TIME"
    const val ALL_DAYS_MASK = 127 // bits 0..6 = Mon..Sun

    data class Routine(
        val id: Long = 0L,
        val name: String,
        val trigger: String = TRIGGER_MANUAL,
        val hour: Int? = null,
        val minute: Int? = null,
        val daysMask: Int = ALL_DAYS_MASK,
        val enabled: Boolean = true,
        val createdAt: Long = System.currentTimeMillis(),
    )

    data class Step(
        val id: Long = 0L,
        val routineId: Long = 0L,
        val position: Int,
        val tool: String,
        val args: String = "{}",
    )

    fun list(context: Context): List<Routine> {
        val out = mutableListOf<Routine>()
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, name, trigger, hour, minute, days_mask, enabled, created_at FROM routine ORDER BY id ASC",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    out += Routine(
                        id = cursor.getLong(0),
                        name = cursor.getString(1) ?: "",
                        trigger = cursor.getString(2) ?: TRIGGER_MANUAL,
                        hour = if (cursor.isNull(3)) null else cursor.getInt(3),
                        minute = if (cursor.isNull(4)) null else cursor.getInt(4),
                        daysMask = cursor.getInt(5),
                        enabled = cursor.getInt(6) != 0,
                        createdAt = cursor.getLong(7),
                    )
                }
            }
        }
        return out
    }

    fun get(context: Context, id: Long): Routine? =
        list(context).firstOrNull { it.id == id }

    fun findByName(context: Context, name: String): Routine? {
        val needle = name.trim()
        if (needle.isEmpty()) return null
        val all = list(context)
        return all.firstOrNull { it.name.equals(needle, ignoreCase = true) }
            ?: all.firstOrNull { it.name.contains(needle, ignoreCase = true) }
    }

    fun stepsFor(context: Context, routineId: Long): List<Step> {
        val out = mutableListOf<Step>()
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, routine_id, position, tool, args FROM routine_step WHERE routine_id = ? ORDER BY position ASC, id ASC",
                arrayOf(routineId.toString()),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    out += Step(
                        id = cursor.getLong(0),
                        routineId = cursor.getLong(1),
                        position = cursor.getInt(2),
                        tool = cursor.getString(3) ?: "",
                        args = cursor.getString(4) ?: "{}",
                    )
                }
            }
        }
        return out
    }

    /** Inserts a new routine (id == 0) or updates an existing one, replacing its steps atomically. */
    fun save(context: Context, routine: Routine, steps: List<Step>): Long {
        val db = IrisDb.get(context).writableDatabase
        db.beginTransaction()
        return try {
            val values = ContentValues().apply {
                put("name", routine.name.trim())
                put("trigger", if (routine.trigger == TRIGGER_TIME) TRIGGER_TIME else TRIGGER_MANUAL)
                if (routine.hour != null) put("hour", routine.hour.coerceIn(0, 23)) else putNull("hour")
                if (routine.minute != null) put("minute", routine.minute.coerceIn(0, 59)) else putNull("minute")
                put("days_mask", routine.daysMask and ALL_DAYS_MASK)
                put("enabled", if (routine.enabled) 1 else 0)
                put("created_at", routine.createdAt)
            }
            val targetId = if (routine.id > 0L) {
                db.update("routine", values, "id = ?", arrayOf(routine.id.toString()))
                routine.id
            } else {
                db.insert("routine", null, values)
            }
            db.delete("routine_step", "routine_id = ?", arrayOf(targetId.toString()))
            steps.forEachIndexed { idx, step ->
                if (step.tool.isNotBlank()) {
                    db.insert(
                        "routine_step",
                        null,
                        ContentValues().apply {
                            put("routine_id", targetId)
                            put("position", idx)
                            put("tool", step.tool.trim())
                            put("args", step.args.trim().ifBlank { "{}" })
                        },
                    )
                }
            }
            db.setTransactionSuccessful()
            targetId
        } finally {
            db.endTransaction()
        }
    }

    fun setEnabled(context: Context, id: Long, enabled: Boolean) {
        runCatching {
            IrisDb.get(context).writableDatabase.update(
                "routine",
                ContentValues().apply { put("enabled", if (enabled) 1 else 0) },
                "id = ?",
                arrayOf(id.toString()),
            )
        }
    }

    fun delete(context: Context, id: Long) {
        runCatching {
            val db = IrisDb.get(context).writableDatabase
            db.delete("routine_step", "routine_id = ?", arrayOf(id.toString()))
            db.delete("routine", "id = ?", arrayOf(id.toString()))
        }
    }

    /** Bit 0 = Monday (ISO day 1) … bit 6 = Sunday (ISO day 7). */
    fun matchesDayOfWeek(daysMask: Int, isoDayOfWeek: Int): Boolean {
        if (isoDayOfWeek !in 1..7) return false
        val bit = 1 shl (isoDayOfWeek - 1)
        return (daysMask and bit) != 0
    }

    /** Computes the next epoch millisecond >= [nowMillis] matching [hour]:[minute] and [daysMask]. */
    fun nextTriggerMillis(
        hour: Int,
        minute: Int,
        daysMask: Int,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        val effectiveMask = daysMask and ALL_DAYS_MASK
        if (effectiveMask == 0) return null
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val baseDate: LocalDate = now.toLocalDate()
        val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

        for (dayOffset in 0..7) {
            val candidateDate = baseDate.plusDays(dayOffset.toLong())
            if (!matchesDayOfWeek(effectiveMask, candidateDate.dayOfWeek.value)) continue
            val candidate = ZonedDateTime.of(candidateDate, time, zoneId)
            val millis = candidate.toInstant().toEpochMilli()
            if (millis > nowMillis + 1_000L) {
                return millis
            }
        }
        return null
    }
}
