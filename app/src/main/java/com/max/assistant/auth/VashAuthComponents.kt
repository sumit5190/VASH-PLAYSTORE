package com.max.assistant.auth

import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.R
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

// ── 4. Illuminated Mode Switcher (Sign in | Create account) ──────────
@Composable
fun VashMinimalModeTabs(
    isSignUpMode: Boolean,
    onSelect: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF141822))
            .border(0.8.dp, VashAuthColors.Champagne.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .padding(4.dp)
    ) {
        ModeItem(Modifier.weight(1f), "Sign in", !isSignUpMode) { onSelect(false) }
        ModeItem(Modifier.weight(1f), "Create account", isSignUpMode) { onSelect(true) }
    }
}

@Composable
private fun ModeItem(
    modifier: Modifier,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val fg by animateColorAsState(
        targetValue = if (selected) Color(0xFF0A0803) else VashAuthColors.SoftGrey,
        animationSpec = tween(220),
        label = "mode_fg"
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (selected) {
                    Modifier.background(
                        Brush.horizontalGradient(listOf(Color(0xFFE5A93C), Color(0xFFFFE58F), Color(0xFFF3C64F)))
                    )
                } else Modifier
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = AppFontFamily,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
            color = fg
        )
    }
}

// ── 5. Showstopper Illuminated Gold Metallic Primary Button ────────────
@Composable
fun VashPrimaryButton(
    label: String,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val flashAnim = remember { Animatable(0f) }

    val inf = rememberInfiniteTransition(label = "vash_pri_btn")
    val sheen by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(tween(3400, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "pri_sheen"
    )
    val pulse by inf.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(2200, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "pri_pulse"
    )

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.955f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 420f),
        label = "pri_scale"
    )
    val pressBoost by animateFloatAsState(
        targetValue = if (pressed) 1.5f else 1f,
        animationSpec = tween(if (pressed) 90 else 260),
        label = "pri_boost"
    )
    val glowPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { style = AndroidPaint.Style.FILL }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp) // Room for unclipped outer golden halo!
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .pointerInput(isLoading, onClick) {
                if (isLoading) return@pointerInput
                detectTapGestures(
                    onPress = {
                        pressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch {
                            flashAnim.snapTo(1f)
                            flashAnim.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
                        }
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Real unclipped BlurMaskFilter outer golden glow halo
        Canvas(modifier = Modifier.fillMaxSize()) {
            val hInset = 4.dp.toPx()
            val vInset = 6.dp.toPx()
            val r = (size.height - vInset * 2) / 2f
            val eff = (pulse * pressBoost).coerceIn(0.5f, 1.65f)
            drawIntoCanvas { canvas ->
                glowPaint.color = android.graphics.Color.argb((105 * eff).toInt().coerceIn(0, 185), 255, 205, 65)
                glowPaint.maskFilter = BlurMaskFilter(20.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                canvas.nativeCanvas.drawRoundRect(hInset, vInset, size.width - hInset, size.height - vInset, r, r, glowPaint)

                glowPaint.color = android.graphics.Color.argb((140 * eff).toInt().coerceIn(0, 215), 255, 236, 150)
                glowPaint.maskFilter = BlurMaskFilter(8.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                canvas.nativeCanvas.drawRoundRect(hInset, vInset, size.width - hInset, size.height - vInset, r, r, glowPaint)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .height(54.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(
                    Brush.horizontalGradient(
                        0.00f to Color(0xFFB87F12),
                        0.22f to Color(0xFFF3C64F),
                        0.50f to Color(0xFFFFF3B8),
                        0.78f to Color(0xFFF3C64F),
                        1.00f to Color(0xFFB87F12)
                    )
                )
                .border(
                    1.2.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.88f), Color(0xFFF3C64F), Color(0xFF9C6908))),
                    RoundedCornerShape(100.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            // Glossy top bevel reflection
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(23.dp)
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.Transparent)))
            )
            // Moving light beam sweep + press flash
            Canvas(modifier = Modifier.matchParentSize()) {
                val sx = size.width * sheen
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.56f), Color.Transparent),
                        start = Offset(sx - 56f, 0f),
                        end = Offset(sx + 56f, size.height)
                    )
                )
                val f = flashAnim.value
                if (f > 0.01f) drawRect(color = Color.White.copy(alpha = f * 0.42f))
            }

            if (isLoading) {
                CircularProgressIndicator(
                    color = Color(0xFF0A0803),
                    strokeWidth = 2.4.dp,
                    modifier = Modifier.size(21.dp)
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = label,
                        fontFamily = AppFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF0A0803),
                        letterSpacing = 0.2.sp
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = Color(0xFF0A0803),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

// ── 6. Glowing Dark Glass Google Button ──────────────────────────────
@Composable
fun VashGoogleSlateButton(
    enabled: Boolean,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.968f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "g_btn_scale"
    )
    val rimGlow by animateFloatAsState(
        targetValue = if (pressed) 1f else 0.35f,
        animationSpec = tween(if (pressed) 90 else 240),
        label = "g_rim_glow"
    )
    val glowPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { style = AndroidPaint.Style.STROKE }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .pointerInput(enabled, onClick) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        pressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val inset = 3.dp.toPx()
            val r = (size.height - inset * 2) / 2f
            drawIntoCanvas { canvas ->
                glowPaint.strokeWidth = 2.dp.toPx()
                glowPaint.color = android.graphics.Color.argb((115 * rimGlow).toInt().coerceIn(0, 180), 243, 198, 79)
                glowPaint.maskFilter = BlurMaskFilter(8.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                canvas.nativeCanvas.drawRoundRect(inset, inset, size.width - inset, size.height - inset, r, r, glowPaint)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF171B25), Color(0xFF0E1118))))
                .border(
                    1.dp,
                    Brush.horizontalGradient(
                        listOf(
                            VashAuthColors.Champagne.copy(alpha = if (pressed) 0.95f else 0.45f),
                            Color.White.copy(alpha = 0.25f),
                            VashAuthColors.Champagne.copy(alpha = if (pressed) 0.95f else 0.45f)
                        )
                    ),
                    RoundedCornerShape(100.dp)
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            GoogleGIcon(modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Continue with Google",
                fontFamily = AppFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = VashAuthColors.Ivory
            )
        }
    }
}

