package com.iris.mini.voice

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.iris.mini.R
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * F12 — One-frame screen reading service (`foregroundServiceType="mediaProjection"`).
 *
 * Self-contained in a single file for clean Play review / optional removability:
 * - Strictly one screenshot per explicit user consent, then stops immediately.
 * - Visible ongoing notification: "IRIS is reading your screen".
 * - Auto-stops after 15 seconds if no frame arrives.
 * - Caps width to 1080 px and compresses to JPEG quality 80 before handing to [SessionBus.sendPhoto].
 */
class ScreenCaptureService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val captured = AtomicBoolean(false)

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null

    private val timeoutRunnable = Runnable {
        if (captured.compareAndSet(false, true)) {
            SessionBus.note("Screen capture timed out before a frame arrived.")
            teardownAndStop()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            teardownAndStop()
            return START_NOT_STICKY
        }

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        val prompt = intent.getStringExtra(EXTRA_PROMPT)?.takeIf { it.isNotBlank() }
            ?: DEFAULT_PROMPT

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            SessionBus.note("Screen sharing was cancelled.")
            stopSelf()
            return START_NOT_STICKY
        }

        startInForeground(buildNotification())
        captured.set(false)
        mainHandler.postDelayed(timeoutRunnable, AUTO_STOP_TIMEOUT_MS)

        val mgr = getSystemService(MediaProjectionManager::class.java)
        if (mgr == null) {
            SessionBus.note("Error: Screen capture is not supported on this device.")
            teardownAndStop()
            return START_NOT_STICKY
        }

        val mp = runCatching { mgr.getMediaProjection(resultCode, resultData) }.getOrNull()
        if (mp == null) {
            SessionBus.note("Error: Could not start screen projection.")
            teardownAndStop()
            return START_NOT_STICKY
        }
        projection = mp

        val thread = HandlerThread("IrisScreenCapture").apply { start() }
        captureThread = thread
        val bgHandler = Handler(thread.looper)

        mp.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    if (captured.compareAndSet(false, true)) {
                        teardownAndStop()
                    }
                }
            },
            bgHandler,
        )

        val metrics = DisplayMetrics()
        val wm = getSystemService(WindowManager::class.java)
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealMetrics(metrics)
        val rawWidth = metrics.widthPixels.coerceAtLeast(480)
        val rawHeight = metrics.heightPixels.coerceAtLeast(800)
        val density = metrics.densityDpi.coerceAtLeast(160)
        val (targetWidth, targetHeight) = computeScaledDimensions(rawWidth, rawHeight, MAX_WIDTH_PX)

        val reader = ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        reader.setOnImageAvailableListener({ r ->
            if (!captured.compareAndSet(false, true)) return@setOnImageAvailableListener
            mainHandler.removeCallbacks(timeoutRunnable)
            val jpeg = runCatching {
                r.acquireLatestImage()?.use { image ->
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * targetWidth
                    val paddedWidth = targetWidth + rowPadding / pixelStride

                    val rawBmp = Bitmap.createBitmap(paddedWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    rawBmp.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(rawBmp, 0, 0, targetWidth, targetHeight)
                    if (cropped !== rawBmp) rawBmp.recycle()

                    val out = ByteArrayOutputStream()
                    cropped.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    cropped.recycle()
                    out.toByteArray()
                }
            }.getOrNull()

            mainHandler.post {
                if (jpeg != null && hasJpegHeader(jpeg)) {
                    val sent = (SessionBus.sendPhoto?.invoke(jpeg, prompt) == true) ||
                        (SessionBus.sendOrbPhoto?.invoke(jpeg, prompt) == true)
                    if (!sent) {
                        SessionBus.note("Error: add a Gemini API key in Settings or start a session first.")
                    }
                } else {
                    SessionBus.note("Error: could not capture a screen frame.")
                }
                teardownAndStop()
            }
        }, bgHandler)

        virtualDisplay = runCatching {
            mp.createVirtualDisplay(
                "IrisOneFrame",
                targetWidth,
                targetHeight,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                bgHandler,
            )
        }.getOrNull()

        if (virtualDisplay == null) {
            SessionBus.note("Error: could not attach virtual display for screen reading.")
            teardownAndStop()
        }

        return START_NOT_STICKY
    }

    private fun startInForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Screen reading", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown briefly while IRIS reads a single screenshot"
                    setShowBadge(false)
                },
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_iris_foreground)
            .setContentTitle("IRIS is reading your screen")
            .setContentText("Capturing one screenshot, then stopping immediately")
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun teardownAndStop() {
        mainHandler.removeCallbacks(timeoutRunnable)
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.stop() }
        projection = null
        runCatching { captureThread?.quitSafely() }
        captureThread = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        teardownAndStop()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CAPTURE = "com.iris.mini.SCREEN_CAPTURE"
        const val ACTION_STOP = "com.iris.mini.SCREEN_STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_PROMPT = "prompt"
        const val DEFAULT_PROMPT = "What is on my screen?"

        internal const val MAX_WIDTH_PX = 1080
        internal const val JPEG_QUALITY = 80
        private const val AUTO_STOP_TIMEOUT_MS = 15_000L
        private const val CHANNEL_ID = "iris_screen_capture"
        private const val NOTIFICATION_ID = 44

        /** Scales width/height proportionally so width never exceeds [maxWidth]. */
        fun computeScaledDimensions(width: Int, height: Int, maxWidth: Int = MAX_WIDTH_PX): Pair<Int, Int> {
            val safeW = width.coerceAtLeast(1)
            val safeH = height.coerceAtLeast(1)
            if (safeW <= maxWidth) return safeW to safeH
            val scale = maxWidth.toDouble() / safeW.toDouble()
            return maxWidth to (safeH * scale).toInt().coerceAtLeast(1)
        }

        /** Checks the standard JPEG SOI marker (`0xFF 0xD8 0xFF`). */
        fun hasJpegHeader(bytes: ByteArray): Boolean =
            bytes.size >= 3 &&
                (bytes[0].toInt() and 0xFF) == 0xFF &&
                (bytes[1].toInt() and 0xFF) == 0xD8 &&
                (bytes[2].toInt() and 0xFF) == 0xFF

        /** Best-effort check to avoid capturing windows flagged `FLAG_SECURE`. */
        fun isSecureWindow(windowFlags: Int): Boolean =
            (windowFlags and WindowManager.LayoutParams.FLAG_SECURE) != 0

        fun startOneShot(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            prompt: String = DEFAULT_PROMPT,
        ) {
            val intent = Intent(context, ScreenCaptureService::class.java)
                .setAction(ACTION_CAPTURE)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, resultData)
                .putExtra(EXTRA_PROMPT, prompt)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
