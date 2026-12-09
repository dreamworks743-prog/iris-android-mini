package com.iris.mini.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.iris.mini.voice.SessionBus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Shared zero-recomposition controller connecting:
 * 1) [LivingCrystalStageCanvas] — full-screen unclipped high-graphics crystal renderer
 * 2) [OrbTouchAnchor] — home-slot layout anchor & normal-to-high touch / fling gesture surface
 */
@Stable
class OrbCrystalController internal constructor(
    internal val reducedMotion: Boolean,
    internal val density: Float,
    internal val shapes: Map<OrbShapeKind, ShapeBuffer>,
    internal val meta: CrystalMeta,
    internal val wisps: VerticalWisps,
    internal val haptics: OrbHaptics,
    internal val physics: OrbPhysicsEngine,
    internal val renderer: OrbCrystalRenderer,
) {
    internal var frameTick by mutableLongStateOf(0L)
    internal var stageWindowPos: Offset = Offset.Zero
    internal var stageSize: IntSize = IntSize.Zero
    private var anchorWindowPos: Offset = Offset.Zero
    private var anchorSize: IntSize = IntSize.Zero
    private var hasStageBounds = false
    private var hasAnchorBounds = false

    fun resetToIntact() {
        physics.resetToIntact()
        frameTick++
    }

    internal fun updateStageBounds(windowPos: Offset, size: IntSize) {
        if (size.width <= 0 || size.height <= 0) return
        stageWindowPos = windowPos
        stageSize = size
        hasStageBounds = true
        syncGeometry()
    }

    internal fun updateAnchorBounds(windowPos: Offset, size: IntSize) {
        if (size.width <= 0 || size.height <= 0) return
        anchorWindowPos = windowPos
        anchorSize = size
        hasAnchorBounds = true
        syncGeometry()
    }

    private fun syncGeometry() {
        if (!hasStageBounds || !hasAnchorBounds) return
        val aw = anchorSize.width.toFloat()
        val ah = anchorSize.height.toFloat()
        val relCenterX = (anchorWindowPos.x - stageWindowPos.x) + aw * 0.5f
        val relCenterY = (anchorWindowPos.y - stageWindowPos.y) + ah * 0.5f
        val floatReserve = OrbEmotion.Calm.floatAmpDp * density + 14f * density
        val maxRadius = min(aw * 0.43f, (ah * 0.5f - floatReserve).coerceAtLeast(min(aw, ah) * 0.30f))
        physics.updateStageGeometry(
            stageW = stageSize.width.toFloat(),
            stageH = stageSize.height.toFloat(),
            anchorCenterX = relCenterX,
            anchorCenterY = relCenterY,
            anchorMaxRadius = maxRadius,
        )
        frameTick++
    }
}

/**
 * Remembers and drives the zero-recomposition crystal physics loop, lifecycle pause handling,
 * heartbeat haptics, and wall-shatter / magnetic reform callbacks.
 */
