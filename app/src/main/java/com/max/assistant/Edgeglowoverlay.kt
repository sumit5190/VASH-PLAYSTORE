package com.max.assistant

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.graphics.Paint as AndroidPaint
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.*
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment

// ── Premium Easing Curves ─────────────────────────────────────────────────────
private val SilkyEase    = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)
private val iOSEase      = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private val MaterialEase = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
private val ColorEase    = CubicBezierEasing(0.25f, 0.8f, 0.25f, 1f)
private val CinemaEase   = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

private const val WATER_DROP_RIPPLE_AGSL = """
    uniform float2 uResolution;
    uniform float uProgress;
    uniform float uAlpha;
    uniform float4 uTintA;
    uniform float4 uTintB;

    half4 main(float2 fragCoord) {
        float minDim = min(uResolution.x, uResolution.y);
        float2 center = float2(uResolution.x * 0.5, uResolution.y * 0.52);
        // Aspect-corrected distance so ripples are perfect circles
        float d = length(fragCoord - center) / minDim;

        float totalGlow = 0.0;
        float totalSpec = 0.0;
        float totalShadow = 0.0;

        // 3 staggered concentric water rings radiating outward
        for (int i = 0; i < 3; i++) {
            float delay = float(i) * 0.14;
            float t = clamp((uProgress - delay) / (1.0 - delay), 0.0, 1.0);
            float easeOut = 1.0 - pow(1.0 - t, 2.3);
            float radius = easeOut * 1.18;
            float ringWidth = 0.042 + 0.032 * t;
            float ringFade = sin(t * 3.14159) * pow(1.0 - t, 0.45) * (1.0 - float(i) * 0.22);

            float delta = (d - radius) / ringWidth;
            // Bright outer water crest
            float crest = exp(-pow((delta - 0.12) * 3.1, 2.0));
            // Subtle inner glass refraction body
            float body = exp(-pow(delta * 1.65, 2.0)) * 0.65;
            // Soft dark trough right behind the crest for 3D liquid depth
            float trough = exp(-pow((delta + 0.95) * 2.2, 2.0)) * 0.34;

            totalSpec += crest * ringFade;
            totalGlow += body * ringFade;
            totalShadow += trough * ringFade;
        }

        // Initial bright water-drop splash at impact center
        float impactT = clamp(uProgress / 0.20, 0.0, 1.0);
        float impactFade = (1.0 - impactT) * (1.0 - impactT);
        float dropRadius = 0.025 + impactT * 0.095;
        float impactSplash = exp(-pow(d / dropRadius, 2.0)) * impactFade;

        float mixFactor = clamp(d * 0.9, 0.0, 1.0);
        half3 tint = mix(uTintA.rgb, uTintB.rgb, half(mixFactor));

        half3 lightRgb = tint * half(totalGlow * 0.38 + impactSplash * 0.35)
                       + half3(1.0, 1.0, 1.0) * half(totalSpec * 0.52 + impactSplash * 0.72);

        float lightA = (totalGlow * 0.22 + totalSpec * 0.34 + impactSplash * 0.58) * uAlpha;
        float darkA = (totalShadow * 0.32) * uAlpha;

        float outA = clamp(lightA + darkA, 0.0, 0.68);
        half3 outRgb = clamp(lightRgb * half(uAlpha) - half3(darkA * 0.72), half3(0.0), half3(1.0));
        return half4(outRgb, half(outA));
    }
"""

private fun triggerWaterDropVibration(context: Context) {
    runCatching {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator?.hasVibrator() != true) return@runCatching

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Double-thump water drop feel: crisp impact + soft echo ripple
            val timings = longArrayOf(0L, 32L, 65L, 18L)
            val amplitudes = intArrayOf(0, 210, 0, 105)
            val effect = if (vibrator.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            vibrator.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(longArrayOf(0L, 32L, 65L, 18L), -1)
        }
    }
}



