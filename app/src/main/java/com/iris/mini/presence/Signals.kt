package com.iris.mini.presence

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings

/**
 * Feature B3 — On-device presence signals via Android UsageStatsManager, AppOpsManager,
 * PowerManager, AudioManager, and SensorManager (TYPE_SIGNIFICANT_MOTION).
 *
 * Never uses ActivityManager.getRunningTasks() or any camera/cloud API.
 */
object Signals {

    private const val RECENT_WINDOW_MS = 5L * 60L * 1000L
    private const val MOTION_RECENCY_MS = 3L * 60L * 1000L

    @Volatile
    private var lastMotionMs: Long = 0L

    @Volatile
    private var motionArmed: Boolean = false

    fun hasUsageAccess(context: Context): Boolean = runCatching {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun openUsageAccessSettings(context: Context): Boolean = runCatching {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    /** Picks the foreground package with max lastTimeUsed within the last 5 minutes. */
    fun foregroundApp(context: Context, nowMs: Long = System.currentTimeMillis()): String? {
        if (!hasUsageAccess(context)) return null
        return runCatching {
            val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                nowMs - RECENT_WINDOW_MS,
                nowMs,
            ) ?: return null
            stats
                .filter { it.lastTimeUsed >= nowMs - RECENT_WINDOW_MS && !it.packageName.isNullOrBlank() }
                .maxByOrNull { it.lastTimeUsed }
                ?.packageName
        }.getOrNull()
    }

    fun isScreenOn(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(PowerManager::class.java) ?: return true
        pm.isInteractive
    }.getOrDefault(true)

    fun hasHeadphones(context: Context): Boolean = runCatching {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
            when (dev.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET || dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
            }
        }
    }.getOrDefault(false)

    fun armMotionDetector(context: Context) {
        if (motionArmed) return
        val sm = runCatching { context.getSystemService(SensorManager::class.java) }.getOrNull() ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION) ?: return
        motionArmed = true
        val appContext = context.applicationContext
        val listener = object : TriggerEventListener() {
            override fun onTrigger(event: TriggerEvent?) {
                lastMotionMs = System.currentTimeMillis()
                motionArmed = false
                // Re-arm lazily on next poll while observing
            }
        }
        val ok = runCatching { sm.requestTriggerSensor(listener, sensor) }.getOrDefault(false)
        if (!ok) {
            motionArmed = false
        }
        // Keep appContext referenced cleanly only inside request
        @Suppress("UNUSED_EXPRESSION")
        appContext
    }

    fun isMoving(nowMs: Long = System.currentTimeMillis()): Boolean =
        lastMotionMs > 0L && (nowMs - lastMotionMs) <= MOTION_RECENCY_MS
}