// ── 7. Glowing Focus-Halo Glass Input Field ──────────────────────────
@Composable
fun VashCleanInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: ImageVector,
    keyboardType: KeyboardType,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePassword: (() -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }
    val glow by animateFloatAsState(
        targetValue = if (focused) 1f else 0.14f,
        animationSpec = tween(240),
        label = "inp_glow"
    )
    val glowPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { style = AndroidPaint.Style.STROKE }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val inset = 3.dp.toPx()
            val r = 16.dp.toPx()
            drawIntoCanvas { canvas ->
                glowPaint.strokeWidth = 2.dp.toPx()
                glowPaint.color = android.graphics.Color.argb((125 * glow).toInt().coerceIn(0, 175), 243, 198, 79)
                glowPaint.maskFilter = BlurMaskFilter(9.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                canvas.nativeCanvas.drawRoundRect(inset, inset, size.width - inset, size.height - inset, r, r, glowPaint)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (focused) Color(0xFF191E2A) else Color(0xFF131720))
                .border(
                    if (focused) 1.25.dp else 0.85.dp,
                    if (focused) {
                        Brush.horizontalGradient(listOf(Color(0xFFFFF3B8), VashAuthColors.Gold, Color(0xFFFFF3B8)))
                    } else {
                        Brush.horizontalGradient(listOf(VashAuthColors.Champagne.copy(alpha = 0.34f), VashAuthColors.Hairline))
                    },
                    RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (focused) VashAuthColors.Gold else VashAuthColors.Champagne.copy(alpha = 0.72f),
                modifier = Modifier.size(19.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontFamily = AppFontFamily,
                        fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.44f)
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = AppFontFamily,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = VashAuthColors.Ivory
                    ),
                    cursorBrush = SolidColor(VashAuthColors.Gold),
                    visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                )
            }
            if (isPassword && onTogglePassword != null) {
                IconButton(onClick = onTogglePassword, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = "Toggle password",
                        tint = VashAuthColors.Champagne.copy(alpha = 0.75f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

// ── 8. Minimal Divider & Feedback Banner ─────────────────────────────
@Composable
fun VashMinimalDivider() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.weight(1f).height(0.7.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, VashAuthColors.Champagne.copy(alpha = 0.38f))))
        )
        Text(
            text = "OR",
            fontFamily = AppFontFamily,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = VashAuthColors.SoftGrey,
            letterSpacing = 1.4.sp
        )
        Box(
            Modifier.weight(1f).height(0.7.dp)
                .background(Brush.horizontalGradient(listOf(VashAuthColors.Champagne.copy(alpha = 0.38f), Color.Transparent)))
        )
    }
}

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
