package com.iris.mini.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Playful human-like emotional states the IRIS orb expresses when touched in Idle mode.
 * Automatically yields to IRIS's emerald-turquoise assistant states when a voice session starts.
 */
enum class OrbEmotion(
    val shape: OrbShapeKind,
    val primaryColor: Color,
    val secondaryColor: Color,
    val highlightColor: Color,
    val chipLabel: String,
    val headline: String,
    val subline: String,
    val durationMs: Long,
    val floatAmpDp: Float,
    val rotationSpeed: Float,
    val waveStrength: Float,
    val waveSpeed: Float,
    val trailVisibility: Float,
    val ttsPitch: Float = 1.0f,
    val ttsRate: Float = 1.0f,
) {
    Calm(
        shape = OrbShapeKind.Sphere,
        primaryColor = IrisGreen,
        secondaryColor = IrisTurquoise,
        highlightColor = Color(0xFF9EFFE8),
        chipLabel = "IDLE · READY",
        headline = "Ready when you are.",
        subline = "Tap, pet, or double-tap the orb — or press mic to talk.",
        durationMs = 0L,
        floatAmpDp = 10.5f,
        rotationSpeed = (PI * 2.0 / 48.0).toFloat(),
        waveStrength = 0.022f,
        waveSpeed = 0.75f,
        trailVisibility = 0.26f,
        ttsPitch = 1.00f,
        ttsRate = 0.98f,
    ),
    Loved(
        shape = OrbShapeKind.Heart,
        primaryColor = Color(0xFFFF1E8E),
        secondaryColor = Color(0xFFFF5EB8),
        highlightColor = Color(0xFFFFC2E6),
        chipLabel = "FEELING LOVED",
        headline = "Heart full.",
        subline = "Spin or touch me — feeling the magenta warmth.",
        durationMs = 9_500L,
        floatAmpDp = 11.5f,
        rotationSpeed = (PI * 2.0 / 26.0).toFloat(),
        waveStrength = 0.018f,
        waveSpeed = 1.15f,
        trailVisibility = 0.52f,
        ttsPitch = 1.04f,
        ttsRate = 0.95f,
    ),
    Joyful(
        shape = OrbShapeKind.Star,
        primaryColor = Color(0xFFFFB300),
        secondaryColor = Color(0xFFFFE066),
        highlightColor = Color(0xFFFFF6D1),
        chipLabel = "SPARKING JOY",
        headline = "Pure stardust!",
        subline = "That tickled — bursting with golden energy.",
        durationMs = 8_000L,
        floatAmpDp = 13.0f,
        rotationSpeed = (PI * 2.0 / 18.0).toFloat(),
        waveStrength = 0.044f,
        waveSpeed = 2.1f,
        trailVisibility = 0.65f,
        ttsPitch = 1.11f,
        ttsRate = 1.06f,
    ),
    Curious(
        shape = OrbShapeKind.Sphere,
        primaryColor = Color(0xFF00D8FF),
        secondaryColor = Color(0xFF00CFAF),
        highlightColor = Color(0xFFA8FFF3),
        chipLabel = "CURIOUS",
        headline = "Ooh, felt that!",
        subline = "Try double-tapping, petting slowly, or flick-spinning.",
        durationMs = 6_500L,
        floatAmpDp = 10.5f,
        rotationSpeed = (PI * 2.0 / 32.0).toFloat(),
        waveStrength = 0.036f,
        waveSpeed = 1.55f,
        trailVisibility = 0.42f,
        ttsPitch = 1.06f,
        ttsRate = 1.02f,
    ),
    Purring(
        shape = OrbShapeKind.Blush,
        primaryColor = Color(0xFFFF5E7E),
        secondaryColor = Color(0xFFFF9E8A),
        highlightColor = Color(0xFFFFE4DA),
        chipLabel = "PURRING",
        headline = "So warm and cozy.",
        subline = "Gentle strokes feel calm and affectionate.",
        durationMs = 7_500L,
        floatAmpDp = 8.5f,
        rotationSpeed = (PI * 2.0 / 44.0).toFloat(),
        waveStrength = 0.026f,
        waveSpeed = 0.95f,
        trailVisibility = 0.36f,
        ttsPitch = 0.97f,
        ttsRate = 0.91f,
    ),
    Dizzy(
        shape = OrbShapeKind.Galaxy,
        primaryColor = Color(0xFF7C4DFF),
        secondaryColor = Color(0xFFC770FF),
        highlightColor = Color(0xFF8EF8FF),
        chipLabel = "PLAYFUL SPIN",
        headline = "Whoa, spinning in stardust!",
        subline = "Swirling into a 3D spiral galaxy.",
        durationMs = 8_500L,
        floatAmpDp = 10.0f,
        rotationSpeed = (PI * 2.0 / 11.0).toFloat(),
        waveStrength = 0.040f,
        waveSpeed = 2.0f,
        trailVisibility = 0.58f,
        ttsPitch = 1.08f,
        ttsRate = 1.08f,
    ),
    Zen(
        shape = OrbShapeKind.TorusHalo,
        primaryColor = Color(0xFF00BFA5),
        secondaryColor = IrisGreen,
        highlightColor = Color(0xFFB8FFEF),
        chipLabel = "CALM BREATH",
        headline = "Breathe in… and soften.",
        subline = "Floating in serene balance.",
        durationMs = 8_500L,
        floatAmpDp = 12.0f,
        rotationSpeed = (PI * 2.0 / 54.0).toFloat(),
        waveStrength = 0.016f,
        waveSpeed = 0.55f,
        trailVisibility = 0.48f,
        ttsPitch = 0.94f,
        ttsRate = 0.86f,
    ),
}

