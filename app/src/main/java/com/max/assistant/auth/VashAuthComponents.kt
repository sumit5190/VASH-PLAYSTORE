package com.max.assistant.auth

import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.LiquidGlassElasticIntensity
import com.max.assistant.R
import com.max.assistant.liquidGlassElastic
import com.max.assistant.theme.AppFontFamily
import com.max.assistant.theme.GoogleGIcon
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ── GPU AGSL Flowing Liquid Gold Aurora Shader (Android 13+) ─────────
private const val VASH_AURORA_AGSL = """
    uniform float2 uResolution;
    uniform float uTime;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / uResolution;
        float aspect = uResolution.x / max(uResolution.y, 1.0);
        float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.24);

        // Two silky interfering fluid ribbons
        float w1 = sin(p.x * 3.1 + uTime * 0.65) * 0.085 + cos(p.x * 1.9 - uTime * 0.42) * 0.045;
        float w2 = cos(p.x * 2.6 - uTime * 0.55) * 0.095 + sin(p.x * 4.0 + uTime * 0.72) * 0.032;

        float d1 = abs(p.y - w1);
        float d2 = abs(p.y - w2 - 0.06);

        float ribbon1 = exp(-d1 * 11.5);
        float ribbon2 = exp(-d2 * 14.0);
        float bloom = exp(-length(p * float2(0.85, 1.25)) * 2.6);

        // Champagne gold, warm amber & pearl specular highlights
        half3 goldCore = half3(1.0, 0.84, 0.34);
        half3 amberDeep = half3(0.68, 0.42, 0.06);
        half3 pearl = half3(1.0, 0.96, 0.82);

        half3 col = amberDeep * half(bloom * 0.46)
                  + goldCore * half(ribbon1 * 0.40 + ribbon2 * 0.24)
                  + pearl * half(pow(ribbon1, 3.0) * 0.32);

        // Fade cleanly downward so bottom sheet sits over rich darkness
        float vMask = smoothstep(0.72, 0.14, uv.y);
        return half4(col * half(vMask), 1.0);
    }
"""

// ── 1. Glowing Top Brand Row (App Logo + Orbital Arc + Live Dot) ─────
@Composable
fun VashTopBrandRow(wavePhase: Float) {
    val dotAlpha = 0.45f + 0.55f * abs(sin(wavePhase * 1.6f))
    val glowPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { style = AndroidPaint.Style.FILL }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(52.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    drawIntoCanvas { canvas ->
                        glowPaint.color = android.graphics.Color.argb(
                            (120 * dotAlpha).toInt().coerceIn(50, 150),
                            243, 198, 79
                        )
                        glowPaint.maskFilter = BlurMaskFilter(11.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                        canvas.nativeCanvas.drawCircle(cx, cy, 18.dp.toPx(), glowPaint)
                    }
                    rotate(degrees = (wavePhase * 57.3f) % 360f, pivot = Offset(cx, cy)) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(
                                    Color(0xFFFFF4C2),
                                    VashAuthColors.Gold,
                                    Color.Transparent,
                                    VashAuthColors.Champagne.copy(alpha = 0.45f),
                                    Color(0xFFFFF4C2)
                                ),
                                center = Offset(cx, cy)
                            ),
                            radius = 23.dp.toPx(),
                            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(VashAuthColors.PureBlack)
                        .border(1.dp, VashAuthColors.Gold.copy(alpha = 0.75f), CircleShape)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "Vash AI",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Vash AI",
                        fontFamily = AppFontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = VashAuthColors.Ivory,
                        letterSpacing = (-0.2).sp
                    )
                    Box(
                        modifier = Modifier
                            .size(6.5.dp)
                            .background(VashAuthColors.Gold.copy(alpha = dotAlpha), CircleShape)
                    )
                }
                Text(
                    text = "VOICE INTELLIGENCE",
                    fontFamily = AppFontFamily,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = VashAuthColors.Champagne.copy(alpha = 0.78f),
                    letterSpacing = 1.8.sp
                )
            }
        }
    }
}

