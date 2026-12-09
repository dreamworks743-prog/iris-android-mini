package com.iris.mini.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.iris.mini.voice.SessionBus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val CRYSTAL_TWO_PI = (PI * 2.0).toFloat()

/** Lifecycle phase for the full-screen orb fling, wall impact, random crystal scatter & magnetic reform. */
enum class OrbFlingPhase {
    Intact,
    Dragging,
    Returning,
    Flying,
    Shattered,
    Reassembling,
}

/** Visual density tier balancing luminous cut gems, secondary micro-crystals, and fine depth dust. */
enum class CrystalTier {
    HeroGem,
    MicroDiamond,
    DepthDust,
}

/** Polygon facet silhouette for high-graphics crystals. */
enum class CrystalFacetKind {
    CutDiamond,
    HexPrism,
    CrystalShard,
}

/**
 * Per-crystal optical & geometric attributes precomputed once per particle count.
 * Carefully balanced (~38% faceted Hero Gems, ~34% Micro-Diamonds, ~28% Fine Depth Dust)
 * so the orb is unmistakably full of sparkling crystals without looking overcrowded.
 */
class CrystalMeta(
    val count: Int,
    val lon: FloatArray,
    val baseSize: FloatArray,
    val baseAlpha: FloatArray,
    val phase: FloatArray,
    val colorMix: FloatArray,
    val twinkleWeight: FloatArray,
    val tier: Array<CrystalTier>,
    val facetKind: Array<CrystalFacetKind>,
    val baseFacetAngle: FloatArray,
    val aspectRatio: FloatArray,
    val glintWeight: FloatArray,
) {
    companion object {
        fun create(count: Int): CrystalMeta {
            val lon = FloatArray(count)
            val baseSize = FloatArray(count)
            val baseAlpha = FloatArray(count)
            val phase = FloatArray(count)
            val colorMix = FloatArray(count)
            val twinkleWeight = FloatArray(count)
            val tier = Array(count) { CrystalTier.DepthDust }
            val facetKind = Array(count) { CrystalFacetKind.CutDiamond }
            val baseFacetAngle = FloatArray(count)
            val aspectRatio = FloatArray(count)
            val glintWeight = FloatArray(count)
            val golden = PI * (3.0 - sqrt(5.0))

            for (i in 0 until count) {
                val h1 = OrbShapeLibrary.hashFloat(i * 5 + 1)
                val h2 = OrbShapeLibrary.hashFloat(i * 5 + 2)
                val h3 = OrbShapeLibrary.hashFloat(i * 5 + 3)
                val h4 = OrbShapeLibrary.hashFloat(i * 5 + 4)
                val h5 = OrbShapeLibrary.hashFloat(i * 5 + 5)

                val theta = golden * i + (h2 - 0.5) * 0.14
                lon[i] = atan2(sin(theta), cos(theta)).toFloat()

                val chosenTier = when {
                    h3 > 0.62f -> CrystalTier.HeroGem        // ~38% high-graphics faceted gems
                    h3 > 0.28f -> CrystalTier.MicroDiamond   // ~34% crisp micro-crystals
                    else -> CrystalTier.DepthDust            // ~28% fine luminous dust
                }
                tier[i] = chosenTier

                val chosenFacet = when {
                    h4 < 0.48f -> CrystalFacetKind.CutDiamond
                    h4 < 0.78f -> CrystalFacetKind.HexPrism
                    else -> CrystalFacetKind.CrystalShard
                }
                facetKind[i] = chosenFacet

                baseSize[i] = when (chosenTier) {
                    CrystalTier.HeroGem -> if (h5 > 0.76f) {
                        4.2f + h1 * 1.9f // centerpiece radiant crystal prisms
                    } else {
                        2.85f + h1 * 1.35f
                    }
                    CrystalTier.MicroDiamond -> 1.85f + h1 * 0.95f
                    CrystalTier.DepthDust -> 0.92f + h1 * 0.52f
                }

                baseAlpha[i] = when (chosenTier) {
                    CrystalTier.HeroGem -> 0.84f + h2 * 0.16f
                    CrystalTier.MicroDiamond -> 0.66f + h2 * 0.28f
                    CrystalTier.DepthDust -> 0.42f + h2 * 0.34f
                }

                phase[i] = h1 * CRYSTAL_TWO_PI
                colorMix[i] = h2
                twinkleWeight[i] = if (chosenTier == CrystalTier.HeroGem || h5 > 0.70f) 1f else 0f
                baseFacetAngle[i] = (h4 - 0.5f) * CRYSTAL_TWO_PI
                aspectRatio[i] = when (chosenFacet) {
                    CrystalFacetKind.CutDiamond -> 0.62f + h5 * 0.18f
                    CrystalFacetKind.HexPrism -> 0.74f + h5 * 0.14f
                    CrystalFacetKind.CrystalShard -> 0.38f + h5 * 0.16f
                }
                glintWeight[i] = if (chosenTier == CrystalTier.HeroGem && h5 > 0.72f) {
                    0.75f + h1 * 0.25f
                } else {
                    0f
                }
            }
            return CrystalMeta(
                count = count,
                lon = lon,
                baseSize = baseSize,
                baseAlpha = baseAlpha,
                phase = phase,
                colorMix = colorMix,
                twinkleWeight = twinkleWeight,
                tier = tier,
                facetKind = facetKind,
                baseFacetAngle = baseFacetAngle,
                aspectRatio = aspectRatio,
                glintWeight = glintWeight,
            )
        }
    }
}