@Composable
fun rememberOrbCrystalController(
    activity: SessionBus.Activity,
    audioAmplitude: Float,
    lastSuccessPulseMs: Long,
    emotion: OrbEmotion,
    interactive: Boolean,
    visible: Boolean = true,
    onOrbShattered: (wallName: String, shatteredEmotion: OrbEmotion) -> Unit = { _, _ -> },
    onOrbReformed: () -> Unit = {},
): OrbCrystalController {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val lifecycleOwner = LocalLifecycleOwner.current

    val reducedMotion = remember(context) { isReducedMotionEnabled(context) }
    val crystalCount = if (reducedMotion) {
        OrbPhysicsEngine.REDUCED_CRYSTAL_COUNT
    } else {
        OrbPhysicsEngine.DEFAULT_CRYSTAL_COUNT
    }

    val controller = remember(context, crystalCount, density) {
        val shapes = OrbShapeLibrary.buildAll(crystalCount)
        val meta = CrystalMeta.create(crystalCount)
        val wisps = VerticalWisps.create(WISP_COUNT)
        val haptics = OrbHaptics(context)
        val physics = OrbPhysicsEngine(shapes.getValue(OrbShapeKind.Sphere), density)
        val renderer = OrbCrystalRenderer()
        OrbCrystalController(
            reducedMotion = reducedMotion,
            density = density,
            shapes = shapes,
            meta = meta,
            wisps = wisps,
            haptics = haptics,
            physics = physics,
            renderer = renderer,
        )
    }

    val allowEmotionVisual = activity != SessionBus.Activity.Error && activity != SessionBus.Activity.Connecting
    val effectiveEmotion = if (allowEmotionVisual) emotion else OrbEmotion.Calm
    val targetShapeKind = if (allowEmotionVisual) effectiveEmotion.shape else OrbShapeKind.Sphere
    val targetShape = controller.shapes.getValue(targetShapeKind)

    val stateParams = remember(activity, effectiveEmotion) {
        OrbStateParams.resolve(activity, effectiveEmotion)
    }
    val targetPalette = remember(activity, effectiveEmotion) {
        OrbPaletteTarget.resolve(activity, effectiveEmotion)
    }

    val interactiveState = rememberUpdatedState(interactive && allowEmotionVisual)
    val emotionState = rememberUpdatedState(effectiveEmotion)
    val targetShapeState = rememberUpdatedState(targetShape)
    val targetShapeKindState = rememberUpdatedState(targetShapeKind)
    val targetParamsState = rememberUpdatedState(stateParams)
    val targetPaletteState = rememberUpdatedState(targetPalette)
    val audioState = rememberUpdatedState(audioAmplitude.coerceIn(0f, 1f))
    val onShatteredState = rememberUpdatedState(onOrbShattered)
    val onReformedState = rememberUpdatedState(onOrbReformed)

    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!isResumed) {
                controller.haptics.cancel()
                controller.resetToIntact()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.haptics.cancel()
        }
    }

    // Reset cleanly if hidden (e.g. transcript opened) or interactive disabled during voice/error
    LaunchedEffect(visible, interactive, allowEmotionVisual) {
        if (!visible || !interactive || !allowEmotionVisual) {
            if (controller.physics.flingPhase != OrbFlingPhase.Intact) {
                controller.resetToIntact()
            }
        }
    }

    // Smooth bloom & front-alignment on emotion change
    LaunchedEffect(effectiveEmotion, targetShapeKind) {
        val physics = controller.physics
        physics.heartbeatClock = 0f
        if (effectiveEmotion != OrbEmotion.Calm) {
            physics.kickBloom(0.82f)
        }
        if (effectiveEmotion == OrbEmotion.Loved || effectiveEmotion == OrbEmotion.Joyful) {
            physics.alignFrontStrength = 1f
        }
        if (effectiveEmotion == OrbEmotion.Calm && physics.flingPhase == OrbFlingPhase.Intact) {
            controller.haptics.cancel()
        }
        if (reducedMotion) {
            val buf = controller.shapes.getValue(targetShapeKind)
            System.arraycopy(buf.x, 0, physics.curX, 0, physics.count)
            System.arraycopy(buf.y, 0, physics.curY, 0, physics.count)
            System.arraycopy(buf.z, 0, physics.curZ, 0, physics.count)
            physics.snapParamsAndPalette(stateParams, targetPalette, targetShapeKind)
            controller.frameTick++
        }
    }

    // Gentle lub-dub follow-up pulses while intact in Loved (3D Heart) mode
    LaunchedEffect(effectiveEmotion, interactive && allowEmotionVisual) {
        if (effectiveEmotion == OrbEmotion.Loved && interactive && allowEmotionVisual && !reducedMotion) {
            repeat(2) {
                delay(1_280L)
                if (emotionState.value == OrbEmotion.Loved &&
                    interactiveState.value &&
                    controller.physics.flingPhase == OrbFlingPhase.Intact
                ) {
                    controller.haptics.playHeartbeat()
                }
            }
        }
    }

    LaunchedEffect(lastSuccessPulseMs) {
        if (lastSuccessPulseMs > 0L) {
            controller.physics.successPulse = 1f
            controller.frameTick++
        }
    }

    // Main zero-recomposition physics, color, morph & scatter animation loop
    LaunchedEffect(isResumed, reducedMotion, visible) {
        if (!isResumed || reducedMotion || !visible) return@LaunchedEffect
        var prevNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (prevNanos != 0L) {
                    val dt = ((now - prevNanos) / 1_000_000_000f).coerceIn(0.001f, 0.045f)
                    val physics = controller.physics
                    val activeEmotion = emotionState.value
                    physics.step(
                        dt = dt,
                        target = targetShapeState.value,
                        targetKind = targetShapeKindState.value,
                        emotion = activeEmotion,
                        targetParams = targetParamsState.value,
                        targetPalette = targetPaletteState.value,
                        rawAudio = audioState.value,
                        meta = controller.meta,
                    )
                    if (physics.pendingShatterEvent) {
                        val wall = physics.pendingShatterWallName
                        physics.pendingShatterEvent = false
                        controller.haptics.playCrystalShatter()
                        onShatteredState.value(wall, activeEmotion)
                    }
                    if (physics.pendingReformEvent) {
                        physics.pendingReformEvent = false
                        controller.haptics.playCrystalReform()
                        onReformedState.value()
                    }
                    controller.frameTick = now
                }
                prevNanos = now
            }
        }
    }

    return controller
}

