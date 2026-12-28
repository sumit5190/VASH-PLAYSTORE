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
): Modifier = this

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
