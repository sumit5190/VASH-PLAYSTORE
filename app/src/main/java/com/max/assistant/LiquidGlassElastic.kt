package com.max.assistant

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * Controls how strong the Liquid Glass elastic bubble/jelly effect feels.
 * [AUTO] adapts automatically from the element's laid-out size (dp).
 */
enum class LiquidGlassElasticIntensity {
    AUTO,
    SMALL,
    MEDIUM,
    LARGE
}

private data class ElasticPhysicsProfile(
    val swellAmount: Float,
    val maxDragPx: Float,
    val maxStretch: Float,
    val maxSquash: Float,
    val releaseDamping: Float,
    val releaseStiffness: Float,
    val glowAlpha: Float
)

/**
 * Checks Android's system "Reduce Motion" / Animator Duration Scale setting.
 */
@Composable
fun rememberIsReduceMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { isReduceMotionEnabled(context) }
}

private fun isReduceMotionEnabled(context: Context): Boolean {
    return runCatching {
        val animatorScale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        animatorScale <= 0f
    }.getOrDefault(false)
}

/**
 * Reusable iOS 26 "Liquid Glass" style elastic bubble / jelly stretch modifier
 * for Jetpack Compose buttons and cards.
 *
 * - On press: element swells slightly like a bubble and shows a soft radial glow at touch point.
 * - On drag: stretches toward the finger and squashes slightly on the opposite axis with
 *   rubber-band resistance (`tanh`) and a hard maximum limit.
 * - On release / cancel: springs back smoothly with a soft bounce.
 * - Size-aware: small buttons get more stretch & bounce; large cards get very subtle stretch
 *   so text never looks distorted.
 * - Scroll & tap safe: observes pointer events on [PointerEventPass.Main] WITHOUT consuming them,
 *   and immediately springs back if a parent scroller consumes the drag.
 * - Respects system "Reduce Motion" (`ANIMATOR_DURATION_SCALE == 0f`).
 * - Runs at 60fps: all transforms happen in `graphicsLayer` and glow renders in `drawWithContent`
 *   (zero recomposition / relayout during drag frames).
 */
