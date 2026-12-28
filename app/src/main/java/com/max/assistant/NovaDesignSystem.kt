package com.max.assistant

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.max.assistant.theme.LocalAppColors

/**
 * Unified shared shimmer clock so every card/button animates smoothly
 * with only ONE animation loop across the whole app (zero lag!).
 */
val LocalNovaShimmer = compositionLocalOf { 0.5f }
val LocalNovaShimmerState = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0.5f) }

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
    val sheenState = LocalNovaShimmerState.current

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
            // Living internal color-matched shimmer sweep (draw-phase only, zero recomposition)
            val sx = size.width * sheenState.value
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
    val sheenState = LocalNovaShimmerState.current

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
            // Living sky-mist shimmer sweep (draw-phase only, zero recomposition)
            val sx = size.width * sheenState.value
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
    val sheenState = LocalNovaShimmerState.current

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
            // Living telemetry shimmer sweep (draw-phase only, zero recomposition)
            val sx = size.width * sheenState.value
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
    val sheenX = LocalNovaShimmer.current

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
            // Living identity-tinted shimmer sweep driven by single shared clock (zero lag!)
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
 * Smooth Liquid Touch Feedback:
 * - Immediate spring swell (size grows) on press-and-hold (graphicsLayer only)
 * - Anchored elastic jelly stretch when dragging after hold (zero per-move coroutine allocation!)
 * - Quick taps fire immediately; quick swipes pass through cleanly to parent scroll
 * - Uses preloaded SoundPool for zero-lag tap/stretch/snap SFX
 */
