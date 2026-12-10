package com.iris.mini.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.iris.mini.R
import com.iris.mini.data.Prefs
import java.util.Locale

/**
 * F9 — Opt-in offline wake-word foreground service ("Hey IRIS").
 *
 * Strictly bounded by Play Policy & battery guardrails:
 * - Off by default; never auto-enabled.
 * - Permanent notification: "Wake word listening — tap to turn off".
 * - Auto-stops after 30 minutes without a match.
 * - Stops on `ACTION_POWER_DISCONNECTED` when `Prefs.wakeWordChargingOnly` is true (default true).
 * - Stops immediately when a full [VoiceSessionService] starts.
 */
class WakeWordService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var running = false
    private var lastMatchAtMs = 0L
    private var powerReceiverRegistered = false

    private val idleTimeoutRunnable = Runnable {
        SessionBus.note("Wake word paused automatically after 30 minutes idle.")
        shutdownAndDisable(disablePref = false)
    }

    private val restartCycleRunnable = Runnable {
        if (running) startRecognitionCycle()
    }

    private val powerDisconnectedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_POWER_DISCONNECTED && Prefs(this@WakeWordService).wakeWordChargingOnly) {
                SessionBus.note("Wake word stopped because charger was unplugged.")
                shutdownAndDisable(disablePref = false)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdownAndDisable(disablePref = false)
                return START_NOT_STICKY
            }
            ACTION_DISABLE -> {
                shutdownAndDisable(disablePref = true)
                return START_NOT_STICKY
            }
        }

        if (running) return START_NOT_STICKY

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            SessionBus.note("Microphone permission is needed for wake word.")
            Prefs(this).wakeWordEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            SessionBus.note(OFFLINE_PACK_ERROR)
            Prefs(this).wakeWordEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }

        startInForeground(buildNotification())
        running = true
        SessionBus.wakeWordActive.value = true

        if (!powerReceiverRegistered) {
            val filter = IntentFilter(Intent.ACTION_POWER_DISCONNECTED)
            ContextCompat.registerReceiver(
                this,
                powerDisconnectedReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            powerReceiverRegistered = true
        }

        resetIdleTimeout()
        startRecognitionCycle()
        return START_NOT_STICKY
    }

    private fun startRecognitionCycle() {
        if (!running) return
        if (SessionBus.state.value == SessionBus.State.Live || SessionBus.state.value == SessionBus.State.Connecting) {
            shutdownAndDisable(disablePref = false)
            return
        }

        val engine = recognizer ?: runCatching { SpeechRecognizer.createSpeechRecognizer(this) }.getOrNull()
        if (engine == null) {
            SessionBus.note(OFFLINE_PACK_ERROR)
            shutdownAndDisable(disablePref = true)
            return
        }
        recognizer = engine

        engine.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(partialResults: Bundle?) {
                checkCandidates(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
            }

            override fun onResults(results: Bundle?) {
                val matched = checkCandidates(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                if (!matched && running) scheduleNextCycle(350L)
            }

            override fun onError(error: Int) {
                if (!running) return
                when (error) {
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                        SessionBus.note(OFFLINE_PACK_ERROR)
                        shutdownAndDisable(disablePref = true)
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        SessionBus.note("Microphone permission is missing for wake word.")
                        shutdownAndDisable(disablePref = true)
                    }
                    else -> scheduleNextCycle(600L)
                }
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val langTag = Prefs.offlineLanguageTag(Prefs(this).voiceLanguage)
        val listenIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)

        runCatching { engine.startListening(listenIntent) }
            .onFailure { scheduleNextCycle(1000L) }
    }

    private fun checkCandidates(candidates: List<String>?): Boolean {
        if (!running || candidates.isNullOrEmpty()) return false
        val hit = candidates.any { matchesWakeWord(it) }
        if (!hit) return false

        val now = System.currentTimeMillis()
        if (!canTriggerAfterCooldown(lastMatchAtMs, now)) return false
        lastMatchAtMs = now

        SessionBus.note("Wake word detected — starting IRIS.")
        shutdownAndDisable(disablePref = false)
        if (!VoiceSessionService.start(applicationContext)) {
            SessionBus.note("Open IRIS to finish starting voice after wake word.")
        }
        return true
    }

    private fun scheduleNextCycle(delayMs: Long) {
        mainHandler.removeCallbacks(restartCycleRunnable)
        mainHandler.postDelayed(restartCycleRunnable, delayMs)
    }

    private fun resetIdleTimeout() {
        mainHandler.removeCallbacks(idleTimeoutRunnable)
        mainHandler.postDelayed(idleTimeoutRunnable, IDLE_TIMEOUT_MS)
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

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Wake word", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while IRIS listens offline for 'Hey IRIS'"
                    setShowBadge(false)
                },
            )
        }
        val turnOff = PendingIntent.getService(
            this,
            2,
            Intent(this, WakeWordService::class.java).setAction(ACTION_DISABLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_iris_foreground)
            .setContentTitle("Wake word listening — tap to turn off")
            .setContentText("Say \"Hey IRIS\" to start a voice session")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(turnOff)
            .addAction(0, "Turn off", turnOff)
            .build()
    }

    private fun shutdownAndDisable(disablePref: Boolean) {
        running = false
        SessionBus.wakeWordActive.value = false
        if (disablePref) {
            Prefs(this).wakeWordEnabled = false
        }
        mainHandler.removeCallbacks(restartCycleRunnable)
        mainHandler.removeCallbacks(idleTimeoutRunnable)
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        if (powerReceiverRegistered) {
            runCatching { unregisterReceiver(powerDisconnectedReceiver) }
            powerReceiverRegistered = false
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        SessionBus.wakeWordActive.value = false
        mainHandler.removeCallbacks(restartCycleRunnable)
        mainHandler.removeCallbacks(idleTimeoutRunnable)
        runCatching { recognizer?.destroy() }
        recognizer = null
        if (powerReceiverRegistered) {
            runCatching { unregisterReceiver(powerDisconnectedReceiver) }
            powerReceiverRegistered = false
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.iris.mini.WAKE_START"
        const val ACTION_STOP = "com.iris.mini.WAKE_STOP"
        const val ACTION_DISABLE = "com.iris.mini.WAKE_DISABLE"

        const val OFFLINE_PACK_ERROR =
            "Wake word needs the offline speech pack — install it in Android settings"

        internal const val COOLDOWN_MS = 3_000L
        private const val IDLE_TIMEOUT_MS = 30L * 60L * 1000L
        private const val CHANNEL_ID = "iris_wake_word"
        private const val NOTIFICATION_ID = 43

        private val WAKE_WORD_REGEX = Regex("""\b(?:(?:hey|hi|hello)\s+)?iris\b""")

        /**
         * Normalises to lowercase and matches standalone `"iris"`, `"hey iris"`, `"hi iris"`,
         * or `"hello iris"` while rejecting words like `"irish"`.
         */
        fun matchesWakeWord(raw: String): Boolean {
            val normalized = raw.trim().lowercase(Locale.ROOT)
            if (normalized.isEmpty()) return false
            return WAKE_WORD_REGEX.containsMatchIn(normalized)
        }

        /** Enforces the 3-second cooldown so wake-word audio cannot re-trigger itself. */
        fun canTriggerAfterCooldown(lastTriggerMs: Long, nowMs: Long, cooldownMs: Long = COOLDOWN_MS): Boolean {
            if (lastTriggerMs <= 0L) return true
            return (nowMs - lastTriggerMs) >= cooldownMs
        }

        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WakeWordService::class.java)
            if (SessionBus.wakeWordActive.value) {
                runCatching { context.startService(intent.setAction(ACTION_STOP)) }
            } else {
                runCatching { context.stopService(intent) }
            }
        }
    }
}