// ── 2. GPU AGSL Flowing Liquid Gold Aurora + Drifting Bokeh ──────────
@Composable
fun VashCanvasWaves(wavePhase: Float) {
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(VASH_AURORA_AGSL) }.getOrNull()
        } else null
    }
    val path1 = remember { Path() }
    val path2 = remember { Path() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shader.setFloatUniform("uResolution", w, h)
            shader.setFloatUniform("uTime", wavePhase * 1.6f)
            drawRect(brush = ShaderBrush(shader), size = size)
        } else {
            // Rich glowing Canvas fallback for Android 12 and below
            drawCircle(
                brush = Brush.radialGradient(
                    0f to VashAuthColors.Gold.copy(alpha = 0.28f),
                    0.48f to Color(0xFF8C5A08).copy(alpha = 0.14f),
                    1f to Color.Transparent,
                    center = Offset(w * (0.45f + 0.1f * sin(wavePhase)), h * 0.20f),
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = Offset(w * (0.45f + 0.1f * sin(wavePhase)), h * 0.20f)
            )
            path1.reset()
            path2.reset()
            val yBase = h * 0.26f
            val steps = 40
            for (i in 0..steps) {
                val nx = i.toFloat() / steps
                val x = nx * w
                val y1 = yBase + sin(nx * 4.2f + wavePhase) * 20.dp.toPx()
                val y2 = yBase + 16.dp.toPx() + cos(nx * 3.6f - wavePhase * 0.7f) * 22.dp.toPx()
                if (i == 0) {
                    path1.moveTo(x, y1)
                    path2.moveTo(x, y2)
                } else {
                    path1.lineTo(x, y1)
                    path2.lineTo(x, y2)
                }
            }
            drawPath(
                path = path1,
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, VashAuthColors.Gold.copy(alpha = 0.55f), Color(0xFFFFF4C2).copy(alpha = 0.45f), Color.Transparent)
                ),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )
            drawPath(
                path = path2,
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.20f), VashAuthColors.Champagne.copy(alpha = 0.35f), Color.Transparent)
                ),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Background bokeh dots removed for a clean, distraction-free aurora canvas.
    }
}

// ── 3. Glowing Frosted Sheet Top Rim Halo ──────────────────────────────
@Composable
fun VashSheetGlowBackdrop(breathGlow: Float, modifier: Modifier = Modifier) {
    val glowPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { style = AndroidPaint.Style.STROKE }
    }
    Canvas(modifier = modifier) {
        val r = 34.dp.toPx()
        drawIntoCanvas { canvas ->
            glowPaint.strokeWidth = 3.dp.toPx()
            glowPaint.color = android.graphics.Color.argb(
                (125 * breathGlow).toInt().coerceIn(55, 165),
                245, 200, 82
            )
            glowPaint.maskFilter = BlurMaskFilter(14.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            canvas.nativeCanvas.drawRoundRect(
                0f, 0f, size.width, size.height + r,
                r, r, glowPaint
            )
        }
    }
}

// ── 4. Separate Liquid Glass Feature Cards (8dp gaps) ───────────────
@Composable
fun VashFeatureHighlightList() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        VashFeatureHighlightCard(
            icon = Icons.Outlined.MicNone,
            title = "Hands-Free Voice Control",
            subtitle = "Call, message & control apps naturally"
        )
        VashFeatureHighlightCard(
            icon = Icons.Outlined.AutoAwesome,
            title = "Live Vision & Context",
            subtitle = "Instant screen & camera understanding"
        )
        VashFeatureHighlightCard(
            icon = Icons.Outlined.VerifiedUser,
            title = "One-Tap Google Sync",
            subtitle = "Secure access tied to your Google ID"
        )
    }
}

@Composable
private fun VashFeatureHighlightCard(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    val cardShape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassElastic(
                shape = cardShape,
                intensity = LiquidGlassElasticIntensity.LARGE,
                glowColor = VashAuthColors.Champagne
            )
            .clip(cardShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0x28FFFFFF),
                        Color(0x14171D29),
                        Color(0x1E0D1119)
                    )
                ),
                cardShape
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.42f),
                        VashAuthColors.Champagne.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.08f)
                    )
                ),
                shape = cardShape
            )
    ) {
        // Soft top glass highlight sheen
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(18.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.14f), Color.Transparent)
                    )
                )
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(VashAuthColors.Champagne.copy(alpha = 0.13f))
                    .border(0.8.dp, VashAuthColors.Champagne.copy(alpha = 0.40f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = VashAuthColors.Champagne,
                    modifier = Modifier.size(17.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = title,
                    fontFamily = AppFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = VashAuthColors.Ivory
                )
                Text(
                    text = subtitle,
                    fontFamily = AppFontFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    color = VashAuthColors.SoftGrey
                )
            }
        }
    }
}

