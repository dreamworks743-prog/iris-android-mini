package com.iris.mini.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

/**
 * Hardware-adaptive tactile haptic engine for IRIS's Living Particle Orb.
 *
 * Delivers distinct physical sensations (lub-dub heartbeat, velvety purring strokes,
 * water-drop tap ticks, starburst pop cascades, spin flutter, and calm breathing swells)
 * using Android's VibrationEffect waveforms while gracefully falling back on devices
 * without amplitude control and staying quiet when reduced-motion is enabled.
 */
class OrbHaptics(context: Context) {

    private val appContext = context.applicationContext
    private val vibrator: Vibrator? = resolveVibrator(appContext)
    private var lastPurrMs: Long = 0L
    private var lastSpinMs: Long = 0L

    fun playTapTick() {
        playWaveform(
            timings = longArrayOf(0, 14),
            amplitudes = intArrayOf(0, 130),
        )
    }

    /** Signature lub-dub heartbeat sensation synchronized with the Magenta-Pink 3D Heart. */
    fun playHeartbeat() {
        playWaveform(
            timings = longArrayOf(0, 36, 92, 52),
            amplitudes = intArrayOf(0, 165, 0, 225),
        )
    }

    /** Throttled low-amplitude velvety purr while gently petting the orb. */
    fun playPurrStroke() {
        val now = System.currentTimeMillis()
        if (now - lastPurrMs < 140L) return
        lastPurrMs = now
        playWaveform(
            timings = longArrayOf(0, 22, 16, 22),
            amplitudes = intArrayOf(0, 48, 0, 66),
        )
    }

    /** Upbeat 3-beat celebratory pop cascade for rapid poke / Golden Star joy. */
    fun playJoyPop() {
        playWaveform(
            timings = longArrayOf(0, 16, 38, 22, 38, 28),
            amplitudes = intArrayOf(0, 115, 0, 170, 0, 225),
        )
    }

    /** Smooth fluttering sweep when flick-spinning into the Violet Spiral Galaxy. */
    fun playSpinWhoosh() {
        val now = System.currentTimeMillis()
        if (now - lastSpinMs < 220L) return
        lastSpinMs = now
        playWaveform(
            timings = longArrayOf(0, 14, 20, 18, 20, 15),
            amplitudes = intArrayOf(0, 74, 0, 136, 0, 84),
        )
    }

    /** Slow warm breathing swell on long-press Zen halo hold. */
    fun playZenBreath() {
        playWaveform(
            timings = longArrayOf(0, 55, 36, 80),
            amplitudes = intArrayOf(0, 46, 0, 88),
        )
    }

    /** Crisp crystalline wall impact followed by cascading micro-shard scatter ticks. */
    fun playCrystalShatter() {
        playWaveform(
            timings = longArrayOf(0, 32, 22, 18, 28, 14, 34, 10),
            amplitudes = intArrayOf(0, 235, 0, 150, 0, 96, 0, 58),
        )
    }

    /** Warm rising magnetic pull ending in a clean crystal lock-in tick as the orb reforms. */
    fun playCrystalReform() {
        playWaveform(
            timings = longArrayOf(0, 28, 30, 38, 22, 24),
            amplitudes = intArrayOf(0, 62, 0, 118, 0, 195),
        )
    }

    fun cancel() {
        runCatching { vibrator?.cancel() }
    }

    private fun playWaveform(timings: LongArray, amplitudes: IntArray) {
        val v = vibrator ?: return
        if (!v.hasVibrator() || isReducedMotion(appContext)) return

        runCatching {
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            } else {
                // Fallback for devices without variable amplitude motors
                val fallback = LongArray(timings.size) { idx ->
                    if (idx % 2 == 1) timings[idx].coerceAtMost(30L) else timings[idx]
                }
                VibrationEffect.createWaveform(fallback, -1)
            }
            v.vibrate(effect)
        }
    }

    companion object {
        @Suppress("DEPRECATION")
        private fun resolveVibrator(context: Context): Vibrator? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(VibratorManager::class.java)
                manager?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()

        private fun isReducedMotion(context: Context): Boolean = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}