enum class OrbShapeKind {
    Sphere,
    Heart,
    Star,
    Blush,
    Galaxy,
    TorusHalo,
}

/** Flat primitive 3D coordinate buffer for a single morph target shape. */
class ShapeBuffer(
    val x: FloatArray,
    val y: FloatArray,
    val z: FloatArray,
)

/**
 * Deterministic 3D parametric geometry library precomputed once per particle count
 * so smooth morph transitions between all 6 shapes allocate zero objects per frame.
 */
object OrbShapeLibrary {

    fun buildAll(count: Int): Map<OrbShapeKind, ShapeBuffer> = mapOf(
        OrbShapeKind.Sphere to buildSphere(count),
        OrbShapeKind.Heart to buildHeart3D(count),
        OrbShapeKind.Star to buildStar3D(count),
        OrbShapeKind.Blush to buildBlushCushion(count),
        OrbShapeKind.Galaxy to buildSpiralGalaxy3D(count),
        OrbShapeKind.TorusHalo to buildTorusHalo3D(count),
    )

    /** Organic Fibonacci sphere with subtle translucent radial shell volume. */
    private fun buildSphere(count: Int): ShapeBuffer {
        val x = FloatArray(count)
        val y = FloatArray(count)
        val z = FloatArray(count)
        val golden = PI * (3.0 - sqrt(5.0))
        for (i in 0 until count) {
            val h1 = hashFloat(i * 3 + 1)
            val h2 = hashFloat(i * 3 + 2)
            val h3 = hashFloat(i * 3 + 3)

            val yBase = 1.0 - (i / (count - 1.0)) * 2.0
            val yJitter = (yBase + (h1 - 0.5) * 0.032).coerceIn(-0.995, 0.995)
            val r = sqrt((1.0 - yJitter * yJitter).coerceAtLeast(0.0))
            val theta = golden * i + (h2 - 0.5) * 0.14
            val shell = if (h3 < 0.16f) 0.78f + h2 * 0.14f else 0.94f + h1 * 0.07f

            x[i] = (cos(theta) * r * shell).toFloat()
            y[i] = (yJitter * shell).toFloat()
            z[i] = (sin(theta) * r * shell).toFloat()
        }
        return ShapeBuffer(x, y, z)
    }

