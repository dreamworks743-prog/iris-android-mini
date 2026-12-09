package com.iris.mini.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.iris.mini.voice.SessionBus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-allocation native [Canvas] renderer for IRIS's high-graphics 3D faceted crystals,
 * luminous wall-impact shockwaves, atmospheric halos, and tumbling shatter/reassembly shards.
 */
internal class OrbCrystalRenderer {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }
    private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val touchGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val impactRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    // Single reusable native Paths -> zero heap allocations across 700 crystals/frame
    private val bodyPath = Path()
    private val facetPath = Path()

    private var haloRadiusKey = -1
    private var haloColorKey = 0
    private val haloColors = IntArray(4)
    private val haloStops = floatArrayOf(0.0f, 0.50f, 0.78f, 1.0f)

    private var touchRadiusKey = -1
    private var touchColorKey = 0
    private val touchColors = IntArray(3)
    private val touchStops = floatArrayOf(0.0f, 0.55f, 1.0f)

    private var rimRadiusKey = -1
    private var rimColorKey = 0
    private val rimColors = IntArray(4)
    private val rimStops = floatArrayOf(0.0f, 0.76f, 0.94f, 1.0f)

    fun drawFrame(
        native: Canvas,
        stageW: Float,
        stageH: Float,
        density: Float,
        physics: OrbPhysicsEngine,
        meta: CrystalMeta,
        wisps: VerticalWisps,
        activity: SessionBus.Activity,
        emotion: OrbEmotion,
        targetKind: OrbShapeKind,
        reducedMotion: Boolean,
    ) {
        if (!physics.anchorReady || stageW <= 0f || stageH <= 0f) return

        val anchorDim = (physics.homeBaseRadius * 2.5f).coerceAtLeast(120f)
        val floatPx = physics.curFloatAmpDp * density
        val centerX = physics.liveCenterX(anchorDim)
        val centerY = physics.liveCenterY(anchorDim, floatPx)

        val idleBreath = 1f + sin(physics.breathClock * TWO_PI / 4.8f) * physics.curBreathAmp
        val audioBoost = physics.smoothedAudio *
            (if (activity == SessionBus.Activity.Speaking) 0.14f else 0.09f)
        val pulseExpand = sin(physics.successPulse * PI.toFloat()) * 0.055f
        val bloomPop = sin(physics.bloomBoost * PI.toFloat()) * 0.042f
        val heartbeatBoost = if (emotion == OrbEmotion.Loved && !reducedMotion && physics.flingPhase == OrbFlingPhase.Intact) {
            computeHeartbeatPulse(physics.heartbeatClock) * 0.090f
        } else {
            0f
        }
        val touchSquishScale = 1f + physics.squish * 0.058f
        val scale = (idleBreath + audioBoost + pulseExpand + bloomPop + heartbeatBoost) * touchSquishScale
        val baseRadius = physics.homeBaseRadius * scale

        val pR = physics.pR; val pG = physics.pG; val pB = physics.pB
        val sR = physics.sR; val sG = physics.sG; val sB = physics.sB
        val whiteBoost = (physics.successPulse * 0.25f + heartbeatBoost * 2.1f + physics.bloomBoost * 0.15f)
            .coerceIn(0f, 0.46f)
        val hR = physics.hR + (255f - physics.hR) * whiteBoost
        val hG = physics.hG + (255f - physics.hG) * whiteBoost
        val hB = physics.hB + (255f - physics.hB) * whiteBoost

        val brightness = physics.curBrightness
        val dpScale = (anchorDim / 260f).coerceIn(0.74f, 1.38f)
        val phase = physics.flingPhase

        edgePaint.strokeWidth = 0.72f * density
        glintPaint.strokeWidth = 0.90f * density

        // 1. Centered atmospheric radial halo (fades gracefully while shattered, swells back on reform)
        val haloPresence = when (phase) {
            OrbFlingPhase.Shattered -> 0.10f
            OrbFlingPhase.Reassembling -> 0.48f
            else -> 1.0f
        }
        val haloCenterX = if (phase == OrbFlingPhase.Shattered || phase == OrbFlingPhase.Reassembling) {
            physics.homeX
        } else {
            centerX
        }
        val haloCenterY = if (phase == OrbFlingPhase.Shattered || phase == OrbFlingPhase.Reassembling) {
            physics.homeY
        } else {
            centerY
        }
        val haloAlpha = (
            0.20f +
                physics.smoothedAudio * 0.14f +
                physics.successPulse * 0.14f +
                physics.touchStrength * 0.08f +
                heartbeatBoost * 1.15f +
                physics.bloomBoost * 0.08f
            ) * brightness * haloPresence
        if (haloAlpha > 0.015f) {
            val haloRadius = baseRadius * 1.52f
            val hp = obtainHaloPaint(haloRadius, pR, pG, pB, sR, sG, sB, haloAlpha)
            native.save()
            native.translate(haloCenterX, haloCenterY)
            native.drawCircle(0f, 0f, haloRadius, hp)
            native.restore()
        }

        // 2. Wall-impact crystalline shockwave ring & burst flash at exact screen-edge hit point
        if (physics.impactLife > 0.01f) {
            val progress = 1f - physics.impactLife
            val ringRadius = (18f + progress * 155f) * density
            impactRingPaint.strokeWidth = (2.6f * physics.impactLife + 0.7f) * density
            impactRingPaint.color = packArgb(physics.impactLife * 0.68f, hR, hG, hB)
            native.drawCircle(physics.impactX, physics.impactY, ringRadius, impactRingPaint)

            val innerRingR = (8f + progress * 92f) * density
            impactRingPaint.strokeWidth = (1.4f * physics.impactLife) * density
            impactRingPaint.color = packArgb(physics.impactLife * 0.45f, pR, pG, pB)
            native.drawCircle(physics.impactX, physics.impactY, innerRingR, impactRingPaint)

            fillPaint.color = packArgb(physics.impactLife * 0.34f, 255f, 255f, 255f)
            native.drawCircle(physics.impactX, physics.impactY, (22f * physics.impactLife + 6f) * density, fillPaint)
        }

        // 3. Delicate vertical crystal wisps when intact
        if (phase == OrbFlingPhase.Intact && physics.curTrailVisibility > 0.02f) {
            val wispRadiusScale = (anchorDim / 300f).coerceIn(0.65f, 1.35f)
            val maxTrailReach = baseRadius * 1.34f
            for (k in 0 until wisps.count) {
                val progress = ((physics.twinkleClock * wisps.speed[k] + wisps.phase[k]) % 1f)
                val dir = wisps.direction[k]
                val yDist = baseRadius * 0.88f + progress * (maxTrailReach - baseRadius * 0.88f)
                val fade = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
                val sway = sin(physics.twinkleClock * 1.1f + wisps.phase[k] * TWO_PI) * baseRadius * 0.04f
                val px = centerX + wisps.xSpread[k] * baseRadius * 0.30f + sway
                val py = centerY + dir * yDist
                val alpha = fade * physics.curTrailVisibility * 0.40f * brightness
                if (alpha > 0.015f) {
                    val mix = wisps.colorMix[k]
                    val cr = pR + (hR - pR) * mix
                    val cg = pG + (hG - pG) * mix
                    val cb = pB + (hB - pB) * mix
                    drawMiniDiamond(native, px, py, wisps.size[k] * wispRadiusScale * 1.35f, progress * TWO_PI, alpha, cr, cg, cb)
                }
            }
        }

        // 4. Fingertip glow & luminous crystal trail when touching intact orb
        if (phase == OrbFlingPhase.Intact && physics.touchStrength > 0.02f) {
            val fx = centerX + physics.touchX * baseRadius * 0.85f
            val fy = centerY + physics.touchY * baseRadius * 0.85f
            val touchGlowR = baseRadius * 0.40f
            val tp = obtainTouchGlowPaint(touchGlowR, hR, hG, hB, sR, sG, sB, physics.touchStrength)
            native.save()
            native.translate(fx, fy)
            native.drawCircle(0f, 0f, touchGlowR, tp)
            native.restore()
        }

        if (phase == OrbFlingPhase.Intact || phase == OrbFlingPhase.Dragging) {
            for (tIdx in 0 until OrbPhysicsEngine.CRYSTAL_TRAIL_CAPACITY) {
                val life = physics.trailLife[tIdx]
                if (life > 0.02f) {
                    val tx = centerX + physics.trailX[tIdx] * baseRadius * 0.90f
                    val ty = centerY + physics.trailY[tIdx] * baseRadius * 0.90f
                    val sparkR = (1.9f + life * 2.6f) * dpScale
                    drawMiniDiamond(native, tx, ty, sparkR, life * 3f, life * 0.62f, hR, hG, hB)
                }
            }
        }

        // 5. High-graphics 3-tier crystal field (either intact/moving 3D orb OR free tumbling scatter/reassembly!)
        if (phase == OrbFlingPhase.Shattered || phase == OrbFlingPhase.Reassembling) {
            drawScatteredCrystals(
                native = native,
                physics = physics,
                meta = meta,
                dpScale = dpScale,
                brightness = brightness,
                pR = pR, pG = pG, pB = pB,
                sR = sR, sG = sG, sB = sB,
                hR = hR, hG = hG, hB = hB,
            )
        } else {
            drawIntactCrystalOrb(
                native = native,
                centerX = centerX,
                centerY = centerY,
                baseRadius = baseRadius,
                dpScale = dpScale,
                physics = physics,
                meta = meta,
                activity = activity,
                targetKind = targetKind,
                brightness = brightness,
                pR = pR, pG = pG, pB = pB,
                sR = sR, sG = sG, sB = sB,
                hR = hR, hG = hG, hB = hB,
            )

            // 6. Subtle crystalline rim light when intact
            if (physics.curRimVisibility > 0.05f && phase == OrbFlingPhase.Intact) {
                val rimAlpha = (0.14f + physics.smoothedAudio * 0.12f + physics.successPulse * 0.14f) *
                    brightness * physics.curRimVisibility
                val rimRadius = baseRadius * 1.07f
                val rp = obtainRimPaint(rimRadius, hR, hG, hB, rimAlpha)
                native.save()
                native.translate(centerX, centerY)
                native.drawCircle(0f, 0f, rimRadius, rp)
                native.restore()
            }
        }
    }

    private fun drawIntactCrystalOrb(
        native: Canvas,
        centerX: Float,
        centerY: Float,
        baseRadius: Float,
        dpScale: Float,
        physics: OrbPhysicsEngine,
        meta: CrystalMeta,
        activity: SessionBus.Activity,
        targetKind: OrbShapeKind,
        brightness: Float,
        pR: Float, pG: Float, pB: Float,
        sR: Float, sG: Float, sB: Float,
        hR: Float, hG: Float, hB: Float,
    ) {
        val pitch = physics.currentPitch(targetKind)
        val cosYaw = cos(physics.yawAngle)
        val sinYaw = sin(physics.yawAngle)
        val cosPitch = cos(pitch)
        val sinPitch = sin(pitch)

        val activeWaveAmp = physics.curWaveStrength + physics.smoothedAudio * 0.08f
        val rimBoostFactor = if (activity == SessionBus.Activity.Listening) 0.34f else 0.24f
        val touchStr = if (physics.flingPhase == OrbFlingPhase.Intact) physics.touchStrength else 0f
        val tX = physics.touchX
        val tY = physics.touchY
        val rippleActive = physics.rippleProgress < 1.0f && physics.flingPhase == OrbFlingPhase.Intact
        val rippleRad = physics.rippleProgress * 2.35f
        val rippleFade = if (rippleActive) (1f - physics.rippleProgress) * physics.rippleStrength else 0f
        val rX = physics.rippleX
        val rY = physics.rippleY

        val curX = physics.curX
        val curY = physics.curY
        val curZ = physics.curZ
        val lonArr = meta.lon
        val phaseArr = meta.phase
        val colorMixArr = meta.colorMix
        val baseAlphaArr = meta.baseAlpha
        val baseSizeArr = meta.baseSize
        val twinkleArr = meta.twinkleWeight
        val tierArr = meta.tier
        val facetArr = meta.facetKind
        val baseAngleArr = meta.baseFacetAngle
        val aspectArr = meta.aspectRatio
        val glintArr = meta.glintWeight

        val waveClk = physics.waveClock
        val twinkClk = physics.twinkleClock * 2.3f
        val facetSpinBase = physics.yawAngle * 0.38f + physics.twinkleClock * 0.28f
        val audioSuccessBoost = 1f + physics.smoothedAudio * 0.22f + physics.successPulse * 0.24f
        val successMixBoost = physics.successPulse * 0.26f

        for (i in 0 until physics.count) {
            val x0 = curX[i]
            val y0 = curY[i]
            val z0 = curZ[i]
            val lon = lonArr[i]
            val ph = phaseArr[i]

            val wave1 = sin(y0 * 4.4f - waveClk + lon * 1.5f)
            val wave2 = cos(lon * 2.6f - waveClk * 0.72f + ph)
            val waveSignal = wave1 * 0.6f + wave2 * 0.4f
            val radialMod = 1f + waveSignal * activeWaveAmp

            val rx = x0 * radialMod
            val ry = y0 * radialMod
            val rz = z0 * radialMod

            val x1 = rx * cosYaw + rz * sinYaw
            val z1 = -rx * sinYaw + rz * cosYaw
            val y2 = ry * cosPitch - z1 * sinPitch
            var z2 = ry * sinPitch + z1 * cosPitch

            var projX = x1
            var projY = y2
            var interactionGlow = 0f

            if (touchStr > 0.01f) {
                val dx = projX - tX
                val dy = projY - tY
                val distSq = dx * dx + dy * dy
                if (distSq < 0.86f) {
                    val falloff = exp(-distSq * 3.5f) * touchStr
                    val pull = falloff * 0.14f
                    projX -= dx * pull
                    projY -= dy * pull
                    z2 -= falloff * 0.18f
                    interactionGlow = max(interactionGlow, falloff * 0.85f)
                }
            }

            if (rippleActive) {
                val rdx = projX - rX
                val rdy = projY - rY
                val rDistSq = rdx * rdx + rdy * rdy
                val rDist = sqrt(rDistSq)
                val band = abs(rDist - rippleRad)
                if (band < 0.34f) {
                    val crest = cos((band / 0.34f) * HALF_PI)
                    val wavePush = crest * rippleFade * 0.14f
                    val invR = 1f / rDist.coerceAtLeast(0.06f)
                    projX += rdx * invR * wavePush
                    projY += rdy * invR * wavePush
                    z2 -= wavePush * 0.80f
                    interactionGlow = max(interactionGlow, crest * rippleFade)
                }
            }

            val clampedZ = z2.coerceIn(-1.6f, 2.0f)
            val perspective = 2.85f / (2.85f + clampedZ)
            val px = centerX + projX * baseRadius * perspective
            val py = centerY + projY * baseRadius * perspective

            val frontFactor = ((1f - z2) * 0.5f).coerceIn(0f, 1f)
            val contourRaw = 1f - abs(z2).coerceAtMost(1f)
            val contourFactor = contourRaw * contourRaw

            val shimmerWave = sin(twinkClk + ph * TWO_PI)
            val twinkle = if (twinkleArr[i] > 0f) 0.78f + 0.22f * shimmerWave else 1f
            val verticalGrade = ((1f - projY) * 0.5f).coerceIn(0f, 1f)
            val energyMix = (
                colorMixArr[i] * 0.36f +
                    verticalGrade * 0.22f +
                    contourFactor * 0.22f +
                    ((waveSignal + 1f) * 0.5f) * 0.20f +
                    interactionGlow * 0.52f +
                    successMixBoost
                ).coerceIn(0f, 1f)

            val cR: Float
            val cG: Float
            val cB: Float
            if (energyMix < 0.55f) {
                val t = energyMix * INV_055
                cR = pR + (sR - pR) * t
                cG = pG + (sG - pG) * t
                cB = pB + (sB - pB) * t
            } else {
                val t = (energyMix - 0.55f) * INV_045
                cR = sR + (hR - sR) * t
                cG = sG + (hG - sG) * t
                cB = sB + (hB - sB) * t
            }

            val depthAlpha = 0.14f + frontFactor * 0.64f + contourFactor * rimBoostFactor
            val waveBrightness = 0.86f + ((waveSignal + 1f) * 0.5f) * 0.24f
            val finalAlpha = (
                depthAlpha *
                    baseAlphaArr[i] *
                    twinkle *
                    waveBrightness *
                    brightness *
                    (audioSuccessBoost + interactionGlow * 0.36f)
                ).coerceIn(0.06f, 0.99f)

            val crystalRadius = baseSizeArr[i] * dpScale *
                (0.70f + perspective * 0.38f) *
                (1f + interactionGlow * 0.26f)
            val angle = baseAngleArr[i] + facetSpinBase * (if (i % 2 == 0) 1f else -0.75f)

            when (tierArr[i]) {
                CrystalTier.HeroGem -> {
                    val glintIntensity = if (glintArr[i] > 0f && frontFactor > 0.58f && shimmerWave > 0.55f) {
                        (shimmerWave - 0.55f) * 2.2f * glintArr[i]
                    } else {
                        0f
                    }
                    drawFacetedHeroCrystal(
                        native = native,
                        cx = px,
                        cy = py,
                        radius = crystalRadius,
                        angle = angle,
                        aspect = aspectArr[i],
                        kind = facetArr[i],
                        frontFactor = frontFactor,
                        alpha = finalAlpha,
                        cR = cR, cG = cG, cB = cB,
                        hR = hR, hG = hG, hB = hB,
                        glintIntensity = glintIntensity,
                    )
                }
                CrystalTier.MicroDiamond -> {
                    drawMiniDiamond(
                        native = native,
                        cx = px,
                        cy = py,
                        radius = crystalRadius,
                        angle = angle,
                        alpha = finalAlpha,
                        cR = cR, cG = cG, cB = cB,
                    )
                    if (frontFactor > 0.65f) {
                        fillPaint.color = packArgb((finalAlpha * 0.55f).coerceAtMost(0.78f), hR, hG, hB)
                        native.drawCircle(px - crystalRadius * 0.18f, py - crystalRadius * 0.18f, crystalRadius * 0.26f, fillPaint)
                    }
                }
                CrystalTier.DepthDust -> {
                    fillPaint.color = packArgb(finalAlpha, cR, cG, cB)
                    native.drawCircle(px, py, crystalRadius, fillPaint)
                }
            }
        }
    }

    private fun drawScatteredCrystals(
        native: Canvas,
        physics: OrbPhysicsEngine,
        meta: CrystalMeta,
        dpScale: Float,
        brightness: Float,
        pR: Float, pG: Float, pB: Float,
        sR: Float, sG: Float, sB: Float,
        hR: Float, hG: Float, hB: Float,
    ) {
        val sx = physics.sx
        val sy = physics.sy
        val sAngle = physics.sAngle
        val sScale = physics.sScale
        val sAlpha = physics.sAlpha
        val baseSizeArr = meta.baseSize
        val colorMixArr = meta.colorMix
        val tierArr = meta.tier
        val facetArr = meta.facetKind
        val aspectArr = meta.aspectRatio
        val glintArr = meta.glintWeight

        for (i in 0 until physics.count) {
            val px = sx[i]
            val py = sy[i]
            val ang = sAngle[i]

            // Tumbling crystals catch bright specular flashes as their angle sweeps past light source
            val catchLight = abs(cos(ang * 2f))
            val energyMix = (colorMixArr[i] * 0.52f + catchLight * 0.48f).coerceIn(0f, 1f)
            val cR: Float
            val cG: Float
            val cB: Float
            if (energyMix < 0.55f) {
                val t = energyMix * INV_055
                cR = pR + (sR - pR) * t
                cG = pG + (sG - pG) * t
                cB = pB + (sB - pB) * t
            } else {
                val t = (energyMix - 0.55f) * INV_045
                cR = sR + (hR - sR) * t
                cG = sG + (hG - sG) * t
                cB = sB + (hB - sB) * t
            }

            val alpha = (sAlpha[i] * (0.76f + catchLight * 0.30f) * brightness).coerceIn(0.22f, 0.99f)
            val radius = baseSizeArr[i] * dpScale * (0.74f + sScale[i] * 0.38f)

            when (tierArr[i]) {
                CrystalTier.HeroGem -> {
                    val glint = if (glintArr[i] > 0f && catchLight > 0.82f) (catchLight - 0.82f) * 5.2f else 0f
                    drawFacetedHeroCrystal(
                        native = native,
                        cx = px,
                        cy = py,
                        radius = radius,
                        angle = ang,
                        aspect = aspectArr[i],
                        kind = facetArr[i],
                        frontFactor = 0.82f,
                        alpha = alpha,
                        cR = cR, cG = cG, cB = cB,
                        hR = hR, hG = hG, hB = hB,
                        glintIntensity = glint,
                    )
                }
                CrystalTier.MicroDiamond -> {
                    drawMiniDiamond(native, px, py, radius, ang, alpha, cR, cG, cB)
                }
                CrystalTier.DepthDust -> {
                    fillPaint.color = packArgb(alpha * 0.88f, cR, cG, cB)
                    native.drawCircle(px, py, radius, fillPaint)
                }
            }
        }
    }

    /**
     * Draws a high-graphics cut gemstone crystal with zero allocations:
     * 1) Soft outer crystal luminescence glow (front gems)
     * 2) Translucent multi-vertex faceted body (Diamond / Hex Prism / Shard)
     * 3) Lit upper-left specular reflection sub-facet
     * 4) Crisp bright rim edge + optional 4-point starburst glint cross
     */
    private fun drawFacetedHeroCrystal(
        native: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        angle: Float,
        aspect: Float,
        kind: CrystalFacetKind,
        frontFactor: Float,
        alpha: Float,
        cR: Float, cG: Float, cB: Float,
        hR: Float, hG: Float, hB: Float,
        glintIntensity: Float,
    ) {
        if (frontFactor > 0.46f) {
            fillPaint.color = packArgb((alpha * 0.19f).coerceAtMost(0.32f), cR, cG, cB)
            native.drawCircle(cx, cy, radius * 2.05f, fillPaint)
        }

        val ux = cos(angle)
        val uy = sin(angle)
        val vx = -uy
        val vy = ux

        bodyPath.rewind()
        facetPath.rewind()

        when (kind) {
            CrystalFacetKind.CutDiamond -> {
                val topLen = radius * 1.28f
                val botLen = radius * 1.06f
                val sideLen = radius * aspect
                val x0 = cx + ux * topLen; val y0 = cy + uy * topLen
                val x1 = cx + vx * sideLen; val y1 = cy + vy * sideLen
                val x2 = cx - ux * botLen; val y2 = cy - uy * botLen
                val x3 = cx - vx * sideLen; val y3 = cy - vy * sideLen

                bodyPath.moveTo(x0, y0)
                bodyPath.lineTo(x1, y1)
                bodyPath.lineTo(x2, y2)
                bodyPath.lineTo(x3, y3)
                bodyPath.close()

                // Bright upper specular facet
                facetPath.moveTo(x0, y0)
                facetPath.lineTo(x1, y1)
                facetPath.lineTo(cx, cy)
                facetPath.lineTo(x3, y3)
                facetPath.close()
            }

            CrystalFacetKind.HexPrism -> {
                val len = radius * 1.18f
                val midX = radius * 0.56f
                val midY = radius * aspect
                val x0 = cx + ux * len; val y0 = cy + uy * len
                val x1 = cx + ux * midX + vx * midY; val y1 = cy + uy * midX + vy * midY
                val x2 = cx - ux * midX + vx * midY; val y2 = cy - uy * midX + vy * midY
                val x3 = cx - ux * len; val y3 = cy - uy * len
                val x4 = cx - ux * midX - vx * midY; val y4 = cy - uy * midX - vy * midY
                val x5 = cx + ux * midX - vx * midY; val y5 = cy + uy * midX - vy * midY

                bodyPath.moveTo(x0, y0)
                bodyPath.lineTo(x1, y1)
                bodyPath.lineTo(x2, y2)
                bodyPath.lineTo(x3, y3)
                bodyPath.lineTo(x4, y4)
                bodyPath.lineTo(x5, y5)
                bodyPath.close()

                // Upper crown prism reflection
                facetPath.moveTo(x0, y0)
                facetPath.lineTo(x1, y1)
                facetPath.lineTo(cx, cy)
                facetPath.lineTo(x5, y5)
                facetPath.close()
            }

            CrystalFacetKind.CrystalShard -> {
                val tipLen = radius * 1.54f
                val tailLen = radius * 1.22f
                val sideLen = radius * aspect
                val x0 = cx + ux * tipLen; val y0 = cy + uy * tipLen
                val x1 = cx + ux * (radius * 0.22f) + vx * sideLen; val y1 = cy + uy * (radius * 0.22f) + vy * sideLen
                val x2 = cx - ux * tailLen; val y2 = cy - uy * tailLen
                val x3 = cx - ux * (radius * 0.14f) - vx * sideLen; val y3 = cy - uy * (radius * 0.14f) - vy * sideLen

                bodyPath.moveTo(x0, y0)
                bodyPath.lineTo(x1, y1)
                bodyPath.lineTo(x2, y2)
                bodyPath.lineTo(x3, y3)
                bodyPath.close()

                // Sleek longitudinal light bevel
                facetPath.moveTo(x0, y0)
                facetPath.lineTo(x1, y1)
                facetPath.lineTo(x2, y2)
                facetPath.lineTo(cx, cy)
                facetPath.close()
            }
        }

        // Main translucent gem body
        fillPaint.color = packArgb(alpha * 0.88f, cR, cG, cB)
        native.drawPath(bodyPath, fillPaint)

        // Bright specular reflection facet (blended toward crisp highlight white)
        val specR = hR + (255f - hR) * 0.45f
        val specG = hG + (255f - hG) * 0.45f
        val specB = hB + (255f - hB) * 0.45f
        fillPaint.color = packArgb((alpha * (0.34f + frontFactor * 0.34f)).coerceAtMost(0.86f), specR, specG, specB)
        native.drawPath(facetPath, fillPaint)

        // Razor-thin crystalline rim highlight on front-facing gems
        if (frontFactor > 0.50f && radius > 2.6f) {
            edgePaint.color = packArgb((alpha * 0.56f).coerceAtMost(0.75f), specR, specG, specB)
            native.drawPath(bodyPath, edgePaint)
        }

        // Crisp 4-point starburst diamond sparkle when light catches the gem
        if (glintIntensity > 0.08f) {
            val arm = radius * (1.55f + glintIntensity * 0.95f)
            glintPaint.color = packArgb((glintIntensity * 0.88f).coerceAtMost(0.95f), 255f, 255f, 255f)
            native.drawLine(cx - arm, cy, cx + arm, cy, glintPaint)
            native.drawLine(cx, cy - arm, cx, cy + arm, glintPaint)
        }
    }

    private fun drawMiniDiamond(
        native: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        angle: Float,
        alpha: Float,
        cR: Float, cG: Float, cB: Float,
    ) {
        val ux = cos(angle) * radius * 1.18f
        val uy = sin(angle) * radius * 1.18f
        val vx = -sin(angle) * radius * 0.68f
        val vy = cos(angle) * radius * 0.68f

        bodyPath.rewind()
        bodyPath.moveTo(cx + ux, cy + uy)
        bodyPath.lineTo(cx + vx, cy + vy)
        bodyPath.lineTo(cx - ux, cy - uy)
        bodyPath.lineTo(cx - vx, cy - vy)
        bodyPath.close()

        fillPaint.color = packArgb(alpha, cR, cG, cB)
        native.drawPath(bodyPath, fillPaint)
    }

    private fun obtainHaloPaint(
        radius: Float,
        pR: Float, pG: Float, pB: Float,
        sR: Float, sG: Float, sB: Float,
        haloAlpha: Float,
    ): Paint {
        val safeR = radius.coerceAtLeast(4f)
        val rKey = (safeR * 0.4f).toInt()
        val cKey = quantizeColorKey(pR, pG, pB, haloAlpha) xor (quantizeColorKey(sR, sG, sB, haloAlpha) shl 1)
        if (rKey != haloRadiusKey || cKey != haloColorKey) {
            haloRadiusKey = rKey
            haloColorKey = cKey
            haloColors[0] = packArgb((haloAlpha * 0.24f).coerceIn(0f, 0.35f), pR, pG, pB)
            haloColors[1] = packArgb((haloAlpha * 0.46f).coerceIn(0f, 0.55f), pR, pG, pB)
            haloColors[2] = packArgb((haloAlpha * 0.24f).coerceIn(0f, 0.35f), sR, sG, sB)
            haloColors[3] = 0x00000000
            haloPaint.shader = RadialGradient(0f, 0f, safeR, haloColors, haloStops, Shader.TileMode.CLAMP)
        }
        return haloPaint
    }

    private fun obtainTouchGlowPaint(
        radius: Float,
        hR: Float, hG: Float, hB: Float,
        sR: Float, sG: Float, sB: Float,
        strength: Float,
    ): Paint {
        val safeR = radius.coerceAtLeast(4f)
        val rKey = (safeR * 0.4f).toInt()
        val cKey = quantizeColorKey(hR, hG, hB, strength)
        if (rKey != touchRadiusKey || cKey != touchColorKey) {
            touchRadiusKey = rKey
            touchColorKey = cKey
            touchColors[0] = packArgb((strength * 0.26f).coerceIn(0f, 0.35f), hR, hG, hB)
            touchColors[1] = packArgb((strength * 0.11f).coerceIn(0f, 0.20f), sR, sG, sB)
            touchColors[2] = 0x00000000
            touchGlowPaint.shader = RadialGradient(0f, 0f, safeR, touchColors, touchStops, Shader.TileMode.CLAMP)
        }
        return touchGlowPaint
    }

    private fun obtainRimPaint(
        radius: Float,
        hR: Float, hG: Float, hB: Float,
        rimAlpha: Float,
    ): Paint {
        val safeR = radius.coerceAtLeast(4f)
        val rKey = (safeR * 0.4f).toInt()
        val cKey = quantizeColorKey(hR, hG, hB, rimAlpha)
        if (rKey != rimRadiusKey || cKey != rimColorKey) {
            rimRadiusKey = rKey
            rimColorKey = cKey
            rimColors[0] = 0x00000000
            rimColors[1] = 0x00000000
            rimColors[2] = packArgb(rimAlpha.coerceIn(0f, 0.45f), hR, hG, hB)
            rimColors[3] = 0x00000000
            rimPaint.shader = RadialGradient(0f, 0f, safeR, rimColors, rimStops, Shader.TileMode.CLAMP)
        }
        return rimPaint
    }

    private fun quantizeColorKey(r: Float, g: Float, b: Float, a: Float): Int {
        val rq = (r.toInt() shr 3) and 0x1F
        val gq = (g.toInt() shr 3) and 0x1F
        val bq = (b.toInt() shr 3) and 0x1F
        val aq = ((a * 48f).toInt().coerceIn(0, 63))
        return (aq shl 15) or (rq shl 10) or (gq shl 5) or bq
    }

    private fun packArgb(a: Float, r: Float, g: Float, b: Float): Int {
        val ai = (a * 255f).toInt().coerceIn(0, 255)
        val ri = r.toInt().coerceIn(0, 255)
        val gi = g.toInt().coerceIn(0, 255)
        val bi = b.toInt().coerceIn(0, 255)
        return (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    private fun computeHeartbeatPulse(clockSec: Float): Float {
        val cycle = (clockSec % 1.28f) / 1.28f
        val lub = exp(-((cycle - 0.12f) * (cycle - 0.12f)) / 0.0020f)
        val dub = exp(-((cycle - 0.26f) * (cycle - 0.26f)) / 0.0017f) * 0.80f
        return (lub + dub).coerceIn(0f, 1.15f)
    }

    companion object {
        private const val TWO_PI = (PI * 2.0).toFloat()
        private const val HALF_PI = (PI * 0.5).toFloat()
        private const val INV_055 = 1f / 0.55f
        private const val INV_045 = 1f / 0.45f
    }
}

internal class VerticalWisps(
    val count: Int,
    val xSpread: FloatArray,
    val direction: FloatArray,
    val speed: FloatArray,
    val phase: FloatArray,
    val size: FloatArray,
    val colorMix: FloatArray,
) {
    companion object {
        fun create(count: Int): VerticalWisps {
            val xSpread = FloatArray(count)
            val direction = FloatArray(count)
            val speed = FloatArray(count)
            val phase = FloatArray(count)
            val size = FloatArray(count)
            val colorMix = FloatArray(count)

            for (i in 0 until count) {
                val h1 = OrbShapeLibrary.hashFloat(7000 + i * 3)
                val h2 = OrbShapeLibrary.hashFloat(7001 + i * 3)
                val h3 = OrbShapeLibrary.hashFloat(7002 + i * 3)
                xSpread[i] = (h1 - 0.5f) * 2f
                direction[i] = if (i % 2 == 0) -1f else 1f
                speed[i] = 0.14f + h2 * 0.14f
                phase[i] = h3
                size[i] = 1.05f + h2 * 1.15f
                colorMix[i] = h1
            }
            return VerticalWisps(count, xSpread, direction, speed, phase, size, colorMix)
        }
    }
}