/** Pre-unpacked 0..255 RGB channels for zero-allocation color interpolation. */
class OrbPaletteTarget(
    val pR: Float, val pG: Float, val pB: Float,
    val sR: Float, val sG: Float, val sB: Float,
    val hR: Float, val hG: Float, val hB: Float,
) {
    companion object {
        fun resolve(activity: SessionBus.Activity, emotion: OrbEmotion): OrbPaletteTarget {
            val useEmotionPalette = emotion != OrbEmotion.Calm &&
                activity != SessionBus.Activity.Error &&
                activity != SessionBus.Activity.Connecting
            val primary = when {
                useEmotionPalette -> emotion.primaryColor
                activity == SessionBus.Activity.Idle -> emotion.primaryColor
                activity == SessionBus.Activity.Connecting -> lerp(IrisGreen, IrisAmber, 0.36f)
                activity == SessionBus.Activity.Error -> lerp(IrisGreen, IrisError, 0.58f)
                else -> IrisGreen
            }
            val secondary = when {
                useEmotionPalette -> emotion.secondaryColor
                activity == SessionBus.Activity.Idle -> emotion.secondaryColor
                activity == SessionBus.Activity.Connecting -> IrisAmber
                activity == SessionBus.Activity.Error -> IrisError
                else -> IrisTurquoise
            }
            val highlight = when {
                useEmotionPalette -> emotion.highlightColor
                activity == SessionBus.Activity.Idle -> emotion.highlightColor
                activity == SessionBus.Activity.Connecting -> Color(0xFFFFE0A3)
                activity == SessionBus.Activity.Error -> Color(0xFFFFB4A8)
                else -> Color(0xFF9EFFE8)
            }
            return OrbPaletteTarget(
                primary.red * 255f, primary.green * 255f, primary.blue * 255f,
                secondary.red * 255f, secondary.green * 255f, secondary.blue * 255f,
                highlight.red * 255f, highlight.green * 255f, highlight.blue * 255f,
            )
        }
    }
}

data class OrbStateParams(
    val floatAmpDp: Float,
    val breathAmp: Float,
    val rotationRadPerSec: Float,
    val waveStrength: Float,
    val waveSpeed: Float,
    val brightness: Float,
    val trailVisibility: Float,
) {
    companion object {
        fun resolve(activity: SessionBus.Activity, emotion: OrbEmotion): OrbStateParams {
            if (activity == SessionBus.Activity.Idle) {
                return OrbStateParams(
                    floatAmpDp = emotion.floatAmpDp,
                    breathAmp = if (emotion == OrbEmotion.Zen) 0.048f else 0.028f,
                    rotationRadPerSec = emotion.rotationSpeed,
                    waveStrength = emotion.waveStrength,
                    waveSpeed = emotion.waveSpeed,
                    brightness = if (emotion == OrbEmotion.Calm) 0.92f else 1.04f,
                    trailVisibility = emotion.trailVisibility,
                )
            }
            return when (activity) {
                SessionBus.Activity.Connecting -> OrbStateParams(
                    floatAmpDp = 9.0f,
                    breathAmp = 0.032f,
                    rotationRadPerSec = CRYSTAL_TWO_PI / 32f,
                    waveStrength = 0.038f,
                    waveSpeed = 1.45f,
                    brightness = 0.92f,
                    trailVisibility = 0.45f,
                )
                SessionBus.Activity.Listening -> OrbStateParams(
                    floatAmpDp = 10.0f,
                    breathAmp = 0.034f,
                    rotationRadPerSec = CRYSTAL_TWO_PI / 34f,
                    waveStrength = 0.036f,
                    waveSpeed = 1.35f,
                    brightness = 1.0f,
                    trailVisibility = 0.35f,
                )
                SessionBus.Activity.Thinking -> OrbStateParams(
                    floatAmpDp = 8.5f,
                    breathAmp = 0.030f,
                    rotationRadPerSec = CRYSTAL_TWO_PI / 22f,
                    waveStrength = 0.056f,
                    waveSpeed = 2.15f,
                    brightness = 1.0f,
                    trailVisibility = 0.72f,
                )
                SessionBus.Activity.Speaking -> OrbStateParams(
                    floatAmpDp = 9.5f,
                    breathAmp = 0.042f,
                    rotationRadPerSec = CRYSTAL_TWO_PI / 28f,
                    waveStrength = 0.048f,
                    waveSpeed = 1.85f,
                    brightness = 1.05f,
                    trailVisibility = 0.45f,
                )
                SessionBus.Activity.Working -> OrbStateParams(
                    floatAmpDp = 8.0f,
                    breathAmp = 0.028f,
                    rotationRadPerSec = CRYSTAL_TWO_PI / 18f,
                    waveStrength = 0.062f,
                    waveSpeed = 2.4f,
                    brightness = 1.02f,
                    trailVisibility = 0.80f,
                )
                SessionBus.Activity.Error -> OrbStateParams(
                    floatAmpDp = 4.0f,
                    breathAmp = 0.012f,
                    rotationRadPerSec = CRYSTAL_TWO_PI / 72f,
                    waveStrength = 0.014f,
                    waveSpeed = 0.45f,
                    brightness = 0.62f,
                    trailVisibility = 0.10f,
                )
                SessionBus.Activity.Idle -> error("Handled above")
            }
        }
    }
}

/**
 * Self-contained, zero-allocation 3D crystal morph + full-screen fling, wall-impact,
 * true runtime-random scatter & organic magnetic reassembly physics engine.
 *
 * Designed to run pure math inside `withFrameNanos` with zero Compose recompositions
 * and zero per-frame heap allocations, and fully testable on pure JVM unit tests.
 */