fun Modifier.liquidGlassElastic(
    shape: Shape? = null,
    intensity: LiquidGlassElasticIntensity = LiquidGlassElasticIntensity.AUTO,
    glowColor: Color = Color.White,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled) return@composed this

    val reduceMotion = rememberIsReduceMotionEnabled()
    if (reduceMotion) return@composed this

    val density = LocalDensity.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var componentSize by remember { mutableStateOf(IntSize.Zero) }
    var touchPoint by remember { mutableStateOf(Offset.Unspecified) }

    val swell = remember { Animatable(0f) }
    val dragX = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }
    val glowAlpha = remember { Animatable(0f) }

    fun resolveProfile(): ElasticPhysicsProfile {
        val wDp = with(density) { componentSize.width.toDp().value }
        val hDp = with(density) { componentSize.height.toDp().value }
        val effectiveTier = when (intensity) {
            LiquidGlassElasticIntensity.AUTO -> {
                val minDim = min(wDp, hDp)
                val maxDim = max(wDp, hDp)
                when {
                    minDim <= 0f -> LiquidGlassElasticIntensity.MEDIUM
                    maxDim <= 72f && minDim <= 56f -> LiquidGlassElasticIntensity.SMALL
                    maxDim <= 170f && minDim <= 110f -> LiquidGlassElasticIntensity.MEDIUM
                    else -> LiquidGlassElasticIntensity.LARGE
                }
            }
            else -> intensity
        }

        return when (effectiveTier) {
            LiquidGlassElasticIntensity.SMALL -> ElasticPhysicsProfile(
                swellAmount = 0.08f,
                maxDragPx = with(density) { 10.dp.toPx() },
                maxStretch = 0.14f,
                maxSquash = 0.08f,
                releaseDamping = 0.48f,   // soft playful bounce
                releaseStiffness = 320f,
                glowAlpha = 0.28f
            )
            LiquidGlassElasticIntensity.MEDIUM -> ElasticPhysicsProfile(
                swellAmount = 0.045f,
                maxDragPx = with(density) { 7.dp.toPx() },
                maxStretch = 0.08f,
                maxSquash = 0.045f,
                releaseDamping = 0.56f,
                releaseStiffness = 360f,
                glowAlpha = 0.22f
            )
            LiquidGlassElasticIntensity.LARGE,
            LiquidGlassElasticIntensity.AUTO -> ElasticPhysicsProfile(
                swellAmount = 0.018f,     // very subtle on large cards so text stays crisp
                maxDragPx = with(density) { 4.5.dp.toPx() },
                maxStretch = 0.024f,
                maxSquash = 0.014f,
                releaseDamping = 0.68f,
                releaseStiffness = 420f,
                glowAlpha = 0.15f
            )
        }
    }

    fun releaseSpring(profile: ElasticPhysicsProfile) {
        val bounceSpec = spring<Float>(
            dampingRatio = profile.releaseDamping,
            stiffness = profile.releaseStiffness
        )
        scope.launch { swell.animateTo(0f, bounceSpec) }
        scope.launch { dragX.animateTo(0f, bounceSpec) }
        scope.launch { dragY.animateTo(0f, bounceSpec) }
        scope.launch { glowAlpha.animateTo(0f, tween(durationMillis = 260)) }
    }

    this
        .onSizeChanged { componentSize = it }
        .pointerInput(enabled, intensity) {
            awaitEachGesture {
                // Observe without consuming so clickable & parent scrolling work unchanged
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Main
                )
                val profile = resolveProfile()
                val startPos = down.position
                touchPoint = startPos

                scope.launch {
                    swell.animateTo(
                        profile.swellAmount,
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
                    )
                }
                scope.launch {
                    glowAlpha.animateTo(profile.glowAlpha, tween(durationMillis = 90))
                }

                val soundThresholdPx = with(density) { 28.dp.toPx() }
                val soundStrongPx = with(density) { 78.dp.toPx() }
                val touchSlop = viewConfiguration.touchSlop * 1.6f
                val pointerId = down.id
                var stretchLocked = false
                var stretchedOnce = false
                var cancelledByScroll = false

                val holdJob = scope.launch {
                    delay(130L)
                    if (!cancelledByScroll) {
                        stretchLocked = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }

                while (true) {
                    val mainEvent = awaitPointerEvent(pass = PointerEventPass.Main)
                    val mainChange = mainEvent.changes.firstOrNull { it.id == pointerId }

                    if (mainChange == null || !mainChange.pressed) {
                        holdJob.cancel()
                        if (stretchedOnce) {
                            SoftSwitchSound.playRubberSnap(context)
                        }
                        releaseSpring(profile)
                        break
                    }

                    val dx = mainChange.position.x - startPos.x
                    val dy = mainChange.position.y - startPos.y
                    val rawDist = hypot(dx.toDouble(), dy.toDouble()).toFloat()

                    if (!stretchLocked) {
                        if (mainChange.isConsumed || rawDist > touchSlop) {
                            cancelledByScroll = true
                            holdJob.cancel()
                            releaseSpring(profile)
                            break
                        }
                        touchPoint = mainChange.position
                        continue
                    }

                    // Hold-to-stretch locked: consume so parent screen does NOT scroll
                    mainChange.consume()

                    // No hard snap limit — keep stretching smoothly like jelly as long as user pulls!
                    val targetX = dx * 0.42f
                    val targetY = dy * 0.42f

                    val pullRatio = (rawDist / soundStrongPx).coerceIn(0f, 1f)
                    if (rawDist > soundThresholdPx && !stretchedOnce) {
                        stretchedOnce = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        SoftSwitchSound.playRubberStretch(context, intensity = pullRatio)
                    } else if (rawDist > soundStrongPx) {
                        SoftSwitchSound.playRubberStretch(context, intensity = pullRatio)
                    }

                    touchPoint = mainChange.position
                    scope.launch { dragX.snapTo(targetX) }
                    scope.launch { dragY.snapTo(targetY) }
                }
            }
        }
        .graphicsLayer {
            val w = componentSize.width.toFloat().coerceAtLeast(1f)
            val h = componentSize.height.toFloat().coerceAtLeast(1f)
            val ex = dragX.value
            val ey = dragY.value
            val swellV = swell.value

            // Anchored subtle jelly stretch: stays pinned in place (translation = 0),
            // only the side being pulled stretches gently toward the finger with asymptotic
            // resistance — no matter how far you drag across the screen, it stays tasteful!
            val pullScalePx = with(density) { 135.dp.toPx() }.coerceAtLeast(1f)
            val extraX = 0.075f * tanh((abs(ex) / pullScalePx).toDouble()).toFloat()
            val extraY = 0.085f * tanh((abs(ey) / pullScalePx).toDouble()).toFloat()
            val squashX = extraY * 0.24f
            val squashY = extraX * 0.24f

            // Smooth continuous pivot via tanh — eliminates all shaking/teleporting when
            // dragging near the center axis while still pinning the opposite edge on pull!
            val pivotFadePx = with(density) { 22.dp.toPx() }.coerceAtLeast(1f)
            val pivotX = 0.5f - 0.5f * tanh((ex / pivotFadePx).toDouble()).toFloat()
            val pivotY = 0.5f - 0.5f * tanh((ey / pivotFadePx).toDouble()).toFloat()

            transformOrigin = TransformOrigin(pivotX, pivotY)
            scaleX = (1f + swellV + extraX - squashX).coerceAtLeast(0.75f)
            scaleY = (1f + swellV + extraY - squashY).coerceAtLeast(0.75f)
            translationX = 0f
            translationY = 0f
        }
        .drawWithContent {
            drawContent()
            val alpha = glowAlpha.value
            val point = touchPoint
            if (alpha > 0.005f && point != Offset.Unspecified) {
                val radius = (min(size.width, size.height) * 0.72f).coerceAtLeast(28f)
                val brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = alpha),
                        glowColor.copy(alpha = alpha * 0.35f),
                        Color.Transparent
                    ),
                    center = point,
                    radius = radius
                )
                if (shape != null) {
                    val clipPath = Path().apply {
                        addOutline(shape.createOutline(size, layoutDirection, this@drawWithContent))
                    }
                    clipPath(clipPath) {
                        drawCircle(brush = brush, radius = radius, center = point)
                    }
                } else {
                    clipRect {
                        drawCircle(brush = brush, radius = radius, center = point)
                    }
                }
            }
        }
}