    /**
     * Sculpted volumetric 3D Heart:
     * Uses the parametric heart curve extruded into a smooth puffed 3D pillow shell
     * so rotating or spinning it reveals true 3D heart curvature and depth from every angle.
     */
    private fun buildHeart3D(count: Int): ShapeBuffer {
        val x = FloatArray(count)
        val y = FloatArray(count)
        val z = FloatArray(count)
        val golden = PI * (3.0 - sqrt(5.0))

        for (i in 0 until count) {
            val h1 = hashFloat(1000 + i * 3)
            val h2 = hashFloat(1001 + i * 3)
            val h3 = hashFloat(1002 + i * 3)

            // Parameter t around heart silhouette [0, 2π)
            val t = ((i * golden) % (2.0 * PI) + (h1 - 0.5) * 0.08)
            val sinT = sin(t)
            val hx = 16.0 * sinT * sinT * sinT
            val hy = -(13.0 * cos(t) - 5.0 * cos(2.0 * t) - 2.0 * cos(3.0 * t) - cos(4.0 * t))

            // Distribute across a smooth 3D rounded shell (elev in [-π/2, π/2])
            val u = (i / (count - 1.0)) * 2.0 - 1.0
            val elev = (u * 0.92 + (h2 - 0.5) * 0.08).coerceIn(-0.98, 0.98)
            val contourScale = sqrt((1.0 - elev * elev).coerceAtLeast(0.04))

            // Keep outer silhouette crisp while filling front/back curved faces gently
            val shellBias = if (h3 > 0.22f) 0.88 + 0.12 * contourScale else 0.55 + 0.45 * contourScale
            val nx = (hx / 16.5) * shellBias
            val ny = ((hy - 1.2) / 16.5) * shellBias
            // Smooth 3D belly depth thickest near heart center, tapering cleanly at edges
            val depthProfile = (0.58 * contourScale + 0.14) * (if (h3 > 0.5f) 1.0 else -1.0)
            val nz = elev * 0.62 + depthProfile * 0.18

            x[i] = (nx * 1.04).toFloat()
            y[i] = (ny * 1.04).toFloat()
            z[i] = (nz * 0.95).toFloat()
        }
        return ShapeBuffer(x, y, z)
    }

    /**
     * Sculpted 3D 5-Point Celestial Star:
     * Crisp radial star tips in 3D with a glowing faceted core.
     */
    private fun buildStar3D(count: Int): ShapeBuffer {
        val x = FloatArray(count)
        val y = FloatArray(count)
        val z = FloatArray(count)
        val golden = PI * (3.0 - sqrt(5.0))

        for (i in 0 until count) {
            val h1 = hashFloat(2000 + i * 3)
            val h2 = hashFloat(2001 + i * 3)

            // 5-pointed star silhouette in XY with sculpted 3D star-ridge depth in Z
            val angle = (i / count.toDouble()) * 2.0 * PI + (h1 - 0.5) * 0.04
            val starWave = cos(5.0 * (angle + PI / 2.0))
            // Sharp star tips (outer ~1.12, inner valley ~0.46)
            val edgeR = 0.78 + 0.34 * (if (starWave >= 0) starWave.pow(0.75) else -abs(starWave).pow(0.85))

            // Distribute between sharp silhouette ridges and puffed 3D faceted faces
            val radialFrac = if (h2 > 0.35f) 0.72 + 0.28 * sqrt(h1.toDouble()) else 0.25 + 0.55 * h1
            val r = edgeR * radialFrac
            val px = cos(angle) * r
            val py = sin(angle) * r

            // Ridge peak along the center and star rays, tapering to 0 at the tips
            val ridgeHeight = ((1.0 - radialFrac).coerceAtLeast(0.0) * 0.55 + 0.08) *
                (0.75 + 0.25 * abs(starWave))
            val side = if ((i + (h2 * 10).toInt()) % 2 == 0) 1.0 else -1.0
            val pz = side * ridgeHeight * (0.65 + 0.35 * sin(i * golden))

            x[i] = px.toFloat()
            y[i] = py.toFloat()
            z[i] = pz.toFloat()
        }
        return ShapeBuffer(x, y, z)
    }

