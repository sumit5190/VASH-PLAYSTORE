package com.max.assistant.theme

import android.graphics.BlurMaskFilter
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.max.assistant.R
import kotlin.math.cos
import kotlin.math.sin

val BgDark = LightBgPearl
val MJPurple = LightGoldNeon
val MJPink = LightGoldBright
val UserCyan = DarkSilverNeon
val SubText = LightTextTaupe
val CardBg = LightGlassSurface
val CardBorder = Color(0x88D4AF37)
val InputBg = Color(0x9EFFFFFF)

data class AppColors(
    val bgDeep: Color,
    val textDark: Color,
    val textMuted: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val inputBg: Color,
    val lineCol: Color,
    val glowColor: Color,
    val glowIntensity: Float,
    val isDark: Boolean = false,
    val accentSecondary: Color = glowColor,
    val glassHighlight: Color = Color.White.copy(alpha = 0.88f),
    val onAccent: Color = Color(0xFF0A0A0A)
)

val LightColors = AppColors(
    bgDeep = LightBgPearl,
    textDark = LightTextObsidian,
    textMuted = LightTextTaupe,
    cardBg = LightGlassSurface,
    cardBorder = Color(0x99D4AF37),
    inputBg = Color(0xB3FFFFFF),
    lineCol = Color(0x4DD4AF37),
    glowColor = LightGoldNeon,
    glowIntensity = 0.35f,
    isDark = false,
    accentSecondary = LightGoldBright,
    glassHighlight = Color.White.copy(alpha = 0.92f),
    onAccent = Color(0xFF0A0A0A)
)

val DarkColors = AppColors(
    bgDeep = DarkBgObsidian,
    textDark = DarkTextPlatinum,
    textMuted = DarkTextSlate,
    cardBg = DarkGlassSurface,
    cardBorder = Color(0x70E2E8F0),
    inputBg = Color(0x990D0F14),
    lineCol = Color(0x38E2E8F0),
    glowColor = DarkSilverNeon,
    glowIntensity = 0.45f,
    isDark = true,
    accentSecondary = DarkSilverMuted,
    glassHighlight = Color.White.copy(alpha = 0.34f),
    onAccent = Color(0xFF000000)
)

val LocalAppColors = staticCompositionLocalOf { LightColors }

/**
 * iPhone-inspired Liquid Glass card modifier:
 * - Translucent frosted glass gradient so background art & bubbles shine through
 * - Soft outer neon aura (Gold in light mode, Silver in dark mode)
 * - Crisp top-left specular rim highlight + neon border
 */
fun Modifier.neonGlassCard(
    radius: Dp = 24.dp,
    accent: Color? = null,
    borderWidth: Dp = 1.dp,
    glowRadius: Dp = 12.dp
): Modifier = composed {
    val colors = LocalAppColors.current
    val neon = accent ?: colors.glowColor
    val shape = RoundedCornerShape(radius)

    val glassTop = if (colors.isDark) Color(0xB8181C26) else Color(0xCCFFFFFF)
    val glassMid = if (colors.isDark) Color(0x9410131A) else Color(0xB0FFFDF7)
    val glassBottom = if (colors.isDark) Color(0x8A090B10) else Color(0x94FFF7E6)

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (colors.isDark) 0.36f else 0.95f),
            neon.copy(alpha = if (colors.isDark) 0.48f else 0.72f),
            colors.accentSecondary.copy(alpha = if (colors.isDark) 0.16f else 0.30f),
            neon.copy(alpha = if (colors.isDark) 0.42f else 0.62f)
        )
    )

    this
        .shadow(
            elevation = if (colors.isDark) 8.dp else 6.dp,
            shape = shape,
            ambientColor = neon.copy(alpha = if (colors.isDark) 0.22f else 0.18f),
            spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.65f else 0.18f)
        )
        .clip(shape)
        .background(Brush.verticalGradient(listOf(glassTop, glassMid, glassBottom)), shape)
        .drawWithContent {
            drawContent()
            // Subtle inner top specular reflection strip
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = if (colors.isDark) 0.24f else 0.72f),
                        neon.copy(alpha = if (colors.isDark) 0.26f else 0.35f),
                        Color.Transparent
                    )
                ),
                topLeft = Offset(0f, 0f),
                size = androidx.compose.ui.geometry.Size(size.width, 1.4.dp.toPx())
            )
        }
        .border(borderWidth, borderBrush, shape)
}

/**
 * Physical glass press feedback:
 * - Smooth spring scale down & bounce release
 * - Border illumination & diagonal light sweep across the glass surface
 */
fun Modifier.iosBubblePress(
    onClick: (() -> Unit)? = null
): Modifier = composed {
    val colors = LocalAppColors.current
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.962f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bubble_press"
    )
    val sweepProgress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "light_sweep"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (sweepProgress > 0.01f) {
                val sweepX = size.width * (-0.3f + 1.6f * sweepProgress)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.16f * (1f - sweepProgress * 0.4f)),
                            colors.glowColor.copy(alpha = 0.18f * (1f - sweepProgress * 0.4f)),
                            Color.Transparent
                        ),
                        start = Offset(sweepX - 70.dp.toPx(), 0f),
                        end = Offset(sweepX + 70.dp.toPx(), size.height)
                    )
                )
            }
        }
        .then(
            if (onClick != null) {
                Modifier.pointerInput(onClick) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            tryAwaitRelease()
                            pressed = false
                        },
                        onTap = { onClick() }
                    )
                }
            } else {
                Modifier
            }
        )
}