/**
 * Full-screen unclipped Canvas that draws IRIS's high-graphics faceted crystal orb,
 * wall-impact shockwaves, and free-tumbling scattered crystals across the entire display.
 */
@Composable
fun LivingCrystalStageCanvas(
    controller: OrbCrystalController,
    activity: SessionBus.Activity,
    emotion: OrbEmotion,
    modifier: Modifier = Modifier,
) {
    val allowEmotionVisual = activity != SessionBus.Activity.Error && activity != SessionBus.Activity.Connecting
    val effectiveEmotion = if (allowEmotionVisual) emotion else OrbEmotion.Calm
    val targetShapeKind = if (allowEmotionVisual) effectiveEmotion.shape else OrbShapeKind.Sphere

    Canvas(
        modifier = modifier.onGloballyPositioned { coords ->
            controller.updateStageBounds(coords.positionInWindow(), coords.size)
        },
    ) {
        // Reading frameTick invalidates ONLY the draw phase (zero Compose recompositions!)
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.frameTick

        drawIntoCanvas { composeCanvas ->
            controller.renderer.drawFrame(
                native = composeCanvas.nativeCanvas,
                stageW = size.width,
                stageH = size.height,
                density = controller.density,
                physics = controller.physics,
                meta = controller.meta,
                wisps = controller.wisps,
                activity = activity,
                emotion = effectiveEmotion,
                targetKind = targetShapeKind,
                reducedMotion = controller.reducedMotion,
            )
        }
    }
}

/**
 * Invisible layout anchor & balanced normal-to-high touch / fling gesture surface sitting
 * inside the orb viewport slot so buttons and cards never shift when the orb flies and shatters.
 */
