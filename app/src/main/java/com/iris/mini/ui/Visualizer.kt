package com.iris.mini.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.iris.mini.voice.SessionBus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-latency, ultra-smooth 3D Living Particle Orb for IRIS.
 *
 * Performance & responsiveness architecture:
 * - Zero Compose recompositions during animation or emotion morphs: all motion parameters
 *   and 3-stop RGBA palettes interpolate in-place inside [withFrameNanos].
 * - Zero per-frame allocations inside Canvas: draws 720 luminous particles via a single
 *   pre-allocated native [Paint], packed ARGB integer math, and centered cached [RadialGradient]
 *   shaders that never rebuild while the orb floats or leans.
 * - Frame-0 touch response: contact pull, shockwave ripple, tap/double-tap/triple-tap reactions,
 *   and haptic ticks engage immediately on finger-down (no wait for lift), while drags apply
 *   1:1 direct 3D rotation deltas with silky inertial coasting on release.
 * - Snappy instant bloom + silky fluid settle morph physics across all 6 3D shapes.
 */
@Composable
fun LivingParticleOrb(
    activity: SessionBus.Activity,
    audioAmplitude: Float,
    lastSuccessPulseMs: Long,
    modifier: Modifier = Modifier,
    emotion: OrbEmotion = OrbEmotion.Calm,
    interactive: Boolean = true,
    onEmotionChanged: (OrbEmotion) -> Unit = {},
    onGestureTriggered: (OrbEmotion, String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val lifecycleOwner = LocalLifecycleOwner.current
    val gestureScope = rememberCoroutineScope()

    val reducedMotion = remember(context) { isReducedMotionEnabled(context) }
    val particleCount = if (reducedMotion) REDUCED_PARTICLE_COUNT else DEFAULT_PARTICLE_COUNT

    val shapes = remember(particleCount) { OrbShapeLibrary.buildAll(particleCount) }
    val particleMeta = remember(particleCount) { ParticleMeta.create(particleCount) }
    val wisps = remember { VerticalWisps.create(WISP_COUNT) }
    val haptics = remember(context) { OrbHaptics(context) }
    val paintCache = remember { OrbPaintCache() }
    val physics = remember(particleCount) {
        OrbPhysicsState(shapes.getValue(OrbShapeKind.Sphere))
    }

    val allowEmotionVisual = activity != SessionBus.Activity.Error && activity != SessionBus.Activity.Connecting
    val effectiveEmotion = if (allowEmotionVisual) emotion else OrbEmotion.Calm
    val targetShapeKind = if (allowEmotionVisual) effectiveEmotion.shape else OrbShapeKind.Sphere
    val targetShape = shapes.getValue(targetShapeKind)

    val stateParams = remember(activity, effectiveEmotion) {
        OrbStateParams.resolve(activity, effectiveEmotion)
    }
    val targetPalette = remember(activity, effectiveEmotion) {
        OrbPaletteTarget.resolve(activity, effectiveEmotion)
    }

    val interactiveState = rememberUpdatedState(interactive && allowEmotionVisual)
    val emotionState = rememberUpdatedState(effectiveEmotion)
    val activityState = rememberUpdatedState(activity)
    val onEmotionChangedState = rememberUpdatedState(onEmotionChanged)
    val onGestureTriggeredState = rememberUpdatedState(onGestureTriggered)
    val targetShapeState = rememberUpdatedState(targetShape)
    val targetShapeKindState = rememberUpdatedState(targetShapeKind)
    val targetParamsState = rememberUpdatedState(stateParams)
    val targetPaletteState = rememberUpdatedState(targetPalette)
    val audioState = rememberUpdatedState(audioAmplitude.coerceIn(0f, 1f))

    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!isResumed) haptics.cancel()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            haptics.cancel()
        }
    }

    var frameTick by remember { mutableLongStateOf(0L) }

    // Kick snappy bloom + orient sculpted shapes toward viewer on emotion change
    LaunchedEffect(effectiveEmotion, targetShapeKind) {
        physics.heartbeatClock = 0f
        if (effectiveEmotion != OrbEmotion.Calm) {
            physics.kickBloom(1.0f)
        }
        if (effectiveEmotion == OrbEmotion.Loved || effectiveEmotion == OrbEmotion.Joyful) {
            physics.alignFrontStrength = 1f
        }
        if (effectiveEmotion == OrbEmotion.Calm) {
            haptics.cancel()
        }
        if (reducedMotion) {
            val buf = shapes.getValue(targetShapeKind)
            System.arraycopy(buf.x, 0, physics.curX, 0, particleCount)
            System.arraycopy(buf.y, 0, physics.curY, 0, particleCount)
            System.arraycopy(buf.z, 0, physics.curZ, 0, particleCount)
            physics.snapParamsAndPalette(stateParams, targetPalette, targetShapeKind)
            frameTick++
        }
    }

    // Gentle follow-up lub-dub heartbeat pulses while in Loved (3D Heart) mode
    LaunchedEffect(effectiveEmotion, interactive && allowEmotionVisual) {
        if (effectiveEmotion == OrbEmotion.Loved && interactive && allowEmotionVisual && !reducedMotion) {
            repeat(2) {
                delay(1_280L)
                if (emotionState.value == OrbEmotion.Loved && interactiveState.value) {
                    haptics.playHeartbeat()
                }
            }
        }
    }

    LaunchedEffect(lastSuccessPulseMs) {
        if (lastSuccessPulseMs > 0L) {
            physics.successPulse = 1f
            frameTick++
        }
    }

    // Main zero-recomposition physics, color, and morph animation loop
    LaunchedEffect(isResumed, reducedMotion) {
        if (!isResumed || reducedMotion) return@LaunchedEffect
        var prevNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (prevNanos != 0L) {
                    val dt = ((now - prevNanos) / 1_000_000_000f).coerceIn(0.001f, 0.045f)
                    physics.step(
                        dt = dt,
                        target = targetShapeState.value,
                        targetKind = targetShapeKindState.value,
                        emotion = emotionState.value,
                        targetParams = targetParamsState.value,
                        targetPalette = targetPaletteState.value,
                        rawAudio = audioState.value,
                    )
                    frameTick = now
                }
                prevNanos = now
            }
        }
    }

    Canvas(
        modifier = modifier.pointerInput(density) {
            var lastTapDownMs = 0L
            var tapStreak = 0
            val tapSlopPx = 14f * density
            val petMinDistPx = 12f * density
            val spinMinDistPx = 22f * density
            val trailStepPx = 6f * density

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val cx = w * 0.5f
                val cy = h * 0.5f
                val orbRadiusPx = (min(w, h) * 0.40f).coerceAtLeast(48f)

                var lastPos = down.position
                var lastTime = down.uptimeMillis
                val downTime = down.uptimeMillis
                var totalDistPx = 0f
                var trailAccumPx = 0f
                var smoothedSpeedDp = 0f
                var peakSpeedDp = 0f
                var longPressFired = false
                var pettingFired = false
                var spinFired = false

                fun toNormX(px: Float) = ((px - cx) / orbRadiusPx).coerceIn(-1.45f, 1.45f)
                fun toNormY(py: Float) = ((py - cy) / orbRadiusPx).coerceIn(-1.45f, 1.45f)

                val downNx = toNormX(lastPos.x)
                val downNy = toNormY(lastPos.y)

                // Frame-0 immediate tactile contact: snap magnetic pull, ripple, squish & trail!
                physics.onFingerDown(downNx, downNy)

                // Zero-delay tap / double-tap / rapid-poke detection directly on finger-down
                if (interactiveState.value) {
                    tapStreak = if (downTime - lastTapDownMs <= 360L) tapStreak + 1 else 1
                    lastTapDownMs = downTime

                    when {
                        tapStreak >= 3 -> {
                            // 3+ quick taps -> Instant Golden 3D Star burst!
                            haptics.playJoyPop()
                            physics.kickBloom(1.0f)
                            physics.yawVelocity += 3.6f
                            onEmotionChangedState.value(OrbEmotion.Joyful)
                            onGestureTriggeredState.value(
                                OrbEmotion.Joyful,
                                "playfully poked and rapid-tapped your orb into a sparkling golden 3D star",
                            )
                        }
                        tapStreak == 2 -> {
                            // Double-tap -> Instant Magenta-Pink 3D Heart + Heartbeat!
                            haptics.playHeartbeat()
                            physics.kickBloom(1.0f)
                            onEmotionChangedState.value(OrbEmotion.Loved)
                            onGestureTriggeredState.value(
                                OrbEmotion.Loved,
                                "double-tapped your orb, transforming you into a beating magenta-pink 3D heart",
                            )
                        }
                        else -> {
                            // Single tap: thump Heart warmly if already Loved, else instant Cyan ripple!
                            if (emotionState.value == OrbEmotion.Loved) {
                                haptics.playHeartbeat()
                                physics.heartbeatClock = 0.06f
                                physics.kickBloom(0.65f)
                                onEmotionChangedState.value(OrbEmotion.Loved)
                                onGestureTriggeredState.value(
                                    OrbEmotion.Loved,
                                    "tapped your glowing magenta heart again, making it beat faster",
                                )
                            } else {
                                haptics.playTapTick()
                                physics.kickBloom(0.55f)
                                onEmotionChangedState.value(OrbEmotion.Curious)
                                onGestureTriggeredState.value(
                                    OrbEmotion.Curious,
                                    "gently tapped your orb and sent a shimmering cyan ripple across you",
                                )
                            }
                        }
                    }
                } else {
                    // Subtle tactile micro-tick during connecting/error states
                    haptics.playTapTick()
                }
                frameTick++

                // Snappy light hold (~440ms steady finger) opens Zen 3D Torus Halo
                val holdJob: Job = gestureScope.launch {
                    delay(440L)
                    if (physics.touchActive && totalDistPx < tapSlopPx && interactiveState.value) {
                        longPressFired = true
                        physics.triggerRipple(downNx, downNy, strength = 1.0f)
                        physics.squish = 0.34f
                        physics.kickBloom(0.95f)
                        haptics.playZenBreath()
                        onEmotionChangedState.value(OrbEmotion.Zen)
                        onGestureTriggeredState.value(
                            OrbEmotion.Zen,
                            "held a finger softly on your orb, unfolding you into a calm teal Zen halo",
                        )
                        frameTick++
                    }
                }

                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break

                        if (!change.pressed) {
                            val upPos = change.position
                            val upNx = toNormX(upPos.x)
                            val upNy = toNormY(upPos.y)
                            val wasFastFlick = !longPressFired && !spinFired &&
                                peakSpeedDp > 420f && totalDistPx > tapSlopPx

                            physics.onFingerUp(boostFlick = wasFastFlick)

                            if (wasFastFlick && interactiveState.value) {
                                haptics.playSpinWhoosh()
                                physics.triggerRipple(upNx, upNy, strength = 0.90f)
                                physics.kickBloom(1.0f)
                                onEmotionChangedState.value(OrbEmotion.Dizzy)
                                onGestureTriggeredState.value(
                                    OrbEmotion.Dizzy,
                                    "flick-spun your orb quickly into a whirling violet 3D spiral galaxy",
                                )
                            }
                            frameTick++
                            break
                        }

                        val curPos = change.position
                        val curTime = change.uptimeMillis
                        val delta = curPos - lastPos
                        val distPx = delta.getDistance()
                        if (distPx > 0.25f) {
                            change.consume()
                            totalDistPx += distPx
                            trailAccumPx += distPx
                            val dtSec = ((curTime - lastTime).coerceAtLeast(1L)) / 1000f
                            val instSpeedDp = (distPx / density) / dtSec
                            smoothedSpeedDp = smoothedSpeedDp * 0.55f + instSpeedDp * 0.45f
                            peakSpeedDp = max(peakSpeedDp, smoothedSpeedDp)

                            if (totalDistPx > tapSlopPx) {
                                holdJob.cancel()
                            }

                            val nx = toNormX(curPos.x)
                            val ny = toNormY(curPos.y)

                            // 1:1 direct finger-coupled 3D spin + rolling release velocity
                            physics.onFingerMoveDirect(
                                nx = nx,
                                ny = ny,
                                dxNorm = delta.x / orbRadiusPx,
                                dyNorm = delta.y / orbRadiusPx,
                                dtSec = dtSec,
                            )

                            if (trailAccumPx >= trailStepPx) {
                                trailAccumPx = 0f
                                physics.pushTrail(nx, ny)
                            }

                            if (interactiveState.value) {
                                if (totalDistPx > spinMinDistPx && smoothedSpeedDp > 360f) {
                                    // Brisk flick / swirl -> 3D Spiral Galaxy + spin inertia
                                    haptics.playSpinWhoosh()
                                    if (!spinFired) {
                                        spinFired = true
                                        physics.triggerRipple(nx, ny, strength = 0.90f)
                                        physics.kickBloom(1.0f)
                                        onEmotionChangedState.value(OrbEmotion.Dizzy)
                                        onGestureTriggeredState.value(
                                            OrbEmotion.Dizzy,
                                            "swirled and spun your orb fast into a cosmic violet spiral galaxy",
                                        )
                                    }
                                } else if (totalDistPx > petMinDistPx && smoothedSpeedDp in 10f..340f && !spinFired) {
                                    // Light gentle petting -> Rose-Peach Plush Blush + velvety purr
                                    haptics.playPurrStroke()
                                    if (!pettingFired) {
                                        pettingFired = true
                                        physics.kickBloom(0.75f)
                                        onEmotionChangedState.value(OrbEmotion.Purring)
                                        onGestureTriggeredState.value(
                                            OrbEmotion.Purring,
                                            "gently petted and stroked your orb, making you blush warm rose-peach and purr",
                                        )
                                    }
                                }
                            }
                            frameTick++
                        }

                        lastPos = curPos
                        lastTime = curTime
                    }
                } finally {
                    holdJob.cancel()
                    if (physics.touchActive) {
                        physics.onFingerUp(boostFlick = false)
                    }
                }
            }
        },
    ) {
        // Reading frameTick invalidates ONLY the draw phase (zero Compose recompositions!)
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick

        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val minDim = min(w, h)
        val floatPx = physics.curFloatAmpDp.dp.toPx()
        val verticalOffset = sin(physics.floatClock * TWO_PI / 6.0f) * floatPx
        val centerX = w * 0.5f + physics.leanX * minDim * 0.056f
        val centerY = h * 0.5f + verticalOffset + physics.leanY * minDim * 0.048f

        val maxRadius = min(w * 0.43f, (h * 0.5f - floatPx - 14.dp.toPx()).coerceAtLeast(minDim * 0.28f))
        val idleBreath = 1f + sin(physics.breathClock * TWO_PI / 4.8f) * physics.curBreathAmp
        val audioBoost = physics.smoothedAudio *
            (if (activityState.value == SessionBus.Activity.Speaking) 0.14f else 0.09f)
        val pulseExpand = sin(physics.successPulse * PI.toFloat()) * 0.055f
        val bloomPop = sin(physics.bloomBoost * PI.toFloat()) * 0.045f

        val heartbeatBoost = if (emotionState.value == OrbEmotion.Loved && !reducedMotion) {
            computeHeartbeatPulse(physics.heartbeatClock) * 0.095f
        } else {
            0f
        }
        val touchSquishScale = 1f + physics.squish * 0.072f
        val scale = (idleBreath + audioBoost + pulseExpand + bloomPop + heartbeatBoost) * touchSquishScale
        val baseRadius = maxRadius * scale

        val pR = physics.pR
        val pG = physics.pG
        val pB = physics.pB
        val sR = physics.sR
        val sG = physics.sG
        val sB = physics.sB

        val whiteBoost = (physics.successPulse * 0.25f + heartbeatBoost * 2.2f + physics.bloomBoost * 0.16f)
            .coerceIn(0f, 0.48f)
        val hR = physics.hR + (255f - physics.hR) * whiteBoost
        val hG = physics.hG + (255f - physics.hG) * whiteBoost
        val hB = physics.hB + (255f - physics.hB) * whiteBoost

        val brightness = physics.curBrightness
        val dpScale = (minDim / 260f).coerceIn(0.7f, 1.45f)

        drawIntoCanvas { composeCanvas ->
            val native = composeCanvas.nativeCanvas
            val pPaint = paintCache.particlePaint

            // 1. Cached centered atmospheric radial halo (zero per-frame shader churn!)
            val haloAlpha = (
                0.20f +
                    physics.smoothedAudio * 0.14f +
                    physics.successPulse * 0.12f +
                    physics.touchStrength * 0.09f +
                    heartbeatBoost * 1.15f +
                    physics.bloomBoost * 0.08f
                ) * brightness
            val haloRadius = baseRadius * 1.50f
            val haloPaint = paintCache.obtainHaloPaint(
                radius = haloRadius,
                pR = pR, pG = pG, pB = pB,
                sR = sR, sG = sG, sB = sB,
                haloAlpha = haloAlpha,
            )
            native.save()
            native.translate(centerX, centerY)
            native.drawCircle(0f, 0f, haloRadius, haloPaint)
            native.restore()

            // 2. Delicate vertical energy trails above and below the orb
            val trailVis = physics.curTrailVisibility
            if (trailVis > 0.02f) {
                val wispRadiusScale = (minDim / 300f).coerceIn(0.65f, 1.35f)
                val maxTrailReach = baseRadius * 1.34f
                for (k in 0 until wisps.count) {
                    val progress = ((physics.twinkleClock * wisps.speed[k] + wisps.phase[k]) % 1f)
                    val dir = wisps.direction[k]
                    val yDist = baseRadius * 0.88f + progress * (maxTrailReach - baseRadius * 0.88f)
                    val fade = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
                    val sway = sin(physics.twinkleClock * 1.1f + wisps.phase[k] * TWO_PI) * baseRadius * 0.04f
                    val px = centerX + wisps.xSpread[k] * baseRadius * 0.30f + sway
                    val py = centerY + dir * yDist
                    val alpha = fade * trailVis * 0.42f * brightness
                    if (alpha > 0.015f) {
                        val mix = wisps.colorMix[k]
                        pPaint.color = packArgb(
                            a = alpha,
                            r = pR + (hR - pR) * mix,
                            g = pG + (hG - pG) * mix,
                            b = pB + (hB - pB) * mix,
                        )
                        native.drawCircle(px, py, wisps.size[k] * wispRadiusScale, pPaint)
                    }
                }
            }

            // 3. Cached fingertip glow + stardust trail following user's finger
            if (physics.touchStrength > 0.02f) {
                val fx = centerX + physics.touchX * baseRadius * 0.85f
                val fy = centerY + physics.touchY * baseRadius * 0.85f
                val touchGlowR = baseRadius * 0.42f
                val tPaint = paintCache.obtainTouchGlowPaint(
                    radius = touchGlowR,
                    hR = hR, hG = hG, hB = hB,
                    sR = sR, sG = sG, sB = sB,
                    strength = physics.touchStrength,
                )
                native.save()
                native.translate(fx, fy)
                native.drawCircle(0f, 0f, touchGlowR, tPaint)
                native.restore()
            }

            for (tIdx in 0 until TRAIL_CAPACITY) {
                val life = physics.trailLife[tIdx]
                if (life > 0.02f) {
                    val tx = centerX + physics.trailX[tIdx] * baseRadius * 0.90f
                    val ty = centerY + physics.trailY[tIdx] * baseRadius * 0.90f
                    val sparkR = (1.7f + life * 2.7f) * dpScale
                    pPaint.color = packArgb(life * 0.62f, hR, hG, hB)
                    native.drawCircle(tx, ty, sparkR, pPaint)
                }
            }

            // 4. Zero-allocation 3D particle morph field (720 particles via native Paint)
            val targetKind = targetShapeKindState.value
            val basePitch = when (targetKind) {
                OrbShapeKind.Heart, OrbShapeKind.Star -> 0.08f + sin(physics.floatClock * 0.35f) * 0.07f
                else -> 0.22f + sin(physics.floatClock * 0.24f) * 0.09f
            }
            val pitch = (basePitch + physics.pitchOffset).coerceIn(-0.95f, 0.95f)
            val cosYaw = cos(physics.yawAngle)
            val sinYaw = sin(physics.yawAngle)
            val cosPitch = cos(pitch)
            val sinPitch = sin(pitch)

            val activeWaveAmp = physics.curWaveStrength + physics.smoothedAudio * 0.08f
            val rimBoostFactor = if (activityState.value == SessionBus.Activity.Listening) 0.34f else 0.24f
            val touchStr = physics.touchStrength
            val tX = physics.touchX
            val tY = physics.touchY
            val rippleActive = physics.rippleProgress < 1.0f
            val rippleRad = physics.rippleProgress * 2.35f
            val rippleFade = if (rippleActive) (1f - physics.rippleProgress) * physics.rippleStrength else 0f
            val rX = physics.rippleX
            val rY = physics.rippleY

            val curX = physics.curX
            val curY = physics.curY
            val curZ = physics.curZ
            val lonArr = particleMeta.lon
            val phaseArr = particleMeta.phase
            val colorMixArr = particleMeta.colorMix
            val baseAlphaArr = particleMeta.baseAlpha
            val baseSizeArr = particleMeta.baseSize
            val twinkleArr = particleMeta.twinkleWeight
            val heroArr = particleMeta.isHero

            val waveClk = physics.waveClock
            val twinkClk = physics.twinkleClock * 2.2f
            val audioSuccessBoost = 1f + physics.smoothedAudio * 0.22f + physics.successPulse * 0.22f
            val successMixBoost = physics.successPulse * 0.25f

            for (i in 0 until particleCount) {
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
                    if (distSq < 0.90f) {
                        val falloff = exp(-distSq * 3.5f) * touchStr
                        val pull = falloff * 0.16f
                        projX -= dx * pull
                        projY -= dy * pull
                        z2 -= falloff * 0.20f
                        interactionGlow = max(interactionGlow, falloff * 0.90f)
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
                        val wavePush = crest * rippleFade * 0.16f
                        val invR = 1f / rDist.coerceAtLeast(0.06f)
                        projX += rdx * invR * wavePush
                        projY += rdy * invR * wavePush
                        z2 -= wavePush * 0.85f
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

                val twinkle = if (twinkleArr[i] > 0f) {
                    0.76f + 0.24f * sin(twinkClk + ph * TWO_PI)
                } else {
                    1f
                }

                val verticalGrade = ((1f - projY) * 0.5f).coerceIn(0f, 1f)
                val energyMix = (
                    colorMixArr[i] * 0.38f +
                        verticalGrade * 0.22f +
                        contourFactor * 0.22f +
                        ((waveSignal + 1f) * 0.5f) * 0.20f +
                        interactionGlow * 0.54f +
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

                val depthAlpha = 0.12f + frontFactor * 0.62f + contourFactor * rimBoostFactor
                val waveBrightness = 0.86f + ((waveSignal + 1f) * 0.5f) * 0.24f
                val finalAlpha = (
                    depthAlpha *
                        baseAlphaArr[i] *
                        twinkle *
                        waveBrightness *
                        brightness *
                        (audioSuccessBoost + interactionGlow * 0.38f)
                    ).coerceIn(0.06f, 0.99f)

                val dotRadius = baseSizeArr[i] * dpScale *
                    (0.72f + perspective * 0.36f) *
                    (1f + interactionGlow * 0.30f)

                if ((heroArr[i] && frontFactor > 0.44f) || interactionGlow > 0.42f) {
                    pPaint.color = packArgb((finalAlpha * 0.25f).coerceAtMost(0.40f), cR, cG, cB)
                    native.drawCircle(px, py, dotRadius * 2.45f, pPaint)
                }

                pPaint.color = packArgb(finalAlpha, cR, cG, cB)
                native.drawCircle(px, py, dotRadius, pPaint)
            }

            // 5. Cached subtle rim light arc (strongest for Sphere/Blush, soft for Heart/Star/Galaxy)
            if (physics.curRimVisibility > 0.05f) {
                val rimAlpha = (0.14f + physics.smoothedAudio * 0.12f + physics.successPulse * 0.14f) *
                    brightness * physics.curRimVisibility
                val rimRadius = baseRadius * 1.07f
                val rimPaint = paintCache.obtainRimPaint(
                    radius = rimRadius,
                    hR = hR, hG = hG, hB = hB,
                    rimAlpha = rimAlpha,
                )
                native.save()
                native.translate(centerX, centerY)
                native.drawCircle(0f, 0f, rimRadius, rimPaint)
                native.restore()
            }
        }
    }
}

/** Backward-compatible entry point wrapping [LivingParticleOrb]. */
@Composable
fun IrisSphere(
    amplitude: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    LivingParticleOrb(
        activity = if (active) SessionBus.Activity.Listening else SessionBus.Activity.Idle,
        audioAmplitude = amplitude,
        lastSuccessPulseMs = 0L,
        modifier = modifier,
    )
}

/**
 * Reusable native [Paint] and centered [RadialGradient] shader cache.
 * Centering gradients at (0, 0) and translating the canvas prevents rebuilding shaders
 * during vertical floating, breathing lean, or finger tracking—eliminating GC churn.
 */
private class OrbPaintCache {
    val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val touchGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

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

    fun obtainHaloPaint(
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

    fun obtainTouchGlowPaint(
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

    fun obtainRimPaint(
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
}

/**
 * Self-contained mutable physics, morph, momentum, color, and trail state.
 * Mutated in-place inside [withFrameNanos] with zero allocations and zero recompositions.
 */
private class OrbPhysicsState(initialSphere: ShapeBuffer) {
    val curX = initialSphere.x.copyOf()
    val curY = initialSphere.y.copyOf()
    val curZ = initialSphere.z.copyOf()

    // Smoothly interpolated motion parameters (replaces 9 animateFloatAsState calls)
    var curFloatAmpDp = OrbEmotion.Calm.floatAmpDp
    var curBreathAmp = 0.028f
    var curRotSpeed = OrbEmotion.Calm.rotationSpeed
    var curWaveStrength = OrbEmotion.Calm.waveStrength
    var curWaveSpeed = OrbEmotion.Calm.waveSpeed
    var curBrightness = 0.90f
    var curTrailVisibility = OrbEmotion.Calm.trailVisibility
    var curRimVisibility = 1f
    var smoothedAudio = 0f

    // Smoothly interpolated 3-stop RGBA channels in 0..255 (replaces 3 animateColorAsState calls)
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

    val trailX = FloatArray(TRAIL_CAPACITY)
    val trailY = FloatArray(TRAIL_CAPACITY)
    val trailLife = FloatArray(TRAIL_CAPACITY)
    private var trailHead = 0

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
    }

    fun onFingerDown(nx: Float, ny: Float) {
        touchActive = true
        touchX = nx
        touchY = ny
        // Frame-0 instant engagement instead of slow ramp from 0
        touchStrength = max(touchStrength, 0.88f)
        squish = max(squish, 0.45f)
        yawVelocity *= 0.25f
        pitchVelocity *= 0.25f
        releaseYawVel = 0f
        releasePitchVel = 0f
        alignFrontStrength = 0f
        triggerRipple(nx, ny, strength = 1.0f)
        pushTrail(nx, ny)
    }

    /** Applies 1:1 direct fingertip rotation immediately while tracking silky release momentum. */
    fun onFingerMoveDirect(nx: Float, ny: Float, dxNorm: Float, dyNorm: Float, dtSec: Float) {
        touchX = nx
        touchY = ny
        touchStrength = 1f
        alignFrontStrength = 0f

        // Direct 1:1 rotation coupled instantly to pointer delta
        yawAngle += dxNorm * 1.95f
        pitchOffset = (pitchOffset - dyNorm * 1.45f).coerceIn(-0.88f, 0.88f)

        // Responsive fingertip lean
        leanX = leanX * 0.72f + nx.coerceIn(-1f, 1f) * 0.28f
        leanY = leanY * 0.72f + ny.coerceIn(-1f, 1f) * 0.28f

        // Compute clean release coast velocity for after finger lift
        val invDt = (1f / dtSec.coerceAtLeast(0.008f)).coerceAtMost(95f)
        val instYawVel = (dxNorm * invDt * 1.65f).coerceIn(-14f, 14f)
        val instPitchVel = (-dyNorm * invDt * 1.15f).coerceIn(-8f, 8f)
        releaseYawVel = releaseYawVel * 0.42f + instYawVel * 0.58f
        releasePitchVel = releasePitchVel * 0.42f + instPitchVel * 0.58f
    }

    fun onFingerUp(boostFlick: Boolean) {
        touchActive = false
        val boost = if (boostFlick) 1.25f else 1.0f
        yawVelocity = (releaseYawVel * boost).coerceIn(-15f, 15f)
        pitchVelocity = (releasePitchVel * boost).coerceIn(-8f, 8f)
        releaseYawVel = 0f
        releasePitchVel = 0f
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
        trailHead = (trailHead + 1) % TRAIL_CAPACITY
    }

    fun step(
        dt: Float,
        target: ShapeBuffer,
        targetKind: OrbShapeKind,
        emotion: OrbEmotion,
        targetParams: OrbStateParams,
        targetPalette: OrbPaletteTarget,
        rawAudio: Float,
    ) {
        // In-place smooth parameter interpolation (zero Compose recompositions)
        val paramRate = 1f - exp(-dt * 7.8f)
        curFloatAmpDp += (targetParams.floatAmpDp - curFloatAmpDp) * paramRate
        curBreathAmp += (targetParams.breathAmp - curBreathAmp) * paramRate
        curRotSpeed += (targetParams.rotationRadPerSec - curRotSpeed) * paramRate
        curWaveStrength += (targetParams.waveStrength - curWaveStrength) * paramRate
        curWaveSpeed += (targetParams.waveSpeed - curWaveSpeed) * paramRate
        curBrightness += (targetParams.brightness - curBrightness) * paramRate
        curTrailVisibility += (targetParams.trailVisibility - curTrailVisibility) * paramRate
        val rimGoal = if (targetKind == OrbShapeKind.Sphere || targetKind == OrbShapeKind.Blush) 1f else 0.26f
        curRimVisibility += (rimGoal - curRimVisibility) * paramRate
        smoothedAudio += (rawAudio - smoothedAudio) * (1f - exp(-dt * 16f))

        // Fast snappy color flooding synced to shape bloom
        val colorRate = 1f - exp(-dt * (8.5f + bloomBoost * 5.0f))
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
            squish *= exp(-dt * 9.5f)
            if (squish < 0.004f) squish = 0f
        }
        if (bloomBoost > 0f) {
            bloomBoost *= exp(-dt * 4.8f)
            if (bloomBoost < 0.004f) bloomBoost = 0f
        }

        // Snappy contact fade-in/out and responsive magnetic lean
        val touchGoal = if (touchActive) 1f else 0f
        val touchRate = 1f - exp(-dt * (if (touchActive) 28f else 11f))
        touchStrength += (touchGoal - touchStrength) * touchRate

        val leanGoalX = if (touchActive) touchX.coerceIn(-1f, 1f) else 0f
        val leanGoalY = if (touchActive) touchY.coerceIn(-1f, 1f) else 0f
        val leanRate = 1f - exp(-dt * (if (touchActive) 18f else 7.5f))
        leanX += (leanGoalX - leanX) * leanRate
        leanY += (leanGoalY - leanY) * leanRate

        if (rippleProgress < 1.0f) {
            rippleProgress += dt * 1.85f
        }

        for (k in 0 until TRAIL_CAPACITY) {
            if (trailLife[k] > 0f) {
                trailLife[k] = (trailLife[k] - dt * 2.1f).coerceAtLeast(0f)
            }
        }

        // Crisp front-alignment when morphing into Heart or Star so silhouette shines immediately
        if (alignFrontStrength > 0.01f && !touchActive) {
            val nearestFront = round(yawAngle / TWO_PI) * TWO_PI
            val delta = nearestFront - yawAngle
            yawAngle += delta * (1f - exp(-dt * 7.5f))
            alignFrontStrength = (alignFrontStrength - dt * 1.5f).coerceAtLeast(0f)
        }

        // Apply idle orbital spin + release inertia (when finger is down, move handler rotates 1:1 directly)
        if (!touchActive) {
            val autoRot = if (targetKind == OrbShapeKind.Heart) {
                sin(floatClock * 0.95f) * 0.30f
            } else {
                curRotSpeed
            }
            yawAngle += (autoRot + yawVelocity) * dt
            pitchOffset = (pitchOffset + pitchVelocity * dt).coerceIn(-0.88f, 0.88f)

            val spinDamp = exp(-dt * (if (emotion == OrbEmotion.Dizzy) 1.30f else 2.5f))
            yawVelocity *= spinDamp
            pitchVelocity *= exp(-dt * 3.4f)
            pitchOffset *= exp(-dt * 1.7f)
        }

        // Snappy instant bloom (rate ~13.8) gliding smoothly into silky fluid settle (rate ~6.8)
        val morphRate = 6.8f + bloomBoost * 7.0f
        val morphAlpha = 1f - exp(-dt * morphRate)
        val tx = target.x
        val ty = target.y
        val tz = target.z
        val n = curX.size
        for (i in 0 until n) {
            curX[i] += (tx[i] - curX[i]) * morphAlpha
            curY[i] += (ty[i] - curY[i]) * morphAlpha
            curZ[i] += (tz[i] - curZ[i]) * morphAlpha
        }
    }
}

/** Pre-unpacked 0..255 RGB channels for zero-allocation color interpolation. */
private class OrbPaletteTarget(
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

/** Packs float alpha (0..1) and RGB (0..255) directly into an Android ARGB int without boxing. */
private fun packArgb(a: Float, r: Float, g: Float, b: Float): Int {
    val ai = (a * 255f).toInt().coerceIn(0, 255)
    val ri = r.toInt().coerceIn(0, 255)
    val gi = g.toInt().coerceIn(0, 255)
    val bi = b.toInt().coerceIn(0, 255)
    return (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
}

/** Realistic double-peak lub-dub heartbeat waveform (cycle ~1.28s). */
private fun computeHeartbeatPulse(clockSec: Float): Float {
    val cycle = (clockSec % 1.28f) / 1.28f
    val lub = exp(-((cycle - 0.12f) * (cycle - 0.12f)) / 0.0020f)
    val dub = exp(-((cycle - 0.26f) * (cycle - 0.26f)) / 0.0017f) * 0.80f
    return (lub + dub).coerceIn(0f, 1.15f)
}

private data class OrbStateParams(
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
                    brightness = if (emotion == OrbEmotion.Calm) 0.90f else 1.03f,
                    trailVisibility = emotion.trailVisibility,
                )
            }
            return when (activity) {
                SessionBus.Activity.Connecting -> OrbStateParams(
                    floatAmpDp = 9.0f,
                    breathAmp = 0.032f,
                    rotationRadPerSec = TWO_PI / 32f,
                    waveStrength = 0.038f,
                    waveSpeed = 1.45f,
                    brightness = 0.92f,
                    trailVisibility = 0.45f,
                )
                SessionBus.Activity.Listening -> OrbStateParams(
                    floatAmpDp = 10.0f,
                    breathAmp = 0.034f,
                    rotationRadPerSec = TWO_PI / 34f,
                    waveStrength = 0.036f,
                    waveSpeed = 1.35f,
                    brightness = 1.0f,
                    trailVisibility = 0.35f,
                )
                SessionBus.Activity.Thinking -> OrbStateParams(
                    floatAmpDp = 8.5f,
                    breathAmp = 0.030f,
                    rotationRadPerSec = TWO_PI / 22f,
                    waveStrength = 0.056f,
                    waveSpeed = 2.15f,
                    brightness = 1.0f,
                    trailVisibility = 0.72f,
                )
                SessionBus.Activity.Speaking -> OrbStateParams(
                    floatAmpDp = 9.5f,
                    breathAmp = 0.042f,
                    rotationRadPerSec = TWO_PI / 28f,
                    waveStrength = 0.048f,
                    waveSpeed = 1.85f,
                    brightness = 1.05f,
                    trailVisibility = 0.45f,
                )
                SessionBus.Activity.Working -> OrbStateParams(
                    floatAmpDp = 8.0f,
                    breathAmp = 0.028f,
                    rotationRadPerSec = TWO_PI / 18f,
                    waveStrength = 0.062f,
                    waveSpeed = 2.4f,
                    brightness = 1.02f,
                    trailVisibility = 0.80f,
                )
                SessionBus.Activity.Error -> OrbStateParams(
                    floatAmpDp = 4.0f,
                    breathAmp = 0.012f,
                    rotationRadPerSec = TWO_PI / 72f,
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

/** Per-particle visual attributes shared across all 6 3D morph shapes. */
private class ParticleMeta(
    val lon: FloatArray,
    val baseSize: FloatArray,
    val baseAlpha: FloatArray,
    val phase: FloatArray,
    val colorMix: FloatArray,
    val twinkleWeight: FloatArray,
    val isHero: BooleanArray,
) {
    companion object {
        fun create(count: Int): ParticleMeta {
            val lon = FloatArray(count)
            val baseSize = FloatArray(count)
            val baseAlpha = FloatArray(count)
            val phase = FloatArray(count)
            val colorMix = FloatArray(count)
            val twinkleWeight = FloatArray(count)
            val isHero = BooleanArray(count)
            val golden = PI * (3.0 - sqrt(5.0))

            for (i in 0 until count) {
                val h1 = OrbShapeLibrary.hashFloat(i * 3 + 1)
                val h2 = OrbShapeLibrary.hashFloat(i * 3 + 2)
                val h3 = OrbShapeLibrary.hashFloat(i * 3 + 3)

                val theta = golden * i + (h2 - 0.5) * 0.14
                lon[i] = atan2(sin(theta), cos(theta)).toFloat()

                val hero = h3 > 0.91f
                isHero[i] = hero
                baseSize[i] = when {
                    hero -> 2.35f + h1 * 0.98f
                    h2 > 0.62f -> 1.50f + h1 * 0.58f
                    else -> 0.96f + h1 * 0.48f
                }
                baseAlpha[i] = if (hero) 0.97f else 0.52f + h2 * 0.44f
                phase[i] = h1 * TWO_PI
                colorMix[i] = h2
                twinkleWeight[i] = if (h3 > 0.78f) 1f else 0f
            }
            return ParticleMeta(lon, baseSize, baseAlpha, phase, colorMix, twinkleWeight, isHero)
        }
    }
}

private class VerticalWisps(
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

private fun isReducedMotionEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}.getOrDefault(false)

private const val DEFAULT_PARTICLE_COUNT = 720
private const val REDUCED_PARTICLE_COUNT = 420
private const val WISP_COUNT = 22
private const val TRAIL_CAPACITY = 14
private const val TWO_PI = (PI * 2.0).toFloat()
private const val HALF_PI = (PI * 0.5).toFloat()
private const val INV_055 = 1f / 0.55f
private const val INV_045 = 1f / 0.45f
