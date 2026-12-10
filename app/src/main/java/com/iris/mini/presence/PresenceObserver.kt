package com.iris.mini.presence

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.iris.mini.MainActivity
import com.iris.mini.R
import com.iris.mini.data.IrisDb
import com.iris.mini.data.Prefs
import com.iris.mini.memory.MemoryStore
import com.iris.mini.voice.SessionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Feature B5 — Opt-in 30-second Presence observer loop, local decision audit log,
 * gentle notification delivery, and Gemini orb auto-speak callback.
 *
 * Privacy default: OFF. Refuses to start if Android Usage Access is denied.
 */
object PresenceObserver {

    private const val POLL_INTERVAL_MS = 30_000L
    private const val MAX_EVENTS_KEEP = 300
    private const val CHANNEL_ID = "iris_presence_nudge"
    private const val NOTIFICATION_ID = 4107
    const val ACTION_SNOOZE_TODAY = "com.iris.mini.ACTION_PRESENCE_SNOOZE"

    data class LiveSnapshot(
        val usageAccessGranted: Boolean,
        val appPackage: String,
        val appLabel: String,
        val category: String,
        val minutesInApp: Int,
        val screenOn: Boolean,
        val headphones: Boolean,
        val moving: Boolean,
        val relationshipScore: Double,
        val decision: Decision,
        val isPrivateApp: Boolean,
    )

    data class EventRow(
        val id: Long,
        val ts: Long,
        val kind: String,
        val packageName: String,
        val category: String,
        val score: Double,
        val text: String,
    )

    private val _observing = MutableStateFlow(false)
    val observing: StateFlow<Boolean> = _observing.asStateFlow()

    private val _snapshot = MutableStateFlow<LiveSnapshot?>(null)
    val snapshot: StateFlow<LiveSnapshot?> = _snapshot.asStateFlow()

    @Volatile
    private var job: Job? = null

    @Volatile
    private var trackedPackage: String = ""

    @Volatile
    private var trackedSinceMs: Long = 0L

    @Volatile
    private var lastAutoNudgeCallback: ((String) -> Unit)? = null

