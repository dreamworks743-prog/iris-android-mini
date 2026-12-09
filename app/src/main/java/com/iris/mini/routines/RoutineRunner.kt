package com.iris.mini.routines

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.iris.mini.data.AuditLog
import com.iris.mini.data.RoutineStore
import com.iris.mini.tools.ToolRegistry
import com.iris.mini.tools.ToolResult
import com.iris.mini.voice.SessionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * F11 — Deterministic routine executor & AlarmManager scheduler.
 *
 * Runs steps sequentially through [ToolRegistry.execute], automatically skips any tool in
 * `CONFIRM_REQUIRED` with a logged note ("skipped: needs approval") so background routines
 * never silently write files or place calls, stops on the first `ok = false` failure, and
 * guards each routine with a per-routine [Mutex] against overlapping executions.
 */
object RoutineRunner {

    data class StepOutcome(
        val position: Int,
        val tool: String,
        val ok: Boolean,
        val skipped: Boolean,
        val message: String,
    )

    data class Result(
        val routineId: Long,
        val routineName: String,
        val ok: Boolean,
        val summary: String,
        val outcomes: List<StepOutcome>,
    )

    private val routineLocks = ConcurrentHashMap<Long, Mutex>()

    fun run(context: Context, routineId: Long, @Suppress("unused") scope: CoroutineScope): Result =
        runBlocking(Dispatchers.IO) {
            runSuspend(context, routineId)
        }

    suspend fun runSuspend(context: Context, routineId: Long): Result = withContext(Dispatchers.IO) {
        val mutex = routineLocks.computeIfAbsent(routineId) { Mutex() }
        mutex.withLock {
            val routine = RoutineStore.get(context, routineId)
                ?: return@withLock Result(
                    routineId = routineId,
                    routineName = "Unknown",
                    ok = false,
                    summary = "Error: Routine #$routineId was not found.",
                    outcomes = emptyList(),
                )
            val steps = RoutineStore.stepsFor(context, routineId)
            val registry = ToolRegistry(context)
            val knownTools = ToolRegistry.declaredToolNames().toSet()

            val result = executeSteps(
                routineId = routine.id,
                routineName = routine.name,
                steps = steps,
                knownTools = knownTools,
                requiresConfirmation = { toolName -> registry.requiresConfirmation(toolName) },
                executor = { toolName, argsJson ->
                    val json = runCatching { JSONObject(argsJson.ifBlank { "{}" }) }.getOrElse { JSONObject() }
                    val res = registry.execute(toolName, json)
                    AuditLog.record(
                        context,
                        toolName,
                        json.toString(),
                        res.text,
                        if (res.ok) "routine-ok" else "routine-error",
                    )
                    res
                },
                onSkip = { toolName, argsJson, note ->
                    AuditLog.record(context, toolName, argsJson, note, "routine-skipped")
                },
            )
            SessionBus.note("Routine '${routine.name}': ${result.summary}")
            result
        }
    }

    /** Pure, deterministic step runner usable directly in JVM unit tests without Android Context. */
    internal fun executeSteps(
        routineId: Long,
        routineName: String,
        steps: List<RoutineStore.Step>,
        knownTools: Set<String>,
        requiresConfirmation: (String) -> Boolean,
        executor: (tool: String, argsJson: String) -> ToolResult,
        onSkip: (tool: String, argsJson: String, note: String) -> Unit = { _, _, _ -> },
    ): Result {
        val ordered = steps.sortedBy { it.position }
        if (ordered.isEmpty()) {
            return Result(
                routineId = routineId,
                routineName = routineName,
                ok = true,
                summary = "Routine '$routineName' has no steps to run.",
                outcomes = emptyList(),
            )
        }

        val outcomes = mutableListOf<StepOutcome>()
        for (step in ordered) {
            val tool = step.tool.trim()
            if (tool !in knownTools) {
                val note = "skipped: unknown tool '$tool'"
                onSkip(tool, step.args, note)
                outcomes += StepOutcome(step.position, tool, ok = true, skipped = true, message = note)
                continue
            }
            if (requiresConfirmation(tool)) {
                val note = "skipped: needs approval"
                onSkip(tool, step.args, note)
                outcomes += StepOutcome(step.position, tool, ok = true, skipped = true, message = note)
                continue
            }

            val res = runCatching { executor(tool, step.args) }
                .getOrElse { ToolResult(false, "Error: ${it.message ?: it.javaClass.simpleName}") }
            outcomes += StepOutcome(step.position, tool, ok = res.ok, skipped = false, message = res.text)
            if (!res.ok) {
                val stepNum = step.position + 1
                return Result(
                    routineId = routineId,
                    routineName = routineName,
                    ok = false,
                    summary = "Stopped at step $stepNum ($tool): ${res.text}",
                    outcomes = outcomes,
                )
            }
        }

        val executedCount = outcomes.count { !it.skipped }
        val skippedCount = outcomes.count { it.skipped }
        val tail = if (skippedCount > 0) " ($skippedCount skipped)" else ""
        return Result(
            routineId = routineId,
            routineName = routineName,
            ok = true,
            summary = "Ran $executedCount step${if (executedCount == 1) "" else "s"} for '$routineName'$tail.",
            outcomes = outcomes,
        )
    }

    fun canUseExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    fun scheduleAll(context: Context) {
        val routines = RoutineStore.list(context)
        routines.forEach { routine ->
            if (routine.enabled &&
                routine.trigger == RoutineStore.TRIGGER_TIME &&
                routine.hour != null &&
                routine.minute != null
            ) {
                scheduleOne(context, routine)
            } else {
                cancel(context, routine.id)
            }
        }
    }

    fun scheduleOne(context: Context, routine: RoutineStore.Routine) {
        val hour = routine.hour ?: return
        val minute = routine.minute ?: return
        val triggerAt = RoutineStore.nextTriggerMillis(hour, minute, routine.daysMask) ?: return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = alarmPendingIntent(context, routine.id)

        runCatching {
            if (canUseExactAlarms(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }

    fun cancel(context: Context, id: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { am.cancel(alarmPendingIntent(context, id)) }
    }

    private fun alarmPendingIntent(context: Context, routineId: Long): PendingIntent {
        val intent = Intent(context, RoutineReceiver::class.java)
            .setAction(RoutineReceiver.ACTION_RUN_ROUTINE)
            .putExtra(RoutineReceiver.EXTRA_ROUTINE_ID, routineId)
        val requestCode = (routineId.toInt() and 0x7FFF) + 9000
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
