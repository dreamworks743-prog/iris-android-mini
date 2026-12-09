package com.iris.mini.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Compose port of client/utils/AICore.tsx: a rotating sphere of points whose radius
 * breathes with the model's audio. Driven by real amplitude instead of a boolean
 * "is speaking" flag, which is the one place the phone build beats the desktop.
 */
@Composable
fun IrisSphere(
    amplitude: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val points = remember { fibonacciSphere(POINT_COUNT) }
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var previous = 0L
        while (true) {
            withFrameNanos { now ->
                if (previous != 0L) {
                    phase += (now - previous) / 1_000_000_000f
                }
                previous = now
            }
        }
    }

    val level by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 110),
        label = "amplitude",
    )

    Canvas(modifier = modifier) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val baseRadius = min(size.width, size.height) * 0.44f
        val breath = 1f + level * 0.42f

        val yaw = phase * 0.35f
        val pitch = 0.32f + sin(phase * 0.21f) * 0.12f
        val cosYaw = cos(yaw)
        val sinYaw = sin(yaw)
        val cosPitch = cos(pitch)
        val sinPitch = sin(pitch)

        val dotRadius = 1.7f * (size.width / 360f)
        val dim = if (active) 1f else 0.45f

        var i = 0
        while (i < points.size) {
            val x0 = points[i]
            val y0 = points[i + 1]
            val z0 = points[i + 2]

            val x1 = x0 * cosYaw + z0 * sinYaw
            val z1 = -x0 * sinYaw + z0 * cosYaw
            val y2 = y0 * cosPitch - z1 * sinPitch
            val z2 = y0 * sinPitch + z1 * cosPitch

            val perspective = 2.6f / (2.6f + z2)
            val px = centerX + x1 * baseRadius * perspective * breath
            val py = centerY + y2 * baseRadius * perspective * breath
            val alpha = ((perspective - 0.5f) / 1.0f).coerceIn(0.12f, 1f)

            drawCircle(
                color = IrisGreen.copy(alpha = alpha * dim),
                radius = dotRadius * perspective,
                center = Offset(px, py),
            )
            i += 3
        }

        drawCircle(
            color = IrisGreenDeep.copy(alpha = 0.55f + level * 0.35f),
            radius = baseRadius * 0.34f * breath,
            center = Offset(centerX, centerY),
        )
    }
}

private const val POINT_COUNT = 900

/** Evenly distributed points on a unit sphere (Fibonacci lattice). */
private fun fibonacciSphere(count: Int): FloatArray {
    val out = FloatArray(count * 3)
    val golden = Math.PI * (3.0 - sqrt(5.0))
    for (i in 0 until count) {
        val y = 1.0 - (i / (count - 1.0)) * 2.0
        val r = sqrt((1.0 - y * y).coerceAtLeast(0.0))
        val theta = golden * i
        out[i * 3] = (cos(theta) * r).toFloat()
        out[i * 3 + 1] = y.toFloat()
        out[i * 3 + 2] = (sin(theta) * r).toFloat()
    }
    return out
}
