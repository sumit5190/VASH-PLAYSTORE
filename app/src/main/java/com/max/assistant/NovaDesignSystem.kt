package com.max.assistant

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.max.assistant.theme.LocalAppColors

/**
 * Unified NOVA Design System Tokens
 */
object NovaTokens {
    object Radius {
        val Hero: Dp = 26.dp
        val Card: Dp = 20.dp
        val Tile: Dp = 15.dp
        val Chip: Dp = 11.dp
        val Pill: Dp = 28.dp
    }

    object Spacing {
        val ScreenHorizontal: Dp = 14.dp
        val GridGap: Dp = 10.dp
        val CardPadding: Dp = 14.dp
    }

    object Motion {
        const val StateMs: Int = 340
        val PressSpring = spring<Float>(
            dampingRatio = 0.58f,
            stiffness = Spring.StiffnessMediumLow
        )
    }
}

/**
 * Material 1: Smoked Obsidian Glass (for Today's Plan & Try Saying)
 */
fun Modifier.novaSmokedGlass(
    radius: Dp = NovaTokens.Radius.Card,
    accent: Color = Color(0xFFF3C64F)
): Modifier = composed {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(radius)
    val top = if (colors.isDark) Color(0xBF161A24) else Color(0xD9FFFFFF)
    val mid = if (colors.isDark) Color(0x9E0E1118) else Color(0xB8FFFDF8)
    val bot = if (colors.isDark) Color(0xA8080A0E) else Color(0xA6FFF8E8)
    val inf = rememberInfiniteTransition(label = "smoked_glow")
    val sheenX by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(4200, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "smoked_x"
    )

    this
        .shadow(
            elevation = if (colors.isDark) 10.dp else 6.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.45f),
            spotColor = Color.Black.copy(alpha = 0.65f)
        )
        .clip(shape)
        .background(Brush.verticalGradient(listOf(top, mid, bot)), shape)
        .drawWithContent {
            drawContent()
            // Living internal color-matched shimmer sweep
            val sx = size.width * sheenX
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        accent.copy(alpha = if (colors.isDark) 0.11f else 0.16f),
                        Color.White.copy(alpha = if (colors.isDark) 0.06f else 0.14f),
                        Color.Transparent
                    ),
                    start = Offset(sx - size.width * 0.32f, 0f),
                    end = Offset(sx + size.width * 0.32f, size.height)
                )
            )
            // Liquid glass top dome reflection
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (colors.isDark) 0.11f else 0.38f),
                    1f to Color.Transparent
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, size.height * 0.42f)
            )
            // Crisp specular top rim
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = if (colors.isDark) 0.36f else 0.90f),
                        accent.copy(alpha = if (colors.isDark) 0.38f else 0.45f),
                        Color.Transparent
                    )
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, 1.3.dp.toPx())
            )
            // Subtle bottom refraction bounce
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        accent.copy(alpha = if (colors.isDark) 0.24f else 0.28f),
                        Color.Transparent
                    )
                ),
                topLeft = Offset(0f, size.height - 1.2.dp.toPx()),
                size = Size(size.width, 1.2.dp.toPx())
            )
        }
        .border(
            width = 0.9.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (colors.isDark) 0.28f else 0.90f),
                    accent.copy(alpha = if (colors.isDark) 0.38f else 0.58f),
                    Color.White.copy(alpha = if (colors.isDark) 0.08f else 0.25f)
                )
            ),
            shape = shape
        )
}

/**
 * Material 2: Atmospheric Mist Glass (for Weather panel)
 */
fun Modifier.novaAtmosphericGlass(
    radius: Dp = NovaTokens.Radius.Card
): Modifier = composed {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(radius)
    val top = if (colors.isDark) Color(0xBF1B2434) else Color(0xD9F0F6FF)
    val mid = if (colors.isDark) Color(0x9E121926) else Color(0xB8FFFFFF)
    val bot = if (colors.isDark) Color(0xB30B0F17) else Color(0xA6E6EEF8)
    val inf = rememberInfiniteTransition(label = "atmo_glow")
    val sheenX by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(4800, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "atmo_x"
    )

    this
        .shadow(
            elevation = if (colors.isDark) 10.dp else 6.dp,
            shape = shape,
            ambientColor = Color(0xFF38BDF8).copy(alpha = 0.14f),
            spotColor = Color.Black.copy(alpha = 0.55f)
        )
        .clip(shape)
        .background(Brush.verticalGradient(listOf(top, mid, bot)), shape)
        .drawWithContent {
            drawContent()
            // Living sky-mist shimmer sweep
            val sx = size.width * sheenX
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF38BDF8).copy(alpha = if (colors.isDark) 0.11f else 0.14f),
                        Color.White.copy(alpha = if (colors.isDark) 0.08f else 0.16f),
                        Color.Transparent
                    ),
                    start = Offset(sx - size.width * 0.35f, 0f),
                    end = Offset(sx + size.width * 0.35f, size.height)
                )
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = if (colors.isDark) 0.28f else 0.85f),
                        Color.Transparent
                    )
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, 1.2.dp.toPx())
            )
        }
        .border(
            width = 0.9.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (colors.isDark) 0.32f else 0.92f),
                    Color(0xFF94A3B8).copy(alpha = if (colors.isDark) 0.35f else 0.45f),
                    Color.White.copy(alpha = if (colors.isDark) 0.10f else 0.20f)
                )
            ),
            shape = shape
        )
}