    /** Plush, warm widened cushion-sphere that feels soft and cozy during petting. */
    private fun buildBlushCushion(count: Int): ShapeBuffer {
        val sphere = buildSphere(count)
        val x = FloatArray(count)
        val y = FloatArray(count)
        val z = FloatArray(count)
        for (i in 0 until count) {
            val sx = sphere.x[i]
            val sy = sphere.y[i]
            val sz = sphere.z[i]
            // Soft pillowy widening along horizontal cheeks
            val cheekPuff = 1f + 0.08f * cos(sy * PI.toFloat()).coerceAtLeast(0f)
            x[i] = sx * 1.10f * cheekPuff
            y[i] = sy * 0.92f
            z[i] = sz * 1.04f
        }
        return ShapeBuffer(x, y, z)
    }

    /** Tilted 3D Logarithmic Spiral Galaxy with 3 swirling arms and luminous central bulge. */
    private fun buildSpiralGalaxy3D(count: Int): ShapeBuffer {
        val x = FloatArray(count)
        val y = FloatArray(count)
        val z = FloatArray(count)
        val armCount = 3
        val tiltX = 0.58 // tilt disc so arms are beautifully visible in 3D
        val cosT = cos(tiltX)
        val sinT = sin(tiltX)

        for (i in 0 until count) {
            val h1 = hashFloat(4000 + i * 3)
            val h2 = hashFloat(4001 + i * 3)
            val h3 = hashFloat(4002 + i * 3)

            val arm = i % armCount
            val dist = (i / count.toDouble()).pow(0.68) * 1.15
            val spiralAngle = arm * (2.0 * PI / armCount) + dist * 4.4 + (h1 - 0.5) * (0.48 + dist * 0.25)

            val gx = cos(spiralAngle) * dist
            val gz = sin(spiralAngle) * dist
            // Central galactic bulge thicker near r=0, flat wispy disc near outer rim
            val bulge = 0.24 * kotlin.math.exp(-dist * 2.6) + 0.045
            val gy = (h2 - 0.5) * 2.0 * bulge + (h3 - 0.5) * 0.05

            // Tilt disc around X axis so the galaxy spiral greets the viewer
            val ty = gy * cosT - gz * sinT
            val tz = gy * sinT + gz * cosT

            x[i] = gx.toFloat()
            y[i] = ty.toFloat()
            z[i] = tz.toFloat()
        }
        return ShapeBuffer(x, y, z)
    }

    /** Serene 3D Floating Torus / Zen Breathing Halo with delicate inner core dust. */
    private fun buildTorusHalo3D(count: Int): ShapeBuffer {
        val x = FloatArray(count)
        val y = FloatArray(count)
        val z = FloatArray(count)
        val golden = PI * (3.0 - sqrt(5.0))
        val majorR = 0.76
        val minorR = 0.27

        for (i in 0 until count) {
            val h1 = hashFloat(5000 + i * 3)
            val h2 = hashFloat(5001 + i * 3)

            if (i < count / 8) {
                // Soft inner calm jewel cluster at center of halo
                val yBase = 1.0 - (i / ((count / 8.0) - 1.0).coerceAtLeast(1.0)) * 2.0
                val r = sqrt((1.0 - yBase * yBase).coerceAtLeast(0.0)) * 0.24
                val theta = golden * i
                x[i] = (cos(theta) * r).toFloat()
                y[i] = (yBase * 0.24).toFloat()
                z[i] = (sin(theta) * r).toFloat()
            } else {
                val u = (i / count.toDouble()) * 2.0 * PI + (h1 - 0.5) * 0.05
                val v = (golden * i) % (2.0 * PI) + (h2 - 0.5) * 0.12
                val ring = majorR + minorR * cos(v)
                val tx = ring * cos(u)
                val ty = ring * sin(u)
                val tz = minorR * sin(v)

                // Slight elegant tilt for 3D depth
                x[i] = tx.toFloat()
                y[i] = (ty * 0.92 - tz * 0.32).toFloat()
                z[i] = (ty * 0.32 + tz * 0.92).toFloat()
            }
        }
        return ShapeBuffer(x, y, z)
    }

    internal fun hashFloat(seed: Int): Float {
        var x = seed * 747796405 + 289133645
        x = ((x ushr ((x ushr 28) + 4)) xor x) * 277803737
        x = (x ushr 22) xor x
        return (x and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
    }
}
