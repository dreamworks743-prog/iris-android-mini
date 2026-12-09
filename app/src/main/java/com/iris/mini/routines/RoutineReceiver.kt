package com.iris.mini.routines

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * F11 — BroadcastReceiver for timed routine alarms and post-reboot rescheduling.
 */
class RoutineReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        scope.launch {
            try {
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        RoutineRunner.scheduleAll(appContext)
                    }
                    ACTION_RUN_ROUTINE -> {
                        val routineId = intent.getLongExtra(EXTRA_ROUTINE_ID, -1L)
                        if (routineId > 0L) {
                            RoutineRunner.runSuspend(appContext, routineId)
                            // Re-arm the next day's occurrence for repeating TIME routines
                            RoutineRunner.scheduleAll(appContext)
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_RUN_ROUTINE = "com.iris.mini.ACTION_RUN_ROUTINE"
        const val EXTRA_ROUTINE_ID = "routine_id"
    }
}