/**
 * Material 3: Brushed Titanium Telemetry Panel (for System Health / Battery)
 */
fun Modifier.novaPrecisionTelemetryPanel(
    radius: Dp = NovaTokens.Radius.Card,
    accent: Color = Color(0xFF4ADE80)
): Modifier = composed {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(radius)
    val top = if (colors.isDark) Color(0xCC161A20) else Color(0xD9F8FAFC)
    val bot = if (colors.isDark) Color(0xCC0A0C10) else Color(0xB8EDF2F7)
    val inf = rememberInfiniteTransition(label = "tele_glow")
    val sheenX by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(4400, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tele_x"
    )

    this
        .shadow(
            elevation = if (colors.isDark) 10.dp else 6.dp,
            shape = shape,
            ambientColor = accent.copy(alpha = 0.14f),
            spotColor = Color.Black.copy(alpha = 0.60f)
        )
        .clip(shape)
        .background(Brush.linearGradient(listOf(top, bot)), shape)
        .drawWithContent {
            drawContent()
            // Living telemetry shimmer sweep
            val sx = size.width * sheenX
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        accent.copy(alpha = if (colors.isDark) 0.12f else 0.15f),
                        Color.Transparent
                    ),
                    start = Offset(sx - size.width * 0.28f, 0f),
                    end = Offset(sx + size.width * 0.28f, size.height)
                )
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = if (colors.isDark) 0.22f else 0.80f),
                        accent.copy(alpha = 0.25f),
                        Color.Transparent
                    )
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, 1.1.dp.toPx())
            )
        }
        .border(
            width = 0.9.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (colors.isDark) 0.26f else 0.90f),
                    accent.copy(alpha = if (colors.isDark) 0.32f else 0.42f),
                    Color(0xFF64748B).copy(alpha = 0.22f)
                )
            ),
            shape = shape
        )
}

/**
 * Material 4: Anodized Glass Shortcut Tile (for 6 Quick Action Cards)
 */
fun Modifier.novaBrushedTile(
    radius: Dp = NovaTokens.Radius.Tile,
    identityTint: Color
): Modifier = composed {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(radius)
    val top = if (colors.isDark) Color(0xBF1C212D) else Color(0xDBFFFFFF)
    val bot = if (colors.isDark) Color(0xBA0C0E14) else Color(0xBAFAF5EA)
    val inf = rememberInfiniteTransition(label = "tile_glow")
    val sheenX by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(3900, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tile_x"
    )

    this
        .shadow(
            elevation = if (colors.isDark) 6.dp else 4.dp,
            shape = shape,
            ambientColor = identityTint.copy(alpha = 0.16f),
            spotColor = Color.Black.copy(alpha = 0.50f)
        )
        .clip(shape)
        .background(Brush.verticalGradient(listOf(top, bot)), shape)
        .drawWithContent {
            drawContent()
            // Living identity-tinted shimmer sweep inside every tile/button
            val sx = size.width * sheenX
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        identityTint.copy(alpha = if (colors.isDark) 0.15f else 0.18f),
                        Color.White.copy(alpha = if (colors.isDark) 0.08f else 0.18f),
                        Color.Transparent
                    ),
                    start = Offset(sx - size.width * 0.36f, 0f),
                    end = Offset(sx + size.width * 0.36f, size.height)
                )
            )
            // Liquid glass glossy upper meniscus
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (colors.isDark) 0.13f else 0.44f),
                    1f to Color.Transparent
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, size.height * 0.45f)
            )
            // Top specular sheen
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = if (colors.isDark) 0.38f else 0.92f), Color.Transparent)
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, 1.2.dp.toPx())
            )
            // Bottom-edge identity refraction bounce
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, identityTint.copy(alpha = if (colors.isDark) 0.40f else 0.46f), Color.Transparent)
                ),
                topLeft = Offset(0f, size.height - 1.3.dp.toPx()),
                size = Size(size.width, 1.3.dp.toPx())
            )
        }
        .border(
            width = 0.85.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (colors.isDark) 0.28f else 0.85f),
                    identityTint.copy(alpha = if (colors.isDark) 0.22f else 0.32f)
                )
            ),
            shape = shape
        )
}