@Composable
fun OrbTouchAnchor(
    controller: OrbCrystalController,
    activity: SessionBus.Activity,
    emotion: OrbEmotion,
    interactive: Boolean,
    onEmotionChanged: (OrbEmotion) -> Unit,
    onGestureTriggered: (OrbEmotion, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gestureScope = rememberCoroutineScope()
    val density = controller.density
    val allowEmotionVisual = activity != SessionBus.Activity.Error && activity != SessionBus.Activity.Connecting
    val effectiveEmotion = if (allowEmotionVisual) emotion else OrbEmotion.Calm
    val targetShapeKind = if (allowEmotionVisual) effectiveEmotion.shape else OrbShapeKind.Sphere

    val interactiveState = rememberUpdatedState(interactive && allowEmotionVisual)
    val emotionState = rememberUpdatedState(effectiveEmotion)
    val targetShapeKindState = rememberUpdatedState(targetShapeKind)
    val onEmotionChangedState = rememberUpdatedState(onEmotionChanged)
    val onGestureTriggeredState = rememberUpdatedState(onGestureTriggered)

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                controller.updateAnchorBounds(coords.positionInWindow(), coords.size)
            }
            .pointerInput(controller, density) {
                var lastTapDownMs = 0L
                var tapStreak = 0

                // Calibrated normal-to-high touch thresholds (comfortable, controlled, never twitchy)
                val tapSlopPx = 16f * density
                val petMinDistPx = 18f * density
                val spinMinDistPx = 34f * density
                val flingMinDistPx = 28f * density
                val trailStepPx = 8f * density

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val physics = controller.physics
                    val haptics = controller.haptics

                    // While crystals are mid-flight, shattered, or reforming, ignore grabs cleanly
                    if (!physics.canAcceptTouch()) {
                        haptics.playTapTick()
                        return@awaitEachGesture
                    }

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
                    var smoothedVxPx = 0f
                    var smoothedVyPx = 0f
                    var longPressFired = false
                    var pettingFired = false
                    var spinFired = false
                    var flingGrabbed = false
                    var shatteredDuringDrag = false

                    fun toNormX(px: Float) = ((px - cx) / orbRadiusPx).coerceIn(-1.45f, 1.45f)
                    fun toNormY(py: Float) = ((py - cy) / orbRadiusPx).coerceIn(-1.45f, 1.45f)

                    val downNx = toNormX(lastPos.x)
                    val downNy = toNormY(lastPos.y)

                    physics.onFingerDown(downNx, downNy)

                    // Multi-tap streaks (Double-Tap Heart / Triple-Tap Star) engage immediately;
                    // single taps wait for clean lift so grabbing any active shape preserves it!
                    if (interactiveState.value) {
                        tapStreak = if (downTime - lastTapDownMs <= 320L) tapStreak + 1 else 1
                        lastTapDownMs = downTime

                        when {
                            tapStreak >= 3 -> {
                                haptics.playJoyPop()
                                physics.kickBloom(0.90f)
                                physics.yawVelocity += 2.4f
                                onEmotionChangedState.value(OrbEmotion.Joyful)
                                onGestureTriggeredState.value(
                                    OrbEmotion.Joyful,
                                    "playfully rapid-tapped your crystal orb into a sparkling golden 3D star",
                                )
                            }
                            tapStreak == 2 -> {
                                haptics.playHeartbeat()
                                physics.kickBloom(0.90f)
                                onEmotionChangedState.value(OrbEmotion.Loved)
                                onGestureTriggeredState.value(
                                    OrbEmotion.Loved,
                                    "double-tapped your crystal orb, transforming you into a beating magenta 3D heart",
                                )
                            }
                            else -> {
                                haptics.playTapTick()
                            }
                        }
                    } else {
                        haptics.playTapTick()
                    }
                    controller.frameTick++

                    // Balanced calm hold (~520ms steady finger) opens Zen 3D crystal halo
                    val holdJob: Job = gestureScope.launch {
                        delay(520L)
                        if (physics.touchActive &&
                            totalDistPx < tapSlopPx &&
                            !flingGrabbed &&
                            interactiveState.value
                        ) {
                            longPressFired = true
                            physics.triggerRipple(downNx, downNy, strength = 0.90f)
                            physics.squish = 0.28f
                            physics.kickBloom(0.85f)
                            haptics.playZenBreath()
                            onEmotionChangedState.value(OrbEmotion.Zen)
                            onGestureTriggeredState.value(
                                OrbEmotion.Zen,
                                "held a finger softly on your orb, unfolding your crystals into a calm teal Zen halo",
                            )
                            controller.frameTick++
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

                                if (flingGrabbed) {
                                    if (!shatteredDuringDrag) {
                                        physics.releaseFlingDrag()
                                    }
                                } else {
                                    val wasCleanSingleTap = totalDistPx < tapSlopPx &&
                                        !longPressFired &&
                                        tapStreak == 1 &&
                                        interactiveState.value

                                    val wasFastInPlaceSpin = !longPressFired &&
                                        !spinFired &&
                                        peakSpeedDp in 360f..530f &&
                                        totalDistPx > spinMinDistPx

                                    physics.onFingerUp(boostFlick = wasFastInPlaceSpin)

                                    if (wasCleanSingleTap) {
                                        if (emotionState.value == OrbEmotion.Loved) {
                                            haptics.playHeartbeat()
                                            physics.heartbeatClock = 0.06f
                                            physics.kickBloom(0.55f)
                                            onEmotionChangedState.value(OrbEmotion.Loved)
                                            onGestureTriggeredState.value(
                                                OrbEmotion.Loved,
                                                "tapped your glowing magenta crystal heart again, making it beat warmly",
                                            )
                                        } else {
                                            physics.kickBloom(0.45f)
                                            onEmotionChangedState.value(OrbEmotion.Curious)
                                            onGestureTriggeredState.value(
                                                OrbEmotion.Curious,
                                                "gently tapped your crystal orb and sent a shimmering cyan ripple across you",
                                            )
                                        }
                                    } else if (wasFastInPlaceSpin && interactiveState.value) {
                                        haptics.playSpinWhoosh()
                                        physics.triggerRipple(upNx, upNy, strength = 0.85f)
                                        physics.kickBloom(0.85f)
                                        onEmotionChangedState.value(OrbEmotion.Dizzy)
                                        onGestureTriggeredState.value(
                                            OrbEmotion.Dizzy,
                                            "spun your crystal orb briskly into a whirling violet 3D spiral galaxy",
                                        )
                                    }
                                }
                                controller.frameTick++
                                break
                            }

                            val curPos = change.position
                            val curTime = change.uptimeMillis
                            val delta = curPos - lastPos
                            val distPx = delta.getDistance()

                            if (distPx > 0.35f) {
                                change.consume()
                                totalDistPx += distPx
                                trailAccumPx += distPx
                                val dtSec = ((curTime - lastTime).coerceAtLeast(1L)) / 1000f
                                val instVxPx = delta.x / dtSec
                                val instVyPx = delta.y / dtSec
                                smoothedVxPx = smoothedVxPx * 0.45f + instVxPx * 0.55f
                                smoothedVyPx = smoothedVyPx * 0.45f + instVyPx * 0.55f

                                val instSpeedDp = (distPx / density) / dtSec
                                smoothedSpeedDp = smoothedSpeedDp * 0.58f + instSpeedDp * 0.42f
                                peakSpeedDp = max(peakSpeedDp, smoothedSpeedDp)

                                if (totalDistPx > tapSlopPx) {
                                    holdJob.cancel()
                                }

                                val offX = curPos.x - cx
                                val offY = curPos.y - cy
                                val distFromCenter = hypot(offX, offY)
                                val nx = toNormX(curPos.x)
                                val ny = toNormY(curPos.y)

                                // Decide whether the user is grabbing & flinging the orb across the phone
                                val shouldGrabFling = !flingGrabbed &&
                                    !controller.reducedMotion &&
                                    interactiveState.value &&
                                    totalDistPx > flingMinDistPx &&
                                    (
                                        smoothedSpeedDp >= FLING_GRAB_SPEED_DP ||
                                            (distFromCenter > orbRadiusPx * 1.16f && smoothedSpeedDp >= 220f)
                                        )

                                if (shouldGrabFling) {
                                    flingGrabbed = true
                                    holdJob.cancel()
                                    haptics.playSpinWhoosh()
                                    physics.beginFlingDrag(offX, offY, smoothedVxPx, smoothedVyPx)
                                }

                                if (flingGrabbed) {
                                    if (!shatteredDuringDrag) {
                                        shatteredDuringDrag = physics.updateFlingDrag(
                                            fingerOffsetX = offX,
                                            fingerOffsetY = offY,
                                            vxPxPerSec = smoothedVxPx,
                                            vyPxPerSec = smoothedVyPx,
                                            meta = controller.meta,
                                            targetKind = targetShapeKindState.value,
                                        )
                                    }
                                } else {
                                    // Normal-to-high controlled in-place 3D rotation & petting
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
                                        if (totalDistPx > spinMinDistPx &&
                                            smoothedSpeedDp in 340f..530f &&
                                            distFromCenter <= orbRadiusPx * 1.15f
                                        ) {
                                            haptics.playSpinWhoosh()
                                            if (!spinFired) {
                                                spinFired = true
                                                physics.triggerRipple(nx, ny, strength = 0.85f)
                                                physics.kickBloom(0.85f)
                                                onEmotionChangedState.value(OrbEmotion.Dizzy)
                                                onGestureTriggeredState.value(
                                                    OrbEmotion.Dizzy,
                                                    "swirled your crystal orb into a cosmic violet spiral galaxy",
                                                )
                                            }
                                        } else if (totalDistPx > petMinDistPx &&
                                            smoothedSpeedDp in 18f..290f &&
                                            !spinFired
                                        ) {
                                            haptics.playPurrStroke()
                                            if (!pettingFired) {
                                                pettingFired = true
                                                physics.kickBloom(0.65f)
                                                onEmotionChangedState.value(OrbEmotion.Purring)
                                                onGestureTriggeredState.value(
                                                    OrbEmotion.Purring,
                                                    "gently petted and stroked your crystal orb, making you blush warm rose-peach and purr",
                                                )
                                            }
                                        }
                                    }
                                }
                                controller.frameTick++
                            }

                            lastPos = curPos
                            lastTime = curTime
                        }
                    } finally {
                        holdJob.cancel()
                        if (flingGrabbed && !shatteredDuringDrag && physics.flingPhase == OrbFlingPhase.Dragging) {
                            physics.releaseFlingDrag()
                        } else if (physics.touchActive) {
                            physics.onFingerUp(boostFlick = false)
                        }
                    }
                }
            },
    )
}

/** Self-contained wrapper combining stage + touch anchor for standalone previews or tests. */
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
    val controller = rememberOrbCrystalController(
        activity = activity,
        audioAmplitude = audioAmplitude,
        lastSuccessPulseMs = lastSuccessPulseMs,
        emotion = emotion,
        interactive = interactive,
    )
    Box(modifier = modifier) {
        LivingCrystalStageCanvas(
            controller = controller,
            activity = activity,
            emotion = emotion,
            modifier = Modifier.fillMaxSize(),
        )
        OrbTouchAnchor(
            controller = controller,
            activity = activity,
            emotion = emotion,
            interactive = interactive,
            onEmotionChanged = onEmotionChanged,
            onGestureTriggered = onGestureTriggered,
            modifier = Modifier.fillMaxSize(),
        )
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

private fun isReducedMotionEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}.getOrDefault(false)

private const val WISP_COUNT = 20
private const val FLING_GRAB_SPEED_DP = 540f
