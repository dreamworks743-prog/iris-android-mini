package com.iris.mini.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.iris.mini.MainActivity
import com.iris.mini.R
import com.iris.mini.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Owns the voice session so it survives the screen being off or the app being backgrounded.
 *
 * Android 14+ requires the microphone foreground-service type, and the service may only be
 * started while the app is in the foreground — which is why the UI starts it on a tap.
 */
class VoiceSessionService : Service() {

    private var session: VoiceSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdown()
                return START_NOT_STICKY
            }
        }

        startSession()
        return START_NOT_STICKY
    }

    private fun startSession() {
        if (session != null) return

        // Stop wake-word recognition only when active so we never boot WakeWordService needlessly.
        if (SessionBus.wakeWordActive.value) {
            WakeWordService.stop(this)
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            SessionBus.set(SessionBus.State.Error, "Microphone permission is required to talk.")
            stopSelf()
            return
        }

        startInForeground(buildNotification("Starting…"))

        val prefs = Prefs(this)
        if (!prefs.hasCredentials()) {
            SessionBus.set(
                SessionBus.State.Error,
                "No API key and no server URL. Open Settings and fill in one of them.",
            )
            stopSelf()
            return
        }

        session = VoiceSession(
            context = applicationContext,
            prefs = prefs,
            scope = scope,
            onFatalClose = {
                scope.launch {
                    shutdown(resetStatus = false)
                }
            },
        ).also { it.start() }
    }

    private fun startInForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(text: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Voice session", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while IRIS is listening"
                    setShowBadge(false)
                },
            )
        }

        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, VoiceSessionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_iris_foreground)
            .setContentTitle("IRIS is listening")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .build()
    }

    private fun shutdown(resetStatus: Boolean = true) {
        val current = session
        session = null
        if (resetStatus) {
            current?.stop()
            SessionBus.set(SessionBus.State.Idle, "Ready", SessionBus.Activity.Idle)
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        session?.stop()
        session = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.iris.mini.START"
        const val ACTION_STOP = "com.iris.mini.STOP"

        private const val CHANNEL_ID = "iris_session"
        private const val NOTIFICATION_ID = 42

        fun start(context: Context): Boolean {
            val intent = Intent(context, VoiceSessionService::class.java).setAction(ACTION_START)
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrElse { err ->
                SessionBus.set(
                    SessionBus.State.Error,
                    "Open IRIS to start the microphone (${err.javaClass.simpleName}).",
                    SessionBus.Activity.Error,
                )
                false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, VoiceSessionService::class.java)
            runCatching {
                context.startService(intent.setAction(ACTION_STOP))
            }.onFailure {
                // Safe fallback on Android 12+ when invoked while backgrounded (e.g. widget/tile)
                runCatching { context.stopService(intent) }
                SessionBus.set(SessionBus.State.Idle, "Ready", SessionBus.Activity.Idle)
            }
        }
    }
}