@Composable
fun EdgeGlowOverlay(
    isUserSpeaking: Boolean,
    isMJSpeaking: Boolean,
    isConnected: Boolean,
    shouldDismiss: Boolean,
    isNovaActive: Boolean = false
) {
    val context = LocalContext.current
    val infiniteTransition = rememberInfiniteTransition(label = "edgeglow")

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(30)
        entered = true
        triggerWaterDropVibration(context)
    }

    // ── Water Drop Concentric Ripple Expansion (replaces bottom-to-top wave) ──
    val glassSweep by animateFloatAsState(
        targetValue = if (entered && !shouldDismiss) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (shouldDismiss) 260 else 2600,
            easing = CubicBezierEasing(0.18f, 0.65f, 0.25f, 1f)
        ),
        label = "waterDropRipple"
    )
    val glassWaveShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(WATER_DROP_RIPPLE_AGSL) }.getOrNull()
        } else null
    }

    // ── Master alpha — cinematic silky entry/exit ─────────────────────────────
    val masterAlpha by animateFloatAsState(
        targetValue = if (shouldDismiss || !entered) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (shouldDismiss) 300 else 600,
            easing = if (shouldDismiss) MaterialEase else CinemaEase
        ),
        label = "alpha"
    )

    // ── Premium Fluent Spring Spec for synchronized, liquid-smooth transitions ──
    val FluentSpringSpec = remember {
        spring<Float>(
            dampingRatio = 0.82f,
            stiffness = 90f
        )
    }

    // ── Entrance Bloom Surge — graceful expansion wave on activation ──────────
    val entranceSurge by animateFloatAsState(
        targetValue = if (entered && !shouldDismiss) 1f else 0f,
        animationSpec = if (shouldDismiss) {
            tween(durationMillis = 300, easing = MaterialEase)
        } else {
            spring(
                dampingRatio = 0.62f, // Organic bloom overshoot
                stiffness = 55f       // Smooth and graceful glide
            )
        },
        label = "entranceSurge"
    )

    // ── Primary breathing pulse ───────────────────────────────────────────────
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isMJSpeaking) 750 else 2400,
                easing = SilkyEase
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    // ── Harmonic shimmer (offset frequency from pulse) ────────────────────────
    val shimmer by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isMJSpeaking) 950 else 3400,
                easing = SilkyEase
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmer"
    )

    // ── User Speaking state & pulse (sharp, bright, focused response) ─────────
    val userSpeakingProgress by animateFloatAsState(
        targetValue = if (isUserSpeaking) 1f else 0f,
        animationSpec = FluentSpringSpec,
        label = "userSpeaking"
    )
    val userSpeakingPulse by infiniteTransition.animateFloat(
        initialValue = 0.95f, targetValue = 1.20f,
        animationSpec = infiniteRepeatable(
            animation = tween(320, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "userPulse"
    )

    // ── Assistant Speaking state & pulse (soft, elegant, controlled rim glow) ─
    val assistantSpeakingProgress by animateFloatAsState(
        targetValue = if (isMJSpeaking) 1f else 0f,
        animationSpec = FluentSpringSpec,
        label = "assistantSpeaking"
    )
    val assistantSpeakingPulse by infiniteTransition.animateFloat(
        initialValue = 0.90f, targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(340, easing = EaseInOutCubic),
            repeatMode = RepeatMode.Reverse
        ),
        label = "assistantPulse"
    )

    // ── Premium Edge thickness fraction (Rich & visible, yet sleek) ──────────
    val edgeWidthFraction by animateFloatAsState(
        targetValue = when {
            isMJSpeaking   -> 0.026f
            isUserSpeaking -> 0.022f
            isConnected    -> 0.018f
            else           -> 0.016f
        },
        animationSpec = FluentSpringSpec,
        label = "edgeW"
    )

    // ── App Theme Matched Colors: Max (Gold/Silver/White) vs Nova (Emerald/Champagne/Pearl White) ──
    val targetC0 = when {
        isNovaActive && isMJSpeaking -> Color(0xFF34D399)   // Nova Luminous Emerald (speaking boost)
        isNovaActive                 -> Color(0xFF10B981)   // Nova Signature Theme Emerald
        isMJSpeaking                 -> Color(0xFFF3C64F)   // Max Signature Vash Gold (speaking boost)
        else                         -> Color(0xFFE5B842)   // Max Warm Luxury Gold
    }
    val targetC1 = when {
        isNovaActive && isMJSpeaking -> Color(0xFFECFDF5)   // Nova Crisp Mint-Pearl White
        isNovaActive                 -> Color(0xFFD1FAE5)   // Nova Soft Mint White
        isMJSpeaking                 -> Color(0xFFFFF8E7)   // Max Luminous Champagne White
        else                         -> Color(0xFFFFFBEB)   // Max Soft Ivory White
    }
    val targetC2 = when {
        isNovaActive && isMJSpeaking -> Color(0xFFFDE68A)   // Nova Soft Champagne Accent
        isNovaActive                 -> Color(0xFFE2E8F0)   // Nova Platinum Silver
        isMJSpeaking                 -> Color(0xFFE2E8F0)   // Max Bright Platinum Silver
        else                         -> Color(0xFFCBD5E1)   // Max Soft Metallic Silver
    }
    val targetC3 = when {
        isMJSpeaking                 -> Color(0xFFFFFFFF)   // Pure Crystal White
        isNovaActive                 -> Color(0xFFF8FAFC)   // Nova Pearl White
        else                         -> Color(0xFFF1F5F9)   // Max Soft Pearl White
    }
    val targetC4 = when {
        isNovaActive && isMJSpeaking -> Color(0xFF059669)   // Nova Rich Jade Emerald
        isNovaActive                 -> Color(0xFF0D9488)   // Nova Deep Teal-Emerald
        isMJSpeaking                 -> Color(0xFFD4AF37)   // Max Royal Gold
        else                         -> Color(0xFFC9A227)   // Max Deep Satin Gold
    }

    val c0 by animateColorAsState(targetC0, tween(1200, easing = ColorEase), label = "c0")
    val c1 by animateColorAsState(targetC1, tween(1200, easing = ColorEase), label = "c1")
    val c2 by animateColorAsState(targetC2, tween(1200, easing = ColorEase), label = "c2")
    val c3 by animateColorAsState(targetC3, tween(1200, easing = ColorEase), label = "c3")
    val c4 by animateColorAsState(targetC4, tween(1200, easing = ColorEase), label = "c4")

    // ── Organic gradient drift ────────────────────────────────────────────────
    val shiftX1 by infiniteTransition.animateFloat(
        initialValue = -0.15f, targetValue = 0.15f,
        animationSpec = infiniteRepeatable(animation = tween(12000, easing = SilkyEase), repeatMode = RepeatMode.Reverse),
        label = "shX1"
    )
    val shiftY1 by infiniteTransition.animateFloat(
        initialValue = -0.15f, targetValue = 0.15f,
        animationSpec = infiniteRepeatable(animation = tween(14000, easing = SilkyEase), repeatMode = RepeatMode.Reverse),
        label = "shY1"
    )
    val shiftX2 by infiniteTransition.animateFloat(
        initialValue = 0.15f, targetValue = -0.15f,
        animationSpec = infiniteRepeatable(animation = tween(13000, easing = SilkyEase), repeatMode = RepeatMode.Reverse),
        label = "shX2"
    )
    val shiftY2 by infiniteTransition.animateFloat(
        initialValue = 0.15f, targetValue = -0.15f,
        animationSpec = infiniteRepeatable(animation = tween(15000, easing = SilkyEase), repeatMode = RepeatMode.Reverse),
        label = "shY2"
    )

    // ── Organic color stop morphing ───────────────────────────────────────────
    val stop1 by infiniteTransition.animateFloat(
        initialValue = 0.18f, targetValue = 0.28f,
        animationSpec = infiniteRepeatable(animation = tween(9000, easing = SilkyEase), repeatMode = RepeatMode.Reverse),
        label = "s1"
    )
    val stop2 by infiniteTransition.animateFloat(
        initialValue = 0.42f, targetValue = 0.58f,
        animationSpec = infiniteRepeatable(animation = tween(11000, easing = SilkyEase), repeatMode = RepeatMode.Reverse),
        label = "s2"
    )
    val stop3 by infiniteTransition.animateFloat(
        initialValue = 0.68f, targetValue = 0.82f,
        animationSpec = infiniteRepeatable(animation = tween(10000, easing = SilkyEase), repeatMode = RepeatMode.Reverse),
        label = "s3"
    )

    // ── Ambient background vignette alpha (Very soft, light theme) ────────────
    val animatedVignetteAlpha by animateFloatAsState(
        targetValue = when {
            isMJSpeaking   -> 0.14f
            isUserSpeaking -> 0.10f
            else           -> 0.06f
        } * masterAlpha,
        animationSpec = tween(900, easing = MaterialEase),
        label = "vignette"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        val cornerRadiusPx = with(density) { 42.dp.toPx() }

        // Symmetrical paths: Left-side and Right-side running up from bottom-center
        val paths = remember(w, h, cornerRadiusPx) {
            val lp = Path().apply {
                moveTo(w / 2f, h)
                lineTo(cornerRadiusPx, h)
                arcTo(
                    rect = Rect(0f, h - 2 * cornerRadiusPx, 2 * cornerRadiusPx, h),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(0f, cornerRadiusPx)
                arcTo(
                    rect = Rect(0f, 0f, 2 * cornerRadiusPx, 2 * cornerRadiusPx),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(w / 2f, 0f)
            }
            val rp = Path().apply {
                moveTo(w / 2f, h)
                lineTo(w - cornerRadiusPx, h)
                arcTo(
                    rect = Rect(w - 2 * cornerRadiusPx, h - 2 * cornerRadiusPx, w, h),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
                lineTo(w, cornerRadiusPx)
                arcTo(
                    rect = Rect(w - 2 * cornerRadiusPx, 0f, w, 2 * cornerRadiusPx),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false
                )
                lineTo(w / 2f, 0f)
            }
            Pair(lp, rp)
        }

        val nativePaths = remember(paths) {
            Pair(paths.first.asAndroidPath(), paths.second.asAndroidPath())
        }
        val paintAtmosphere = remember { AndroidPaint().apply { isAntiAlias = true; style = AndroidPaint.Style.STROKE; strokeCap = AndroidPaint.Cap.ROUND } }
        val paintRadiant = remember { AndroidPaint().apply { isAntiAlias = true; style = AndroidPaint.Style.STROKE; strokeCap = AndroidPaint.Cap.ROUND } }
        val paintCore = remember { AndroidPaint().apply { isAntiAlias = true; style = AndroidPaint.Style.STROKE; strokeCap = AndroidPaint.Cap.ROUND } }
        val paintCrisp = remember { AndroidPaint().apply { isAntiAlias = true; style = AndroidPaint.Style.STROKE; strokeCap = AndroidPaint.Cap.ROUND } }
        // LAYER 1: Ambient Background Vignette & Center Glow (Cinematic Depth)
        if (masterAlpha > 0.01f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Soft center-to-edge dark vignette
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = animatedVignetteAlpha)),
                        center = Offset(w / 2f, h / 2f),
                        radius = maxOf(w, h) * 0.85f
                    ),
                    size = size
                )

                // Soft violet bloom from bottom-left
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            c2.copy(alpha = masterAlpha * 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.35f, h),
                        radius = w * 0.65f
                    ),
                    size = size
                )

                // Soft teal bloom from bottom-right
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            c0.copy(alpha = masterAlpha * 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.65f, h),
                        radius = w * 0.65f
                    ),
                    size = size
                )

                // Water-drop ripple wave removed per user request; keeping pure edge glow.
            }
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            if (masterAlpha <= 0.01f) return@Canvas

            // Compute dynamic scale and glow thickness multipliers for speaking pulse effect
            val speakingProgress = maxOf(userSpeakingProgress, assistantSpeakingProgress)
            val currentScale = 1.0f - (0.012f * speakingProgress)
            
            // Dynamic Visual Properties:
            // User speaking: Focused, vivid, bright border glow
            // Assistant speaking: Soft, elegant, controlled ambient rim pulse (kept within borders)
            val intensityMultiplier = 1.0f +
                (0.45f * userSpeakingProgress * userSpeakingPulse) -
                (0.10f * assistantSpeakingProgress)

            val thicknessMultiplier = 1.0f +
                (0.20f * userSpeakingProgress) +
                (0.25f * assistantSpeakingProgress * assistantSpeakingPulse)

            val blurMultiplier = 1.0f +
                (0.30f * assistantSpeakingProgress)

            scale(scale = currentScale, pivot = Offset(w / 2f, h / 2f)) {
                
                // ── LAYER 2: Symmetrical Border Glow ──
                if (entranceSurge > 0.005f) {
                    val baseThickness = w * edgeWidthFraction * thicknessMultiplier * entranceSurge
                    val breathe       = 0.84f + pulse * 0.16f
                    val breathe2      = 0.93f + shimmer * 0.07f
                    val intensity     = breathe * breathe2
                    val finalAlpha    = masterAlpha * intensity * intensityMultiplier

                    val leftNative = nativePaths.first
                    val rightNative = nativePaths.second

                    val startX = w * (0.05f + shiftX1)
                    val startY = h * (0.05f + shiftY1)
                    val endX   = w * (0.95f + shiftX2)
                    val endY   = h * (0.95f + shiftY2)

                    val gradientShader = LinearGradient(
                        startX, startY, endX, endY,
                        intArrayOf(c0.toArgb(), c1.toArgb(), c2.toArgb(), c3.toArgb(), c4.toArgb()),
                        floatArrayOf(0.0f, stop1, stop2, stop3, 1.0f),
                        Shader.TileMode.CLAMP
                    )

                    drawIntoCanvas { canvas ->
                        // ── Layer 1: Atmospheric Aura (Soft rim glow) ──
                        paintAtmosphere.apply {
                            strokeWidth = baseThickness * 2.2f
                            shader = gradientShader
                            alpha = (finalAlpha * 0.16f * 255f).toInt().coerceIn(0, 255)
                            maskFilter = BlurMaskFilter(baseThickness * 1.3f * blurMultiplier, BlurMaskFilter.Blur.NORMAL)
                        }
                        canvas.nativeCanvas.drawPath(leftNative, paintAtmosphere)
                        canvas.nativeCanvas.drawPath(rightNative, paintAtmosphere)

                        // ── Layer 2: Radiant Glow (Medium) ──
                        paintRadiant.apply {
                            strokeWidth = baseThickness * 1.4f
                            shader = gradientShader
                            alpha = (finalAlpha * 0.38f * 255f).toInt().coerceIn(0, 255)
                            maskFilter = BlurMaskFilter(baseThickness * 0.7f * blurMultiplier, BlurMaskFilter.Blur.NORMAL)
                        }
                        canvas.nativeCanvas.drawPath(leftNative, paintRadiant)
                        canvas.nativeCanvas.drawPath(rightNative, paintRadiant)

                        // ── Layer 3: Core Bloom (Vivid neon center) ──
                        paintCore.apply {
                            strokeWidth = baseThickness * 0.75f
                            shader = gradientShader
                            alpha = (finalAlpha * 0.75f * 255f).toInt().coerceIn(0, 255)
                            maskFilter = BlurMaskFilter(baseThickness * 0.3f * blurMultiplier, BlurMaskFilter.Blur.NORMAL)
                        }
                        canvas.nativeCanvas.drawPath(leftNative, paintCore)
                        canvas.nativeCanvas.drawPath(rightNative, paintCore)

                        // ── Layer 4: Crisp Edge (Solid bright contour) ──
                        paintCrisp.apply {
                            strokeWidth = baseThickness * 0.28f
                            shader = gradientShader
                            alpha = (finalAlpha * 0.95f * 255f).toInt().coerceIn(0, 255)
                        }
                        canvas.nativeCanvas.drawPath(leftNative, paintCrisp)
                        canvas.nativeCanvas.drawPath(rightNative, paintCrisp)
                    }
                }

                // ── LAYER 3: Corner Flare Accents (Subtle Highlights) ──
                if (entranceSurge > 0.3f) {
                    val baseThickness = w * edgeWidthFraction * thicknessMultiplier
                    val flareAlpha = masterAlpha * (0.75f + pulse * 0.25f) * entranceSurge
                    val cornerFlareSize = baseThickness * 3.5f

                    val corners = listOf(
                        Pair(0f, 0f) to Pair(c0, c1),
                        Pair(w, 0f) to Pair(c1, c2),
                        Pair(w, h) to Pair(c3, c4),
                        Pair(0f, h) to Pair(c4, c0)
                    )

                    for (corner in corners) {
                        val (cx, cy) = corner.first
                        val (color1, color2) = corner.second
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    color1.copy(alpha = flareAlpha * 0.20f),
                                    color2.copy(alpha = flareAlpha * 0.05f),
                                    Color.Transparent
                                ),
                                center = Offset(cx, cy),
                                radius = cornerFlareSize
                            ),
                            size = size
                        )
                    }
                }

            }
        }

    }
}