    fun start(
        context: Context,
        scope: CoroutineScope,
        onNudge: (String) -> Unit,
    ): Boolean {
        val app = context.applicationContext
        val prefs = Prefs(app)
        if (!prefs.presenceEnabled || !Signals.hasUsageAccess(app)) {
            stop()
            return false
        }
        lastAutoNudgeCallback = onNudge
        if (job?.isActive == true) {
            _observing.value = true
            return true
        }

        _observing.value = true
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val curPrefs = Prefs(app)
                if (!curPrefs.presenceEnabled || !Signals.hasUsageAccess(app)) {
                    break
                }
                if (SessionBus.state.value == SessionBus.State.Idle) {
                    runCatching {
                        Signals.armMotionDetector(app)
                        val snap = evaluateNow(app, recordEvent = true)
                        _snapshot.value = snap
                        if (snap.decision is Decision.Speak && !isSnoozedToday(curPrefs)) {
                            val nudgeText = buildDefaultNudgeText(snap)
                            if (curPrefs.presenceAutoSpeak) {
                                recordNudgeSent(app, snap, nudgeText)
                                postGentleNotification(app, nudgeText)
                                onNudge(buildNudgePrompt(snap, nudgeText))
                            }
                        }
                    }
                }
                delay(POLL_INTERVAL_MS)
            }
            _observing.value = false
        }
        return true
    }

    fun stop() {
        job?.cancel()
        job = null
        _observing.value = false
    }

    fun triggerManualNudge(context: Context, text: String) {
        val app = context.applicationContext
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        logEvent(
            context = app,
            kind = "NUDGE",
            packageName = "",
            category = "manual",
            score = 10.0,
            text = cleaned,
        )
        postGentleNotification(app, cleaned)
        lastAutoNudgeCallback?.invoke(
            "[Presence manual nudge] Speak this gentle one-sentence nudge naturally right now, without adding extra preaching: $cleaned",
        )
    }

    fun snoozeToday(context: Context) {
        val prefs = Prefs(context.applicationContext)
        prefs.presenceSnoozedDay = todayKey()
        runCatching {
            val nm = context.applicationContext.getSystemService(NotificationManager::class.java)
            nm?.cancel(NOTIFICATION_ID)
        }
    }

    fun evaluateNow(context: Context, recordEvent: Boolean = false): LiveSnapshot {
        val app = context.applicationContext
        val prefs = Prefs(app)
        val now = System.currentTimeMillis()
        val hasAccess = Signals.hasUsageAccess(app)
        val screenOn = Signals.isScreenOn(app)
        val headphones = Signals.hasHeadphones(app)
        val moving = Signals.isMoving(now)
        val relationship = MemoryStore.relationshipScore(app)

        if (!hasAccess) {
            return LiveSnapshot(
                usageAccessGranted = false,
                appPackage = "",
                appLabel = "Unavailable",
                category = AppCategories.UNKNOWN,
                minutesInApp = 0,
                screenOn = screenOn,
                headphones = headphones,
                moving = moving,
                relationshipScore = relationship,
                decision = Decision.Suppress("usage access not granted"),
                isPrivateApp = false,
            )
        }

        val pkg = Signals.foregroundApp(app, now).orEmpty()
        if (pkg.isNotEmpty() && pkg == trackedPackage) {
            if (trackedSinceMs == 0L) trackedSinceMs = now
        } else {
            trackedPackage = pkg
            trackedSinceMs = now
        }
        val minutesInApp = if (pkg.isEmpty() || trackedSinceMs == 0L) {
            0
        } else {
            ((now - trackedSinceMs) / 60_000L).toInt().coerceAtLeast(0)
        }

        val isPrivate = pkg.isNotEmpty() && AppCategories.isPrivate(app, pkg)
        if (isPrivate) {
            return LiveSnapshot(
                usageAccessGranted = true,
                appPackage = "",
                appLabel = "Private app",
                category = AppCategories.UNKNOWN,
                minutesInApp = 0,
                screenOn = screenOn,
                headphones = headphones,
                moving = moving,
                relationshipScore = relationship,
                decision = Decision.Suppress("private app"),
                isPrivateApp = true,
            )
        }

        val category = AppCategories.categoryFor(app, pkg)
        val localTime = LocalTime.now()
        val nowMinutes = localTime.hour * 60 + localTime.minute
        val nudgesLastHour = countNudgesSince(app, now - 3_600_000L)
        val nudgesToday = currentNudgesToday(prefs)
        val lastNudgeAgoMin = if (prefs.presenceLastNudgeAt == 0L) {
            999
        } else {
            ((now - prefs.presenceLastNudgeAt) / 60_000L).toInt().coerceAtLeast(0)
        }

        val decision = if (isSnoozedToday(prefs)) {
            Decision.Suppress("snoozed for today")
        } else {
            PresencePolicy.decide(
                PresenceContext(
                    nowMinutes = nowMinutes,
                    category = category,
                    appPackage = pkg,
                    screenOn = screenOn,
                    headphones = headphones,
                    moving = moving,
                    minutesInCurrentApp = minutesInApp,
                    nudgesLastHour = nudgesLastHour,
                    nudgesToday = nudgesToday,
                    lastNudgeMinutesAgo = lastNudgeAgoMin,
                    quietStart = prefs.presenceQuietStart,
                    quietEnd = prefs.presenceQuietEnd,
                    hasStudyGoal = MemoryStore.hasActiveStudyGoal(app),
                    enabled = prefs.presenceEnabled,
                    maxPerHour = prefs.presenceMaxPerHour,
                ),
                relationship = relationship,
            )
        }

        if (recordEvent && pkg.isNotEmpty()) {
            when (decision) {
                is Decision.Speak -> {
                    val kind = if (prefs.presenceAutoSpeak) "OBSERVE" else "OBSERVE"
                    logEvent(app, kind, pkg, category, decision.score, "would speak: ${decision.reason}")
                }
                is Decision.Suppress -> {
                    logEvent(app, "SUPPRESSED", pkg, category, decision.score, decision.reason)
                }
            }
        }

        return LiveSnapshot(
            usageAccessGranted = true,
            appPackage = pkg,
            appLabel = AppCategories.friendlyName(pkg),
            category = category,
            minutesInApp = minutesInApp,
            screenOn = screenOn,
            headphones = headphones,
            moving = moving,
            relationshipScore = relationship,
            decision = decision,
            isPrivateApp = false,
        )
    }

    fun recentEvents(context: Context, limit: Int = 15): List<EventRow> {
        val out = mutableListOf<EventRow>()
        val safeLimit = limit.coerceIn(1, 100)
        runCatching {
            IrisDb.get(context).readableDatabase.rawQuery(
                "SELECT id, ts, kind, package_name, category, score, text " +
                    "FROM presence_event ORDER BY ts DESC, id DESC LIMIT ?",
                arrayOf(safeLimit.toString()),
            ).use { c ->
                while (c.moveToNext()) {
                    out += EventRow(
                        id = c.getLong(0),
                        ts = c.getLong(1),
                        kind = c.getString(2) ?: "OBSERVE",
                        packageName = c.getString(3) ?: "",
                        category = c.getString(4) ?: "",
                        score = c.getDouble(5),
                        text = c.getString(6) ?: "",
                    )
                }
            }
        }
        return out
    }

    fun postGentleNotification(context: Context, text: String) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                app,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        runCatching {
            val nm = app.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "IRIS Gentle Nudges",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Optional gentle focus check-ins from IRIS Presence."
            }
            nm.createNotificationChannel(channel)

            val openIntent = Intent(app, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPending = PendingIntent.getActivity(
                app,
                4108,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val snoozeIntent = Intent(app, PresenceSnoozeReceiver::class.java).apply {
                action = ACTION_SNOOZE_TODAY
            }
            val snoozePending = PendingIntent.getBroadcast(
                app,
                4109,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val notification = NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_iris_foreground)
                .setContentTitle("IRIS")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .addAction(0, "Not now", snoozePending)
                .build()

            nm.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun recordNudgeSent(context: Context, snap: LiveSnapshot, nudgeText: String) {
        val prefs = Prefs(context)
        val today = todayKey()
        val countToday = if (prefs.presenceNudgesDay == today) prefs.presenceNudgesToday + 1 else 1
        prefs.presenceNudgesDay = today
        prefs.presenceNudgesToday = countToday
        prefs.presenceLastNudgeAt = System.currentTimeMillis()
        val score = (snap.decision as? Decision.Speak)?.score ?: 0.0
        logEvent(context, "NUDGE", snap.appPackage, snap.category, score, nudgeText)
    }

    private fun buildDefaultNudgeText(snap: LiveSnapshot): String =
        "Hey, it has been ${snap.minutesInApp.coerceAtLeast(1)} min on ${snap.appLabel} — want a quick break or keep going?"

    private fun buildNudgePrompt(snap: LiveSnapshot, fallbackText: String): String =
        "[Presence check-in] The user has been in ${snap.appLabel} (${snap.category}) for ${snap.minutesInApp} minutes. " +
            "Deliver one short, warm, non-shaming sentence offering a choice (like: \"$fallbackText\"). " +
            "Never lecture or judge."

    private fun countNudgesSince(context: Context, sinceMs: Long): Int = runCatching {
        IrisDb.get(context).readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM presence_event WHERE kind = 'NUDGE' AND ts >= ?",
            arrayOf(sinceMs.toString()),
        ).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }.getOrDefault(0)

    private fun currentNudgesToday(prefs: Prefs): Int =
        if (prefs.presenceNudgesDay == todayKey()) prefs.presenceNudgesToday else 0

    private fun isSnoozedToday(prefs: Prefs): Boolean =
        prefs.presenceSnoozedDay == todayKey()

    private fun todayKey(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    private fun logEvent(
        context: Context,
        kind: String,
        packageName: String,
        category: String,
        score: Double,
        text: String,
    ) {
        runCatching {
            val db = IrisDb.get(context).writableDatabase
            db.insert(
                "presence_event",
                null,
                ContentValues().apply {
                    put("ts", System.currentTimeMillis())
                    put("kind", kind)
                    put("package_name", packageName)
                    put("category", category)
                    put("score", score)
                    put("text", text.take(400))
                },
            )
            db.execSQL(
                "DELETE FROM presence_event WHERE id NOT IN " +
                    "(SELECT id FROM presence_event ORDER BY id DESC LIMIT $MAX_EVENTS_KEEP)",
            )
        }
    }
}

class PresenceSnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == PresenceObserver.ACTION_SNOOZE_TODAY) {
            PresenceObserver.snoozeToday(context)
        }
    }
}