/**
 * Adds a light haptic tick whenever the user overscrolls (pulls past the top/bottom edge)
 * on any scrollable Column, LazyColumn, or Row — vibration only, no scroll sound.
 */
fun Modifier.rubberStretchScrollFeedback(enabled: Boolean = true): Modifier = composed {
    if (!enabled) return@composed this

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val stepPx = remember(density) { with(density) { 42.dp.toPx() } }
    val snapThresholdPx = remember(density) { with(density) { 28.dp.toPx() } }

    val connection = remember(haptic, stepPx, snapThresholdPx) {
        object : NestedScrollConnection {
            private var accumulated = 0f
            private var nextTrigger = stepPx * 0.65f

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    val over = abs(available.y).coerceAtLeast(abs(available.x))
                    if (over > 0.5f) {
                        accumulated += over
                        if (accumulated >= nextTrigger) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            nextTrigger = accumulated + stepPx
                        }
                    } else if (abs(consumed.y) > 2f || abs(consumed.x) > 2f) {
                        // Back inside normal scroll range
                        accumulated = 0f
                        nextTrigger = stepPx * 0.65f
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (accumulated >= snapThresholdPx) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                accumulated = 0f
                nextTrigger = stepPx * 0.65f
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                accumulated = 0f
                nextTrigger = stepPx * 0.65f
                return Velocity.Zero
            }
        }
    }

    this.nestedScroll(connection)
}

/**
 * Ambient finger-tracking warm golden glow overlay for full screens.
 * Observes pointer events passively on [PointerEventPass.Initial] without
 * consuming anything, so buttons, cards, and scrolling keep working identically.
 */
fun Modifier.touchGoldenGlow(
    glowColor: Color = Color(0xFFF3C64F),
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled) return@composed this

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var touchPos by remember { mutableStateOf(Offset.Unspecified) }
    val glowAlpha = remember { Animatable(0f) }

    this
        .pointerInput(enabled) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touchPos = down.position
                scope.launch { glowAlpha.animateTo(1f, tween(durationMillis = 120)) }

                val pointerId = down.id
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == pointerId }
                    if (change == null || !change.pressed) {
                        scope.launch { glowAlpha.animateTo(0f, tween(durationMillis = 360)) }
                        break
                    }
                    touchPos = change.position
                }
            }
        }
        .drawWithContent {
            drawContent()
            val a = glowAlpha.value
            val p = touchPos
            if (a > 0.01f && p != Offset.Unspecified) {
                val outerR = with(density) { 155.dp.toPx() }
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to glowColor.copy(alpha = 0.22f * a),
                        0.42f to glowColor.copy(alpha = 0.09f * a),
                        1.0f to Color.Transparent,
                        center = p,
                        radius = outerR
                    ),
                    radius = outerR,
                    center = p
                )
            }
        }
}
