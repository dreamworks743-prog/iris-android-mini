package com.iris.mini.tools

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.iris.mini.data.Prefs
import java.util.Locale

/**
 * F2 — OEM battery optimisation onboarding.
 *
 * Opens the device's battery optimisation / OEM autostart settings screen without ever
 * requesting the restricted `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` Play permission.
 */
object BatteryGuide {

    const val ONBOARDING_COPY =
        "Your phone may pause IRIS in the background. Tap here to allow it to keep listening — takes 10 seconds."

    private val AGGRESSIVE_OEMS = setOf(
        "xiaomi",
        "redmi",
        "poco",
        "realme",
        "oppo",
        "vivo",
        "iqoo",
        "oneplus",
        "samsung",
    )

    fun isAggressiveOem(manufacturer: String = Build.MANUFACTURER.orEmpty()): Boolean {
        val norm = manufacturer.trim().lowercase(Locale.ROOT)
        return AGGRESSIVE_OEMS.any { oem -> norm == oem || norm.contains(oem) }
    }

    fun oemName(manufacturer: String = Build.MANUFACTURER.orEmpty()): String {
        val clean = manufacturer.trim()
        if (clean.isEmpty()) return "Your phone"
        return clean.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(PowerManager::class.java) ?: return@runCatching false
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    fun showFirstRunCard(
        context: Context,
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
    ): Boolean {
        val prefs = Prefs(context)
        if (prefs.batteryGuideDone) return false
        if (isIgnoringBatteryOptimizations(context)) return false
        return isAggressiveOem(manufacturer)
    }

    /**
     * Tries universal battery-optimisation settings, then known OEM autostart screens, and
     * finally the app's own details page. Never requests restricted permissions.
     */
    fun openBatterySettings(context: Context): ToolResult {
        val candidates = listOf(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent().setComponent(
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity",
                ),
            ),
            Intent().setComponent(
                ComponentName(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                ),
            ),
            Intent().setComponent(
                ComponentName(
                    "com.vivo.permissionmanager",
                    "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                ),
            ),
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ),
        )

        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return ToolResult(
                    ok = true,
                    text = "Opened battery settings — set IRIS to Unrestricted so it keeps listening.",
                )
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
        return ToolResult(false, "Error: Could not open battery settings on this phone.")
    }
}