fun Modifier.novaInteractiveTouch(
    enableHaptic: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val reduceMotion = Motion.isReduceMotion()
    val scope = rememberCoroutineScope()

    var pressed by remember { mutableStateOf(false) }
    var isDraggingStretch by remember { mutableStateOf(false) }
    var touchPos by remember { mutableStateOf(Offset.Unspecified) }

    // Plain float states during drag = ZERO coroutine allocations per move frame!
    val dragX = remember { mutableFloatStateOf(0f) }
    val dragY = remember { mutableFloatStateOf(0f) }
    val snapX = remember { Animatable(0f) }
    val snapY = remember { Animatable(0f) }
    val stretchGlow = remember { Animatable(0f) }

    val jellySpring = remember {
        spring<Float>(dampingRatio = 0.44f, stiffness = 420f)
    }
    val snapSpring = remember {
        spring<Float>(dampingRatio = 0.40f, stiffness = 320f)
    }

    val scaleX by animateFloatAsState(
        targetValue = if (!reduceMotion && pressed) 1.045f else 1f,
        animationSpec = if (reduceMotion) tween(0) else jellySpring,
        label = "ios_liquid_sx"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (!reduceMotion && pressed) 1.038f else 1f,
        animationSpec = if (reduceMotion) tween(0) else jellySpring,
        label = "ios_liquid_sy"
    )
    val glassLift by animateFloatAsState(
        targetValue = if (!reduceMotion && pressed) 1f else 0f,
        animationSpec = tween(if (pressed) 80 else 220, easing = FastOutSlowInEasing),
        label = "ios_glass_lift"
    )

    val pullScalePx = remember(density) { with(density) { 135.dp.toPx() }.coerceAtLeast(1f) }
    val pivotFadePx = remember(density) { with(density) { 22.dp.toPx() }.coerceAtLeast(1f) }
    val soundThresholdPx = remember(density) { with(density) { 28.dp.toPx() } }
    val soundStrongPx = remember(density) { with(density) { 78.dp.toPx() } }

    this
        .graphicsLayer {
            val ex = if (isDraggingStretch) dragX.floatValue else snapX.value
            val ey = if (isDraggingStretch) dragY.floatValue else snapY.value

            val extraX = 0.085f * tanh((abs(ex) / pullScalePx).toDouble()).toFloat()
            val extraY = 0.095f * tanh((abs(ey) / pullScalePx).toDouble()).toFloat()
            val squashX = extraY * 0.24f
            val squashY = extraX * 0.24f

            val pivotX = 0.5f - 0.5f * tanh((ex / pivotFadePx).toDouble()).toFloat()
            val pivotY = 0.5f - 0.5f * tanh((ey / pivotFadePx).toDouble()).toFloat()

            transformOrigin = TransformOrigin(pivotX, pivotY)
            this.scaleX = (scaleX + extraX - squashX).coerceAtLeast(0.78f)
            this.scaleY = (scaleY + extraY - squashY).coerceAtLeast(0.78f)
        }
        .drawWithContent {
            drawContent()
            val activeGlow = max(glassLift, stretchGlow.value)
            if (activeGlow > 0.01f && touchPos != Offset.Unspecified) {
                val lensR = (minOf(size.width, size.height) * 0.62f).coerceAtLeast(24f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f * activeGlow),
                            colors.glowColor.copy(alpha = 0.12f * activeGlow),
                            Color.Transparent
                        ),
                        center = touchPos,
                        radius = lensR
                    ),
                    radius = lensR,
                    center = touchPos
                )
            }
        }
        .pointerInput(onClick) {
            val touchSlop = viewConfiguration.touchSlop * 1.5f
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startPos = down.position
                val pointerId = down.id
                touchPos = startPos
                pressed = true
                if (enableHaptic) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }

                var stretchLocked = false
                var draggedBeyondSlop = false
                var stretchedSignificantly = false
                var playedStretchSound = false

                // Short hold lock lets users press-hold & stretch without breaking quick list scrolls
                val holdJob = if (!reduceMotion) {
                    scope.launch {
                        delay(110L)
                        if (!draggedBeyondSlop && pressed) {
                            stretchLocked = true
                            isDraggingStretch = true
                            dragX.floatValue = 0f
                            dragY.floatValue = 0f
                            if (enableHaptic) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            stretchGlow.animateTo(1f, tween(90))
                        }
                    }
                } else null

                fun releaseToRest() {
                    holdJob?.cancel()
                    pressed = false
                    if (isDraggingStretch) {
                        val relX = dragX.floatValue
                        val relY = dragY.floatValue
                        isDraggingStretch = false
                        dragX.floatValue = 0f
                        dragY.floatValue = 0f
                        if (abs(relX) > 0.5f || abs(relY) > 0.5f) {
                            scope.launch {
                                snapX.snapTo(relX)
                                snapX.animateTo(0f, snapSpring)
                            }
                            scope.launch {
                                snapY.snapTo(relY)
                                snapY.animateTo(0f, snapSpring)
                            }
                        }
                    }
                    scope.launch { stretchGlow.animateTo(0f, tween(200)) }
                }

                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == pointerId }

                    if (change == null || !change.pressed) {
                        holdJob?.cancel()
                        val wasTap = change != null && !draggedBeyondSlop && !stretchedSignificantly
                        if (stretchedSignificantly) {
                            SoftSwitchSound.playRubberSnap(context)
                        }
                        releaseToRest()
                        if (wasTap) {
                            SoftSwitchSound.playTap(context)
                            onClick()
                        }
                        break
                    }

                    val dx = change.position.x - startPos.x
                    val dy = change.position.y - startPos.y
                    val rawDist = (change.position - startPos).getDistance()

                    if (!stretchLocked) {
                        if (rawDist > touchSlop) {
                            draggedBeyondSlop = true
                            releaseToRest()
                            break
                        }
                        touchPos = change.position
                        continue
                    }

                    // Stretch mode active: consume drag and update raw floats directly (zero coroutine churn!)
                    change.consume()
                    if (rawDist > touchSlop * 0.7f) {
                        stretchedSignificantly = true
                    }

                    dragX.floatValue = dx * 0.45f
                    dragY.floatValue = dy * 0.45f
                    touchPos = change.position

                    val pullRatio = (rawDist / soundStrongPx).coerceIn(0f, 1f)
                    if (rawDist > soundThresholdPx && !playedStretchSound) {
                        playedStretchSound = true
                        if (enableHaptic) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        SoftSwitchSound.playRubberStretch(context, intensity = pullRatio)
                    } else if (rawDist > soundStrongPx) {
                        SoftSwitchSound.playRubberStretch(context, intensity = pullRatio)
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
    val progressState = inf.animateFloat(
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
            val x = size.width * progressState.value
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, peak.copy(alpha = 0.72f), Color.Transparent),
                    start = Offset(x - size.width * 0.35f, 0f),
                    end = Offset(x + size.width * 0.35f, size.height)
                )
            )
        }
}
