package com.max.assistant

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset

/**
 * Single app-wide motion system for soft, consistent iOS-like physics.
 * Respects Android's system "Remove animations" / Animator Duration Scale setting.
 */
object Motion {
    /** Crisp tactile spring for button/card press feedback. */
    val PressSpring = spring<Float>(
        dampingRatio = 0.7f,
        stiffness = 600f
    )

    /** Smooth settling spring for movement, slides, and layout transitions. */
    val MoveSpring = spring<Float>(
        dampingRatio = 0.85f,
        stiffness = 380f
    )

    /** Same movement curve typed for IntOffset slide transitions. */
    val MoveOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.85f,
        stiffness = 380f
    )

    /** Standard fade curve (220ms, FastOutSlowInEasing). */
    val FadeSpec = tween<Float>(
        durationMillis = 220,
        easing = FastOutSlowInEasing
    )

    /** Returns true when system animations are turned off. */
    @Composable
    fun isReduceMotion(): Boolean = rememberIsReduceMotionEnabled()

    /** Standard press scale target (0.96 on press, 1.0 at rest). */
    const val PRESS_SCALE = 0.96f
}

/**
 * Lightweight press-scale feedback using [Motion.PressSpring] (0.96 on press -> 1.0 on release).
 * - Uses graphicsLayer only (zero recomposition/relayout on press).
 * - Automatically skips animation when Reduce Motion is enabled.
 * - Optional very light haptic for important actions (send, mic, toggle, delete).
 */
fun Modifier.motionPressClickable(
    enabled: Boolean = true,
    enableHaptic: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val reduceMotion = Motion.isReduceMotion()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (!reduceMotion && pressed && enabled) Motion.PRESS_SCALE else 1f,
        animationSpec = if (reduceMotion) tween(0) else Motion.PressSpring,
        label = "motion_press_scale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled
        ) {
            if (enableHaptic) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        }
}