/**
 * Full-screen Liquid Glass background with custom wallpaper image + gently floating iOS glass bubbles.
 */
@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    homeFade: Float = 1f,
    reactorActive: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalAppColors.current
    val reactorPower by animateFloatAsState(
        targetValue = if (reactorActive) 1f else 0f,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "reactor_power"
    )
    val inf = rememberInfiniteTransition(label = "reactor_pulse")
    val pulse by inf.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "reactor_breath"
    )
    val clampedHome = homeFade.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (colors.isDark) Color(0xFF050609) else colors.bgDeep)
    ) {
        if (clampedHome > 0.01f) {
            Image(
                painter = painterResource(
                    id = if (colors.isDark) R.drawable.bg_dark_glass else R.drawable.bg_light_glass
                ),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = if (colors.isDark) {
                    // Dim steel Arc Reactor when OFF; full bright illumination when Tap to Talk is ON
                    clampedHome * (0.42f + 0.58f * reactorPower)
                } else {
                    clampedHome
                },
                modifier = Modifier.fillMaxSize()
            )

            // Active-only Arc Reactor champagne-gold / white power-up halo around the top-center ring
            if (colors.isDark && reactorPower > 0.02f) {
                val powerAlpha = clampedHome * reactorPower * pulse
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.26f
                            val ringR = size.width * 0.29f
                            // Soft radial glow radiating from the Arc Reactor coils ONLY when active
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.0f to Color.Transparent,
                                    0.42f to Color.Transparent,
                                    0.64f to Color(0xFFFFE599).copy(alpha = 0.22f * powerAlpha),
                                    0.78f to Color(0xFFF3C64F).copy(alpha = 0.16f * powerAlpha),
                                    1.0f to Color.Transparent,
                                    center = Offset(cx, cy),
                                    radius = ringR * 1.45f
                                ),
                                radius = ringR * 1.45f,
                                center = Offset(cx, cy)
                            )
                        }
                )
            }

            // Subtle dark readability scrim so cards & text remain crisp
            if (colors.isDark) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0x26000000),
                                0.45f to Color(0x14000000),
                                1f to Color(0x4D000000)
                            )
                        )
                )
            }
        }

        content()
    }
}

@Composable
fun NovaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val appColors = if (darkTheme) DarkColors else LightColors
    val materialColorScheme = if (darkTheme) {
        darkColorScheme(
            primary = appColors.glowColor,
            onPrimary = appColors.onAccent,
            secondary = appColors.accentSecondary,
            background = appColors.bgDeep,
            surface = appColors.cardBg,
            onBackground = appColors.textDark,
            onSurface = appColors.textDark
        )
    } else {
        lightColorScheme(
            primary = appColors.glowColor,
            onPrimary = appColors.onAccent,
            secondary = appColors.accentSecondary,
            background = appColors.bgDeep,
            surface = appColors.cardBg,
            onBackground = appColors.textDark,
            onSurface = appColors.textDark
        )
    }

    CompositionLocalProvider(
        LocalAppColors provides appColors,
        LocalTextStyle provides TextStyle(fontFamily = AppFontFamily, color = appColors.textDark)
    ) {
        MaterialTheme(
            colorScheme = materialColorScheme,
            typography = AppTypography,
            content = content
        )
    }
}

/**
 * Authentic 4-color Google 'G' vector icon.
 */
@Composable
fun GoogleGIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = size.minDimension
        val stroke = s * 0.19f
        val inset = stroke * 0.55f
        val arcSize = Size(s - inset * 2f, s - inset * 2f)
        val topLeft = Offset(inset, inset)
        val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Butt)

        // Red (top-left)
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = 200f,
            sweepAngle = 115f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = strokeStyle
        )
        // Yellow (left)
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 140f,
            sweepAngle = 62f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = strokeStyle
        )
        // Green (bottom)
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 42f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = strokeStyle
        )
        // Blue (right arc + crossbar)
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -5f,
            sweepAngle = 50f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = strokeStyle
        )
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(s * 0.52f, s * 0.5f),
            end = Offset(s - inset * 0.6f, s * 0.5f),
            strokeWidth = stroke,
            cap = StrokeCap.Butt
        )
    }
}

/**
 * Crisp YouTube rounded-rectangle play badge icon.
 */
@Composable
fun YouTubeIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height * 0.74f
        val top = (size.height - h) / 2f
        drawRoundRect(
            color = Color(0xFFFF0000),
            topLeft = Offset(0f, top),
            size = Size(w, h),
            cornerRadius = CornerRadius(h * 0.28f, h * 0.28f)
        )
        val tri = Path().apply {
            val cx = w * 0.52f
            val cy = size.height * 0.5f
            val r = h * 0.27f
            moveTo(cx - r * 0.72f, cy - r)
            lineTo(cx + r * 1.1f, cy)
            lineTo(cx - r * 0.72f, cy + r)
            close()
        }
        drawPath(path = tri, color = Color.White)
    }
}