class OrbPhysicsEngine(
    initialSphere: ShapeBuffer,
    val density: Float,
) {
    val count: Int = initialSphere.x.size
    val curX = initialSphere.x.copyOf()
    val curY = initialSphere.y.copyOf()
    val curZ = initialSphere.z.copyOf()

    // Smoothly interpolated motion parameters
    var curFloatAmpDp = OrbEmotion.Calm.floatAmpDp
    var curBreathAmp = 0.028f
    var curRotSpeed = OrbEmotion.Calm.rotationSpeed
    var curWaveStrength = OrbEmotion.Calm.waveStrength
    var curWaveSpeed = OrbEmotion.Calm.waveSpeed
    var curBrightness = 0.92f
    var curTrailVisibility = OrbEmotion.Calm.trailVisibility
    var curRimVisibility = 1f
    var smoothedAudio = 0f

    // Smoothly interpolated 3-stop RGBA channels in 0..255
    var pR = IrisGreen.red * 255f
    var pG = IrisGreen.green * 255f
    var pB = IrisGreen.blue * 255f
    var sR = IrisTurquoise.red * 255f
    var sG = IrisTurquoise.green * 255f
    var sB = IrisTurquoise.blue * 255f
    var hR = 158f
    var hG = 255f
    var hB = 232f

    var floatClock = 0f
    var breathClock = 0f
    var yawAngle = 0f
    var pitchOffset = 0f
    var yawVelocity = 0f
    var pitchVelocity = 0f
    private var releaseYawVel = 0f
    private var releasePitchVel = 0f
    var alignFrontStrength = 0f
    var bloomBoost = 0f
    var waveClock = 0f
    var twinkleClock = 0f
    var heartbeatClock = 0f
    var successPulse = 0f
    var squish = 0f

    var touchActive = false
    var touchX = 0f
    var touchY = 0f
    var touchStrength = 0f
    var leanX = 0f
    var leanY = 0f

    var rippleX = 0f
    var rippleY = 0f
    var rippleProgress = 2f
    var rippleStrength = 0f

    val trailX = FloatArray(CRYSTAL_TRAIL_CAPACITY)
    val trailY = FloatArray(CRYSTAL_TRAIL_CAPACITY)
    val trailLife = FloatArray(CRYSTAL_TRAIL_CAPACITY)
    private var trailHead = 0

    // ---- Full-screen geometry & home anchor (in root Canvas pixel space) ----
    var screenW = 0f
    var screenH = 0f
    var homeX = 0f
    var homeY = 0f
    var homeBaseRadius = 120f
    var anchorReady = false

    // ---- Fling, Wall Impact, Random Scatter & Magnetic Reassembly state ----
    var flingPhase = OrbFlingPhase.Intact
        private set

    /** Live orb center offset from home anchor while Dragging / Returning / Flying. */
    var orbOffsetX = 0f
        private set
    var orbOffsetY = 0f
        private set
    var orbVx = 0f
        private set
    var orbVy = 0f
        private set

    private var dragTargetOffX = 0f
    private var dragTargetOffY = 0f
    private var flingClock = 0f
    private var shatterElapsed = 0f
    private var reassembleElapsed = 0f
    private var shatterSeedCounter = 0L

    /** Luminous wall-impact shockwave coordinates and fade life (0..1). */
    var impactX = 0f
        private set
    var impactY = 0f
        private set
    var impactLife = 0f
        private set

    /** Pre-allocated per-crystal scatter buffers (ZERO per-frame GC allocations). */
    val sx = FloatArray(count)
    val sy = FloatArray(count)
    val svx = FloatArray(count)
    val svy = FloatArray(count)
    val sAngle = FloatArray(count)
    val sSpinVel = FloatArray(count)
    val sRestitution = FloatArray(count)
    val sWakeDelay = FloatArray(count)
    val sSwirl = FloatArray(count)
    val sScale = FloatArray(count)
    val sAlpha = FloatArray(count)

    /** Temporary scratch buffer for live 3D projection during shatter/reassembly. */
    val projScreenX = FloatArray(count)
    val projScreenY = FloatArray(count)
    val projPerspective = FloatArray(count)
    val projFront = FloatArray(count)

    /** One-shot event flags read & cleared by the host composable after `step()`. */
    var pendingShatterEvent = false
    var pendingShatterWallName = "screen edge"
    var pendingReformEvent = false

    fun updateStageGeometry(
        stageW: Float,
        stageH: Float,
        anchorCenterX: Float,
        anchorCenterY: Float,
        anchorMaxRadius: Float,
    ) {
        if (stageW <= 1f || stageH <= 1f) return
        val resizedDramatically = anchorReady &&
            (abs(stageW - screenW) > 80f || abs(stageH - screenH) > 120f)
        screenW = stageW
        screenH = stageH
        homeX = anchorCenterX
        homeY = anchorCenterY
        homeBaseRadius = anchorMaxRadius.coerceAtLeast(48f)
        anchorReady = true
        if (resizedDramatically && flingPhase != OrbFlingPhase.Intact) {
            resetToIntact()
        }
    }

    fun resetToIntact() {
        flingPhase = OrbFlingPhase.Intact
        orbOffsetX = 0f
        orbOffsetY = 0f
        orbVx = 0f
        orbVy = 0f
        dragTargetOffX = 0f
        dragTargetOffY = 0f
        shatterElapsed = 0f
        reassembleElapsed = 0f
        impactLife = 0f
        touchActive = false
        touchStrength = 0f
        leanX = 0f
        leanY = 0f
        pendingShatterEvent = false
        pendingReformEvent = false
    }

    fun kickBloom(strength: Float) {
        bloomBoost = max(bloomBoost, strength.coerceIn(0f, 1f))
    }

    fun snapParamsAndPalette(params: OrbStateParams, palette: OrbPaletteTarget, kind: OrbShapeKind) {
        curFloatAmpDp = 0f
        curBreathAmp = 0f
        curRotSpeed = 0f
        curWaveStrength = 0.01f
        curWaveSpeed = 0f
        curBrightness = params.brightness
        curTrailVisibility = 0f
        curRimVisibility = if (kind == OrbShapeKind.Sphere || kind == OrbShapeKind.Blush) 1f else 0.26f
        pR = palette.pR; pG = palette.pG; pB = palette.pB
        sR = palette.sR; sG = palette.sG; sB = palette.sB
        hR = palette.hR; hG = palette.hG; hB = palette.hB
        resetToIntact()
    }

    fun canAcceptTouch(): Boolean =
        flingPhase == OrbFlingPhase.Intact || flingPhase == OrbFlingPhase.Returning

    fun onFingerDown(nx: Float, ny: Float) {
        touchActive = true
        touchX = nx
        touchY = ny
        // Balanced normal-to-high tactile engagement (responsive without jumpy overshoot)
        touchStrength = max(touchStrength, 0.78f)
        squish = max(squish, 0.30f)
        yawVelocity *= 0.35f
        pitchVelocity *= 0.35f
        releaseYawVel = 0f
        releasePitchVel = 0f
        alignFrontStrength = 0f
        triggerRipple(nx, ny, strength = 0.85f)
        pushTrail(nx, ny)
    }

    /**
     * Calibrated normal-to-high direct 3D rotation coupled to finger drag,
     * with smooth weighted inertia instead of hyper-sensitive spinning.
     */
    fun onFingerMoveDirect(nx: Float, ny: Float, dxNorm: Float, dyNorm: Float, dtSec: Float) {
        touchX = nx
        touchY = ny
        touchStrength = 1f
        alignFrontStrength = 0f

        // Balanced normal-to-high rotation gain (reduced from overly twitchy 1.95 -> 1.18)
        yawAngle += dxNorm * 1.18f
        pitchOffset = (pitchOffset - dyNorm * 0.90f).coerceIn(-0.82f, 0.82f)

        leanX = leanX * 0.78f + nx.coerceIn(-1f, 1f) * 0.22f
        leanY = leanY * 0.78f + ny.coerceIn(-1f, 1f) * 0.22f

        val invDt = (1f / dtSec.coerceAtLeast(0.010f)).coerceAtMost(75f)
        val instYawVel = (dxNorm * invDt * 1.05f).coerceIn(-MAX_SPIN_YAW_VEL, MAX_SPIN_YAW_VEL)
        val instPitchVel = (-dyNorm * invDt * 0.78f).coerceIn(-MAX_SPIN_PITCH_VEL, MAX_SPIN_PITCH_VEL)
        releaseYawVel = releaseYawVel * 0.50f + instYawVel * 0.50f
        releasePitchVel = releasePitchVel * 0.50f + instPitchVel * 0.50f
    }

    fun onFingerUp(boostFlick: Boolean) {
        touchActive = false
        val boost = if (boostFlick) 1.12f else 1.0f
        yawVelocity = (releaseYawVel * boost).coerceIn(-MAX_SPIN_YAW_VEL, MAX_SPIN_YAW_VEL)
        pitchVelocity = (releasePitchVel * boost).coerceIn(-MAX_SPIN_PITCH_VEL, MAX_SPIN_PITCH_VEL)
        releaseYawVel = 0f
        releasePitchVel = 0f
    }

    // ---- Grab, Drag, Fling & Wall Shatter controls ----

    /** Transitions the orb (in any active 3D shape) into free full-screen dragging. */
    fun beginFlingDrag(fingerOffsetX: Float, fingerOffsetY: Float, vxPxPerSec: Float, vyPxPerSec: Float) {
        if (flingPhase == OrbFlingPhase.Shattered || flingPhase == OrbFlingPhase.Reassembling) return
        flingPhase = OrbFlingPhase.Dragging
        dragTargetOffX = fingerOffsetX
        dragTargetOffY = fingerOffsetY
        orbVx = vxPxPerSec.coerceIn(-MAX_THROW_SPEED_DP * density, MAX_THROW_SPEED_DP * density)
        orbVy = vyPxPerSec.coerceIn(-MAX_THROW_SPEED_DP * density, MAX_THROW_SPEED_DP * density)
        alignFrontStrength = 0f
    }

    /** Updates dragged orb position; immediately shatters if slammed briskly straight into a screen wall. */
    fun updateFlingDrag(
        fingerOffsetX: Float,
        fingerOffsetY: Float,
        vxPxPerSec: Float,
        vyPxPerSec: Float,
        meta: CrystalMeta,
        targetKind: OrbShapeKind,
        rng: Random? = null,
    ): Boolean {
        if (flingPhase != OrbFlingPhase.Dragging) return false
        dragTargetOffX = fingerOffsetX
        dragTargetOffY = fingerOffsetY
        val maxVel = MAX_THROW_SPEED_DP * density
        orbVx = (orbVx * 0.42f + vxPxPerSec * 0.58f).coerceIn(-maxVel, maxVel)
        orbVy = (orbVy * 0.42f + vyPxPerSec * 0.58f).coerceIn(-maxVel, maxVel)

        // Subtle dynamic spin while moving the orb around fast
        yawAngle += (orbVx / (homeBaseRadius * 16f)).coerceIn(-0.18f, 0.18f)

        val speedDp = hypot(orbVx, orbVy) / density.coerceAtLeast(1f)
        if (speedDp > DIRECT_WALL_SLAM_SPEED_DP && anchorReady) {
            val hit = detectWallCollision(homeX + orbOffsetX, homeY + orbOffsetY, homeBaseRadius * 0.72f)
            if (hit != null) {
                triggerRandomShatter(
                    hitX = hit.hitX,
                    hitY = hit.hitY,
                    normalX = hit.normalX,
                    normalY = hit.normalY,
                    wallName = hit.wallName,
                    impactSpeedPx = max(hypot(orbVx, orbVy), 640f * density),
                    meta = meta,
                    targetKind = targetKind,
                    customRng = rng,
                )
                return true
            }
        }
        return false
    }

    /**
     * Releases a dragged orb: fast throws fly across the screen to strike the phone walls;
     * gentle drops spring smoothly back to home center without shattering.
     */
    fun releaseFlingDrag() {
        touchActive = false
        if (flingPhase != OrbFlingPhase.Dragging) return
        val speedDp = hypot(orbVx, orbVy) / density.coerceAtLeast(1f)
        if (speedDp >= MIN_LAUNCH_THROW_SPEED_DP) {
            // Boost launch slightly so brisk flicks reliably reach the wall with satisfying energy
            val boost = 1.18f
            val maxVel = MAX_THROW_SPEED_DP * density
            orbVx = (orbVx * boost).coerceIn(-maxVel, maxVel)
            orbVy = (orbVy * boost).coerceIn(-maxVel, maxVel)
            flingPhase = OrbFlingPhase.Flying
            flingClock = 0f
        } else {
            flingPhase = OrbFlingPhase.Returning
        }
    }

    fun triggerRipple(nx: Float, ny: Float, strength: Float) {
        rippleX = nx
        rippleY = ny
        rippleProgress = 0f
        rippleStrength = strength
    }

    fun pushTrail(nx: Float, ny: Float) {
        trailX[trailHead] = nx
        trailY[trailHead] = ny
        trailLife[trailHead] = 1f
        trailHead = (trailHead + 1) % CRYSTAL_TRAIL_CAPACITY
    }

    /** Current live orb screen center X (including floating/lean/fling offset). */
    fun liveCenterX(minDim: Float): Float =
        homeX + orbOffsetX + (if (flingPhase == OrbFlingPhase.Intact) leanX * minDim * 0.048f else 0f)

    /** Current live orb screen center Y (including floating/lean/fling offset). */
    fun liveCenterY(minDim: Float, floatPx: Float): Float {
        val verticalFloat = if (flingPhase == OrbFlingPhase.Intact) {
            sin(floatClock * CRYSTAL_TWO_PI / 6.0f) * floatPx
        } else {
            0f
        }
        val leanPart = if (flingPhase == OrbFlingPhase.Intact) leanY * minDim * 0.042f else 0f
        return homeY + orbOffsetY + verticalFloat + leanPart
    }

    fun currentPitch(targetKind: OrbShapeKind): Float {
        val basePitch = when (targetKind) {
            OrbShapeKind.Heart, OrbShapeKind.Star -> 0.08f + sin(floatClock * 0.35f) * 0.07f
            else -> 0.22f + sin(floatClock * 0.24f) * 0.09f
        }
        return (basePitch + pitchOffset).coerceIn(-0.92f, 0.92f)
    }

    fun step(
        dt: Float,
        target: ShapeBuffer,
        targetKind: OrbShapeKind,
        emotion: OrbEmotion,
        targetParams: OrbStateParams,
        targetPalette: OrbPaletteTarget,
        rawAudio: Float,
        meta: CrystalMeta,
        customRng: Random? = null,
    ) {
        // In-place smooth parameter interpolation (zero Compose recompositions)
        val paramRate = 1f - exp(-dt * 7.2f)
        curFloatAmpDp += (targetParams.floatAmpDp - curFloatAmpDp) * paramRate
        curBreathAmp += (targetParams.breathAmp - curBreathAmp) * paramRate
        curRotSpeed += (targetParams.rotationRadPerSec - curRotSpeed) * paramRate
        curWaveStrength += (targetParams.waveStrength - curWaveStrength) * paramRate
        curWaveSpeed += (targetParams.waveSpeed - curWaveSpeed) * paramRate
        curBrightness += (targetParams.brightness - curBrightness) * paramRate
        curTrailVisibility += (targetParams.trailVisibility - curTrailVisibility) * paramRate
        val rimGoal = if (targetKind == OrbShapeKind.Sphere || targetKind == OrbShapeKind.Blush) 1f else 0.26f
        curRimVisibility += (rimGoal - curRimVisibility) * paramRate
        smoothedAudio += (rawAudio - smoothedAudio) * (1f - exp(-dt * 15f))

        // Smooth luminous palette transitions
        val colorRate = 1f - exp(-dt * (7.5f + bloomBoost * 4.5f))
        pR += (targetPalette.pR - pR) * colorRate
        pG += (targetPalette.pG - pG) * colorRate
        pB += (targetPalette.pB - pB) * colorRate
        sR += (targetPalette.sR - sR) * colorRate
        sG += (targetPalette.sG - sG) * colorRate
        sB += (targetPalette.sB - sB) * colorRate
        hR += (targetPalette.hR - hR) * colorRate
        hG += (targetPalette.hG - hG) * colorRate
        hB += (targetPalette.hB - hB) * colorRate

        floatClock += dt
        breathClock += dt
        waveClock += dt * curWaveSpeed
        twinkleClock += dt
        heartbeatClock += dt

        if (successPulse > 0f) {
            successPulse = (successPulse - dt * 0.9f).coerceAtLeast(0f)
        }
        if (squish > 0f) {
            squish *= exp(-dt * 9.0f)
            if (squish < 0.004f) squish = 0f
        }
        if (bloomBoost > 0f) {
            bloomBoost *= exp(-dt * 4.6f)
            if (bloomBoost < 0.004f) bloomBoost = 0f
        }
        if (impactLife > 0f) {
            impactLife = (impactLife - dt * 1.95f).coerceAtLeast(0f)
        }

        // Smooth contact fade-in/out and magnetic lean
        val touchGoal = if (touchActive && flingPhase == OrbFlingPhase.Intact) 1f else 0f
        val touchRate = 1f - exp(-dt * (if (touchActive) 20f else 10f))
        touchStrength += (touchGoal - touchStrength) * touchRate

        val leanGoalX = if (touchActive && flingPhase == OrbFlingPhase.Intact) touchX.coerceIn(-1f, 1f) else 0f
        val leanGoalY = if (touchActive && flingPhase == OrbFlingPhase.Intact) touchY.coerceIn(-1f, 1f) else 0f
        val leanRate = 1f - exp(-dt * (if (touchActive) 13f else 7.0f))
        leanX += (leanGoalX - leanX) * leanRate
        leanY += (leanGoalY - leanY) * leanRate

        if (rippleProgress < 1.0f) {
            rippleProgress += dt * 1.75f
        }

        for (k in 0 until CRYSTAL_TRAIL_CAPACITY) {
            if (trailLife[k] > 0f) {
                trailLife[k] = (trailLife[k] - dt * 2.1f).coerceAtLeast(0f)
            }
        }

        // Gentle front-alignment when morphing into Heart or Star
        if (alignFrontStrength > 0.01f && !touchActive && flingPhase == OrbFlingPhase.Intact) {
            val nearestFront = round(yawAngle / CRYSTAL_TWO_PI) * CRYSTAL_TWO_PI
            val delta = nearestFront - yawAngle
            yawAngle += delta * (1f - exp(-dt * 6.5f))
            alignFrontStrength = (alignFrontStrength - dt * 1.5f).coerceAtLeast(0f)
        }

        // Balanced normal-to-high orbital spin + coasting inertia
        if (!touchActive && flingPhase != OrbFlingPhase.Dragging) {
            val autoRot = if (targetKind == OrbShapeKind.Heart) {
                sin(floatClock * 0.90f) * 0.26f
            } else {
                curRotSpeed
            }
            yawAngle += (autoRot + yawVelocity) * dt
            pitchOffset = (pitchOffset + pitchVelocity * dt).coerceIn(-0.82f, 0.82f)

            val spinDamp = exp(-dt * (if (emotion == OrbEmotion.Dizzy) 1.55f else 2.85f))
            yawVelocity *= spinDamp
            pitchVelocity *= exp(-dt * 3.5f)
            pitchOffset *= exp(-dt * 1.8f)
        }

        // Smooth morphing across all 6 3D shapes
        val morphRate = 6.2f + bloomBoost * 5.8f
        val morphAlpha = 1f - exp(-dt * morphRate)
        val tx = target.x
        val ty = target.y
        val tz = target.z
        for (i in 0 until count) {
            curX[i] += (tx[i] - curX[i]) * morphAlpha
            curY[i] += (ty[i] - curY[i]) * morphAlpha
            curZ[i] += (tz[i] - curZ[i]) * morphAlpha
        }

        // Step the full-screen fling, wall-impact, random shatter & reassembly state machine
        stepFlingStateMachine(dt, meta, targetKind, customRng)
    }

    private fun stepFlingStateMachine(
        dt: Float,
        meta: CrystalMeta,
        targetKind: OrbShapeKind,
        customRng: Random?,
    ) {
        if (!anchorReady) return
        val margin = WALL_PADDING_DP * density
        val maxLeftOff = -(homeX - margin - homeBaseRadius * 0.55f)
        val maxRightOff = (screenW - margin - homeBaseRadius * 0.55f) - homeX
        val maxTopOff = -(homeY - margin - homeBaseRadius * 0.55f)
        val maxBottomOff = (screenH - margin - homeBaseRadius * 0.55f) - homeY

        when (flingPhase) {
            OrbFlingPhase.Intact -> {
                orbOffsetX = 0f
                orbOffsetY = 0f
            }

            OrbFlingPhase.Dragging -> {
                val follow = 1f - exp(-dt * 24f)
                val clampedGoalX = dragTargetOffX.coerceIn(min(maxLeftOff, 0f), max(maxRightOff, 0f))
                val clampedGoalY = dragTargetOffY.coerceIn(min(maxTopOff, 0f), max(maxBottomOff, 0f))
                orbOffsetX += (clampedGoalX - orbOffsetX) * follow
                orbOffsetY += (clampedGoalY - orbOffsetY) * follow
            }

            OrbFlingPhase.Returning -> {
                // Critically damped spring back to home anchor
                val stiffness = 58f
                val damping = 14.5f
                val ax = -stiffness * orbOffsetX - damping * orbVx
                val ay = -stiffness * orbOffsetY - damping * orbVy
                orbVx += ax * dt
                orbVy += ay * dt
                orbOffsetX += orbVx * dt
                orbOffsetY += orbVy * dt
                if (hypot(orbOffsetX, orbOffsetY) < 1.5f && hypot(orbVx, orbVy) < 18f) {
                    orbOffsetX = 0f
                    orbOffsetY = 0f
                    orbVx = 0f
                    orbVy = 0f
                    flingPhase = OrbFlingPhase.Intact
                }
            }

            OrbFlingPhase.Flying -> {
                flingClock += dt
                val airDrag = exp(-dt * 0.52f)
                orbVx *= airDrag
                orbVy *= airDrag
                orbOffsetX += orbVx * dt
                orbOffsetY += orbVy * dt
                yawAngle += (orbVx / (homeBaseRadius * 1.4f)) * dt

                val cx = homeX + orbOffsetX
                val cy = homeY + orbOffsetY
                val hit = detectWallCollision(cx, cy, homeBaseRadius * 0.68f)
                if (hit != null) {
                    triggerRandomShatter(
                        hitX = hit.hitX,
                        hitY = hit.hitY,
                        normalX = hit.normalX,
                        normalY = hit.normalY,
                        wallName = hit.wallName,
                        impactSpeedPx = max(hypot(orbVx, orbVy), 620f * density),
                        meta = meta,
                        targetKind = targetKind,
                        customRng = customRng,
                    )
                } else {
                    val speedDp = hypot(orbVx, orbVy) / density.coerceAtLeast(1f)
                    if (speedDp < 130f || flingClock > 2.2f) {
                        flingPhase = OrbFlingPhase.Returning
                    }
                }
            }

            OrbFlingPhase.Shattered -> {
                shatterElapsed += dt
                val drag = exp(-dt * 1.42f)
                val pad = 7f * density
                val minX = pad
                val maxX = (screenW - pad).coerceAtLeast(pad + 1f)
                val minY = pad
                val maxY = (screenH - pad).coerceAtLeast(pad + 1f)

                for (i in 0 until count) {
                    svx[i] *= drag
                    svy[i] *= drag
                    // Subtle ethereal float drift while suspended in zero-gravity
                    val driftAngle = twinkleClock * 1.4f + meta.phase[i]
                    val nx = sx[i] + svx[i] * dt + cos(driftAngle) * 7f * density * dt
                    val ny = sy[i] + svy[i] * dt + sin(driftAngle) * 7f * density * dt
                    sAngle[i] += sSpinVel[i] * dt
                    sSpinVel[i] *= exp(-dt * 0.65f)

                    var fx = nx
                    var fy = ny
                    val bounce = sRestitution[i]
                    if (fx < minX) {
                        fx = minX + (minX - fx) * 0.35f
                        svx[i] = abs(svx[i]) * bounce
                        sSpinVel[i] += (meta.colorMix[i] - 0.5f) * 5f
                    } else if (fx > maxX) {
                        fx = maxX - (fx - maxX) * 0.35f
                        svx[i] = -abs(svx[i]) * bounce
                        sSpinVel[i] -= (meta.colorMix[i] - 0.5f) * 5f
                    }
                    if (fy < minY) {
                        fy = minY + (minY - fy) * 0.35f
                        svy[i] = abs(svy[i]) * bounce
                        sSpinVel[i] += (meta.colorMix[i] - 0.5f) * 5f
                    } else if (fy > maxY) {
                        fy = maxY - (fy - maxY) * 0.35f
                        svy[i] = -abs(svy[i]) * bounce
                        sSpinVel[i] -= (meta.colorMix[i] - 0.5f) * 5f
                    }
                    sx[i] = fx.coerceIn(minX, maxX)
                    sy[i] = fy.coerceIn(minY, maxY)
                }

                if (shatterElapsed >= SHATTER_FREE_FLOAT_SEC) {
                    flingPhase = OrbFlingPhase.Reassembling
                    reassembleElapsed = 0f
                    orbOffsetX = 0f
                    orbOffsetY = 0f
                    orbVx = 0f
                    orbVy = 0f
                }
            }

            OrbFlingPhase.Reassembling -> {
                reassembleElapsed += dt
                val floatPx = curFloatAmpDp * density
                val homeLiveY = homeY + sin(floatClock * CRYSTAL_TWO_PI / 6.0f) * floatPx
                projectAllParticlesToScratch(
                    centerX = homeX,
                    centerY = homeLiveY,
                    baseRadius = homeBaseRadius,
                    meta = meta,
                    targetKind = targetKind,
                )

                var maxDistSq = 0f
                val globalUrgency = (reassembleElapsed / REASSEMBLE_TARGET_SEC).coerceIn(0f, 1f)
                val easedUrgency = globalUrgency * globalUrgency

                for (i in 0 until count) {
                    val localT = (reassembleElapsed - sWakeDelay[i]).coerceAtLeast(0f)
                    val tx = projScreenX[i]
                    val ty = projScreenY[i]
                    val dx = tx - sx[i]
                    val dy = ty - sy[i]
                    val distSq = dx * dx + dy * dy
                    if (distSq > maxDistSq) maxDistSq = distSq

                    if (localT <= 0f) {
                        // Gently slow down right before magnetic wake-up
                        svx[i] *= exp(-dt * 4.5f)
                        svy[i] *= exp(-dt * 4.5f)
                        sx[i] += svx[i] * dt
                        sy[i] += svy[i] * dt
                        sAngle[i] += sSpinVel[i] * dt
                    } else {
                        val dist = sqrt(distSq).coerceAtLeast(0.001f)
                        val pullStrength = (4.2f + localT * 9.5f + easedUrgency * 14f)
                        val pullAlpha = (1f - exp(-dt * pullStrength)).coerceIn(0f, 0.92f)

                        // Curved magnetic swirl that fades cleanly to 0 as crystal nears its 3D home slot
                        val swirlFade = (dist / (homeBaseRadius * 1.4f)).coerceIn(0f, 1f) * (1f - easedUrgency)
                        val tangX = -dy / dist
                        val tangY = dx / dist
                        val swirlStep = sSwirl[i] * swirlFade * dist * dt * 2.2f

                        sx[i] += dx * pullAlpha + tangX * swirlStep
                        sy[i] += dy * pullAlpha + tangY * swirlStep
                        svx[i] *= exp(-dt * 8f)
                        svy[i] *= exp(-dt * 8f)

                        // Smoothly settle tumble spin and scale back to 3D facet pose
                        sSpinVel[i] *= exp(-dt * 6f)
                        sAngle[i] += sSpinVel[i] * dt
                        sScale[i] += (projPerspective[i] - sScale[i]) * pullAlpha
                    }
                }

                if (maxDistSq < 4.5f || reassembleElapsed >= REASSEMBLE_HARD_CAP_SEC) {
                    flingPhase = OrbFlingPhase.Intact
                    orbOffsetX = 0f
                    orbOffsetY = 0f
                    orbVx = 0f
                    orbVy = 0f
                    bloomBoost = max(bloomBoost, 0.85f)
                    successPulse = max(successPulse, 0.85f)
                    pendingReformEvent = true
                }
            }
        }
    }

    /**
     * Triggers an unscripted, freshly randomized crystal explosion from each crystal's
     * EXACT live projected screen coordinate at the instant of phone-wall contact.
     */
    internal fun triggerRandomShatter(
        hitX: Float,
        hitY: Float,
        normalX: Float,
        normalY: Float,
        wallName: String,
        impactSpeedPx: Float,
        meta: CrystalMeta,
        targetKind: OrbShapeKind,
        customRng: Random? = null,
    ) {
        val cx = homeX + orbOffsetX
        val cy = homeY + orbOffsetY
        projectAllParticlesToScratch(
            centerX = cx,
            centerY = cy,
            baseRadius = homeBaseRadius,
            meta = meta,
            targetKind = targetKind,
        )

        val seed = System.nanoTime() xor ((++shatterSeedCounter) * 0x9E3779B97F4A7C15UL.toLong())
        val rng = customRng ?: Random(seed)

        val wallNormalAngle = atan2(normalY, normalX)
        val speedFactor = (impactSpeedPx / (density.coerceAtLeast(1f) * 900f)).coerceIn(0.68f, 1.55f)
        val baseBurstPx = 680f * density.coerceAtLeast(1f) * speedFactor

        val pad = 7f * density
        val maxX = (screenW - pad).coerceAtLeast(pad + 1f)
        val maxY = (screenH - pad).coerceAtLeast(pad + 1f)

        for (i in 0 until count) {
            val px = projScreenX[i].coerceIn(pad, maxX)
            val py = projScreenY[i].coerceIn(pad, maxY)
            sx[i] = px
            sy[i] = py

            // Blend inward wall-deflection cone with radial shatter impulse + full runtime randomness
            val outX = px - cx
            val outY = py - cy
            val outAngle = atan2(outY, outX)
            val spreadAngle = wallNormalAngle + (rng.nextFloat() - 0.5f) * 2.55f
            val mixWeight = 0.25f + rng.nextFloat() * 0.45f
            val dirX = cos(spreadAngle) * (1f - mixWeight) + cos(outAngle) * mixWeight
            val dirY = sin(spreadAngle) * (1f - mixWeight) + sin(outAngle) * mixWeight
            val dirLen = hypot(dirX, dirY).coerceAtLeast(0.001f)

            // Tier-varied crystal mass: small micro-shards whip slightly faster than heavy hero gems
            val massBoost = when (meta.tier[i]) {
                CrystalTier.HeroGem -> 0.84f
                CrystalTier.MicroDiamond -> 1.06f
                CrystalTier.DepthDust -> 1.22f
            }
            val speed = baseBurstPx * (0.34f + rng.nextFloat() * 1.18f) * massBoost

            // Guarantee inward wall bias so crystals spray across the phone glass cleanly
            var vx = (dirX / dirLen) * speed
            var vy = (dirY / dirLen) * speed
            val dotNormal = vx * normalX + vy * normalY
            if (dotNormal < 0f) {
                vx -= 1.65f * dotNormal * normalX
                vy -= 1.65f * dotNormal * normalY
            }

            svx[i] = vx
            svy[i] = vy
            sAngle[i] = meta.baseFacetAngle[i] + rng.nextFloat() * CRYSTAL_TWO_PI
            sSpinVel[i] = (rng.nextFloat() - 0.5f) * 22f
            sRestitution[i] = 0.56f + rng.nextFloat() * 0.28f
            sWakeDelay[i] = rng.nextFloat() * 0.48f
            sSwirl[i] = (if (rng.nextBoolean()) 1f else -1f) * (0.45f + rng.nextFloat() * 0.95f)
            sScale[i] = projPerspective[i]
            sAlpha[i] = (0.58f + projFront[i] * 0.42f).coerceIn(0.45f, 1f)
        }

        impactX = hitX.coerceIn(0f, screenW)
        impactY = hitY.coerceIn(0f, screenH)
        impactLife = 1.0f
        shatterElapsed = 0f
        reassembleElapsed = 0f
        flingPhase = OrbFlingPhase.Shattered
        pendingShatterEvent = true
        pendingShatterWallName = wallName
    }

    private data class WallHit(
        val hitX: Float,
        val hitY: Float,
        val normalX: Float,
        val normalY: Float,
        val wallName: String,
    )

    private fun detectWallCollision(cx: Float, cy: Float, impactRadius: Float): WallHit? {
        if (screenW <= 1f || screenH <= 1f) return null
        val pad = WALL_PADDING_DP * density
        val left = pad + impactRadius
        val right = screenW - pad - impactRadius
        val top = pad + impactRadius
        val bottom = screenH - pad - impactRadius

        return when {
            cx <= left -> WallHit(pad, cy.coerceIn(pad, screenH - pad), 1f, 0f, "left edge")
            cx >= right -> WallHit(screenW - pad, cy.coerceIn(pad, screenH - pad), -1f, 0f, "right edge")
            cy <= top -> WallHit(cx.coerceIn(pad, screenW - pad), pad, 0f, 1f, "top edge")
            cy >= bottom -> WallHit(cx.coerceIn(pad, screenW - pad), screenH - pad, 0f, -1f, "bottom edge")
            else -> null
        }
    }

    /** Projects all 3D orb particles into root screen pixel coordinates without allocating. */
    private fun projectAllParticlesToScratch(
        centerX: Float,
        centerY: Float,
        baseRadius: Float,
        meta: CrystalMeta,
        targetKind: OrbShapeKind,
    ) {
        val pitch = currentPitch(targetKind)
        val cosYaw = cos(yawAngle)
        val sinYaw = sin(yawAngle)
        val cosPitch = cos(pitch)
        val sinPitch = sin(pitch)
        val activeWaveAmp = curWaveStrength + smoothedAudio * 0.08f
        val lonArr = meta.lon
        val phaseArr = meta.phase

        for (i in 0 until count) {
            val x0 = curX[i]
            val y0 = curY[i]
            val z0 = curZ[i]
            val wave1 = sin(y0 * 4.4f - waveClock + lonArr[i] * 1.5f)
            val wave2 = cos(lonArr[i] * 2.6f - waveClock * 0.72f + phaseArr[i])
            val radialMod = 1f + (wave1 * 0.6f + wave2 * 0.4f) * activeWaveAmp

            val rx = x0 * radialMod
            val ry = y0 * radialMod
            val rz = z0 * radialMod

            val x1 = rx * cosYaw + rz * sinYaw
            val z1 = -rx * sinYaw + rz * cosYaw
            val y2 = ry * cosPitch - z1 * sinPitch
            val z2 = ry * sinPitch + z1 * cosPitch

            val clampedZ = z2.coerceIn(-1.6f, 2.0f)
            val perspective = 2.85f / (2.85f + clampedZ)
            projScreenX[i] = centerX + x1 * baseRadius * perspective
            projScreenY[i] = centerY + y2 * baseRadius * perspective
            projPerspective[i] = perspective
            projFront[i] = ((1f - z2) * 0.5f).coerceIn(0f, 1f)
        }
    }

    companion object {
        const val DEFAULT_CRYSTAL_COUNT = 700
        const val REDUCED_CRYSTAL_COUNT = 420
        const val CRYSTAL_TRAIL_CAPACITY = 14
        const val CRYSTAL_TWO_PI = (PI * 2.0).toFloat()
        const val CRYSTAL_HALF_PI = (PI * 0.5).toFloat()

        // Normal-to-high calibrated spin caps & fling thresholds
        const val MAX_SPIN_YAW_VEL = 8.5f
        const val MAX_SPIN_PITCH_VEL = 5.2f
        const val MAX_THROW_SPEED_DP = 2400f
        const val MIN_LAUNCH_THROW_SPEED_DP = 460f
        const val DIRECT_WALL_SLAM_SPEED_DP = 360f
        const val WALL_PADDING_DP = 6f

        const val SHATTER_FREE_FLOAT_SEC = 2.25f
        const val REASSEMBLE_TARGET_SEC = 1.45f
        const val REASSEMBLE_HARD_CAP_SEC = 2.20f
    }
}