/**
 * Precision Interactive Touch Feedback:
 * - Smooth spring scale + subtle elevation + diagonal light sweep + optional haptic
 */
fun Modifier.novaInteractiveTouch(
    enableHaptic: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val colors = LocalAppColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var pressed by remember { mutableStateOf(false) }
    var componentSize by remember { mutableStateOf(IntSize.Zero) }
    var touchPos by remember { mutableStateOf(Offset.Unspecified) }
    val ripple = remember { Animatable(1f) }

    // Authentic iOS Liquid Glass jelly physics (squash + elastic snap-back)
    val jellySpring = remember {
        spring<Float>(dampingRatio = 0.44f, stiffness = 420f)
    }
    val pullSpring = remember {
        spring<Float>(dampingRatio = 0.56f, stiffness = 340f)
    }

    val scaleX by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = jellySpring,
        label = "ios_liquid_sx"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (pressed) 0.915f else 1f,
        animationSpec = jellySpring,
        label = "ios_liquid_sy"
    )
    val glassLift by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(if (pressed) 90 else 280, easing = FastOutSlowInEasing),
        label = "ios_glass_lift"
    )

    // Magnetic parallax leaning toward finger
    val normX = if (pressed && touchPos != Offset.Unspecified && componentSize.width > 0) {
        ((touchPos.x / componentSize.width) - 0.5f).coerceIn(-0.6f, 0.6f)
    } else 0f
    val normY = if (pressed && touchPos != Offset.Unspecified && componentSize.height > 0) {
        ((touchPos.y / componentSize.height) - 0.5f).coerceIn(-0.6f, 0.6f)
    } else 0f

    val shiftX by animateFloatAsState(
        targetValue = normX * 14f,
        animationSpec = pullSpring,
        label = "ios_pull_x"
    )
    val shiftY by animateFloatAsState(
        targetValue = normY * 14f,
        animationSpec = pullSpring,
        label = "ios_pull_y"
    )

    this
        .onSizeChanged { componentSize = it }
        .graphicsLayer {
            this.scaleX = scaleX
            this.scaleY = scaleY
            translationX = shiftX
            translationY = shiftY
        }
        .drawWithContent {
            drawContent()

            // Soft circular finger-tracking convex specular lens spotlight (never draws a sharp box)
            if (glassLift > 0.01f && touchPos != Offset.Unspecified) {
                val lensR = (minOf(size.width, size.height) * 0.62f).coerceAtLeast(24f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.28f * glassLift),
                            colors.glowColor.copy(alpha = 0.12f * glassLift),
                            Color.Transparent
                        ),
                        center = touchPos,
                        radius = lensR
                    ),
                    radius = lensR,
                    center = touchPos
                )
            }

            // Fast circular refractive flash ripple on tap (clipped inside bounds by circle radius)
            val rp = ripple.value
            if (rp < 0.99f && touchPos != Offset.Unspecified) {
                val maxR = minOf(size.width, size.height) * 0.68f
                val r = (6f + rp * maxR).coerceAtLeast(1f)
                val alpha = (1f - rp) * 0.22f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = alpha * 1.15f),
                            Color.Transparent
                        ),
                        center = touchPos,
                        radius = r
                    ),
                    radius = r,
                    center = touchPos
                )
            }
        }
        .pointerInput(onClick) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startPos = down.position
                touchPos = startPos
                pressed = true
                if (enableHaptic) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                scope.launch {
                    ripple.snapTo(0f)
                    ripple.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                }

                var draggedTooFar = false
                val touchSlop = viewConfiguration.touchSlop * 2.2f
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) {
                        pressed = false
                        if (!draggedTooFar && change != null) {
                            onClick()
                        }
                        break
                    }
                    touchPos = change.position
                    val dist = (change.position - startPos).getDistance()
                    if (dist > touchSlop) {
                        draggedTooFar = true
                    }
                }
            }
        }
}

/**
 * Reusable liquid-glass shimmer loading modifier for any card, row, or placeholder.
 */
fun Modifier.novaShimmerLoading(
    radius: Dp = NovaTokens.Radius.Tile
): Modifier = composed {
    val colors = LocalAppColors.current
    val inf = rememberInfiniteTransition(label = "nova_shimmer")
    val progress by inf.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing)),
        label = "shimmer_x"
    )
    val base = if (colors.isDark) Color(0xFF1A1F2B) else Color(0xFFEDE8DC)
    val peak = if (colors.isDark) Color(0xFF2B3244) else Color(0xFFFFFFFF)
    this
        .clip(RoundedCornerShape(radius))
        .background(base)
        .drawWithContent {
            drawContent()
            val x = size.width * progress
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, peak.copy(alpha = 0.72f), Color.Transparent),
                    start = Offset(x - size.width * 0.35f, 0f),
                    end = Offset(x + size.width * 0.35f, size.height)
                )
            )
        }
}