// ── 5. Illuminated Flagship Google Sign-In Button ────────────────────
@Composable
fun VashGoogleHeroButton(
    isLoading: Boolean,
    enabled: Boolean = !isLoading,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val flashAnim = remember { Animatable(0f) }

    LaunchedEffect(pressed) {
        if (pressed) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            flashAnim.snapTo(1f)
            flashAnim.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
        }
    }

    val inf = rememberInfiniteTransition(label = "vash_google_hero_btn")
    val sheen by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(tween(3400, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "g_sheen"
    )
    val pulse by inf.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(2200, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "g_pulse"
    )

    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 360f),
        label = "g_scale"
    )
    val pressBoost by animateFloatAsState(
        targetValue = if (pressed) 1.45f else 1f,
        animationSpec = tween(if (pressed) 90 else 260),
        label = "g_boost"
    )
    val glowPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { style = AndroidPaint.Style.FILL }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled && !isLoading,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // Outer Champagne Gold halo
        Canvas(modifier = Modifier.fillMaxSize()) {
            val hInset = 4.dp.toPx()
            val vInset = 6.dp.toPx()
            val r = (size.height - vInset * 2) / 2f
            val eff = (pulse * pressBoost).coerceIn(0.5f, 1.65f)
            drawIntoCanvas { canvas ->
                glowPaint.color = android.graphics.Color.argb((85 * eff).toInt().coerceIn(0, 165), 243, 198, 79)
                glowPaint.maskFilter = BlurMaskFilter(18.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                canvas.nativeCanvas.drawRoundRect(hInset, vInset, size.width - hInset, size.height - vInset, r, r, glowPaint)

                glowPaint.color = android.graphics.Color.argb((110 * eff).toInt().coerceIn(0, 185), 255, 229, 143)
                glowPaint.maskFilter = BlurMaskFilter(7.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                canvas.nativeCanvas.drawRoundRect(hInset, vInset, size.width - hInset, size.height - vInset, r, r, glowPaint)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .height(54.dp)
                .liquidGlassElastic(
                    shape = RoundedCornerShape(100.dp),
                    intensity = LiquidGlassElasticIntensity.MEDIUM,
                    glowColor = VashAuthColors.Champagne
                )
                .clip(RoundedCornerShape(100.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0x665B430C),
                            Color(0x52342607),
                            Color(0x661C1504)
                        )
                    )
                )
                .border(
                    1.2.dp,
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFFFFF5C8).copy(alpha = 0.92f),
                            VashAuthColors.Gold.copy(alpha = 0.85f),
                            VashAuthColors.Champagne.copy(alpha = 0.45f)
                        )
                    ),
                    RoundedCornerShape(100.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            // Subtle top glass reflection
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(22.dp)
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.Transparent)))
            )
            // Moving gold-ivory sheen sweep + tap flash
            Canvas(modifier = Modifier.matchParentSize()) {
                val sx = size.width * sheen
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, VashAuthColors.Champagne.copy(alpha = 0.16f), Color.Transparent),
                        start = Offset(sx - 64f, 0f),
                        end = Offset(sx + 64f, size.height)
                    )
                )
                val f = flashAnim.value
                if (f > 0.01f) drawRect(color = VashAuthColors.Champagne.copy(alpha = f * 0.22f))
            }

            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = VashAuthColors.Champagne,
                        strokeWidth = 2.2.dp,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "Connecting Google...",
                        fontFamily = AppFontFamily,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VashAuthColors.Ivory
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        GoogleGIcon(modifier = Modifier.size(17.dp))
                    }
                    Text(
                        text = "Continue with Google",
                        fontFamily = AppFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = VashAuthColors.Ivory,
                        letterSpacing = 0.15.sp
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = VashAuthColors.Champagne,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

// ── 6. Security Pill & Legal Footer ──────────────────────────────────
@Composable
fun VashTrustFooter(
    onTermsClick: () -> Unit,
    onPrivacyClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(100.dp))
                .background(Color(0xFF121722))
                .border(0.7.dp, VashAuthColors.Hairline, RoundedCornerShape(100.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = VashAuthColors.Champagne,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "One-tap Google Sign-In • No password needed",
                fontFamily = AppFontFamily,
                fontSize = 11.sp,
                color = VashAuthColors.SoftGrey
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "By continuing, you agree to our ",
                fontFamily = AppFontFamily,
                fontSize = 11.sp,
                color = VashAuthColors.DimGrey
            )
            Text(
                text = "Terms",
                fontFamily = AppFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = VashAuthColors.Champagne.copy(alpha = 0.85f),
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clickable { onTermsClick() }
            )
            Text(
                text = " & ",
                fontFamily = AppFontFamily,
                fontSize = 11.sp,
                color = VashAuthColors.DimGrey
            )
            Text(
                text = "Privacy Policy",
                fontFamily = AppFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = VashAuthColors.Champagne.copy(alpha = 0.85f),
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clickable { onPrivacyClick() }
            )
        }
    }
}

// ── 7. Feedback Banner ───────────────────────────────────────────────
@Composable
fun VashStatusMessage(errorMsg: String?, infoMsg: String?) {
    if (!errorMsg.isNullOrBlank()) {
        Text(
            text = errorMsg,
            fontFamily = AppFontFamily,
            fontSize = 11.5.sp,
            color = VashAuthColors.ErrorText,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(VashAuthColors.ErrorBg, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
    if (!infoMsg.isNullOrBlank()) {
        Text(
            text = infoMsg,
            fontFamily = AppFontFamily,
            fontSize = 11.5.sp,
            color = VashAuthColors.Champagne,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(VashAuthColors.InfoBg, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}
