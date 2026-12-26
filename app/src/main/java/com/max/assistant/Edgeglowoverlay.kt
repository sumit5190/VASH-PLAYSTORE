package com.max.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

// ── Motion Easing ─────────────────────────────────────────────────────────────
private val LiquidDropEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val RetractEase = CubicBezierEasing(0.4f, 0f, 0.9f, 0.25f)
private val TintMorphEase = CubicBezierEasing(0.25f, 0.8f, 0.25f, 1f)

/**
 * AGSL Liquid Glass bar (API 33+): liquid neck, screen colors stretched into
 * the rim, slow wobble, dispersion, thin specular rim and a soft accent glow.
 */
private const val LIQUID_GLASS_NOTCH_AGSL = """
    uniform shader uBackdrop;
    uniform float uHasBackdrop;
    uniform float4 uBackRect;
    uniform float2 uPillCenter;
    uniform float2 uPillSize;
    uniform float uCornerRadius;
    uniform float uDp;
    uniform float uTime;
    uniform float uEnergy;
    uniform float uAlpha;
    uniform float uLuminance;
    uniform float3 uPrimary;
    uniform float3 uHot;
    uniform float3 uScreenLeft;
    uniform float3 uScreenCenter;
    uniform float3 uScreenRight;

    float sq(float x) { return x * x; }

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    float sdScene(float2 p) {
        float2 halfPill = max(uPillSize * 0.5, float2(6.0));
        float r = min(uCornerRadius, min(halfPill.x, halfPill.y));
        float dPill = sdRoundedBox(p - uPillCenter, halfPill, r);

        // Living liquid edge: waves travel around the border, size stays the same
        float2 q = (p - uPillCenter) / halfPill;
        float ang = atan(q.y, q.x + 0.0001);
        float wave = sin(ang * 3.0 + uTime * 2.1) * 0.50
                   + sin(ang * 5.0 - uTime * 2.9) * 0.30
                   + sin(ang * 2.0 + uTime * 1.3) * 0.35;
        float voiceEdge = smoothstep(0.30, 0.80, uEnergy);
        dPill += wave * uDp * (2.1 + 0.7 * voiceEdge) * smoothstep(0.2, 0.7, length(q));

        return dPill;
    }

    float3 tintAt(float x) {
        float3 a = mix(uScreenLeft, uScreenCenter, smoothstep(0.0, 0.55, x));
        return mix(a, uScreenRight, smoothstep(0.45, 1.0, x));
    }

    float3 backdrop(float2 p) {
        if (uHasBackdrop < 0.5) {
            return tintAt(clamp((p.x - uPillCenter.x) / uPillSize.x + 0.5, 0.0, 1.0));
        }
        float2 c = clamp(p, uBackRect.xy + float2(1.0), uBackRect.zw - float2(1.0));
        return float3(uBackdrop.eval(c).rgb);
    }

    half4 main(float2 fragCoord) {
        float d = sdScene(fragCoord);
        float2 halfPill = max(uPillSize * 0.5, float2(6.0));
        float2 uv = (fragCoord - uPillCenter) / halfPill;
        float inside = 1.0 - smoothstep(-1.0, 1.0, d);

        float outer = max(d, 0.0);
        // Very subtle, refined glass-edge sheen (not a loud neon glow)
        float glowWide = exp(-outer / (5.0 * uDp)) * (0.05 + 0.03 * uEnergy);
        float glowTight = exp(-outer / (2.0 * uDp)) * (0.09 + 0.05 * uEnergy);
        float glow = glowWide + glowTight;
        float shadow = exp(-outer / (4.2 * uDp)) * mix(0.18, 0.28, uLuminance);
        float fade = 1.0 - smoothstep(3.0 * uDp, 10.0 * uDp, outer);

        if (inside <= 0.0) {
            float ga = clamp(glow, 0.0, 0.30) * fade;
            float a = clamp(ga + shadow * fade, 0.0, 1.0) * uAlpha;
            float3 gCol = mix(uPrimary, uHot, clamp(glowTight * 0.55, 0.0, 0.45));
            return half4(half3(gCol * ga * uAlpha), half(a));
        }

        float e = 1.5;
        float2 g = float2(
            sdScene(fragCoord + float2(e, 0.0)) - sdScene(fragCoord - float2(e, 0.0)),
            sdScene(fragCoord + float2(0.0, e)) - sdScene(fragCoord - float2(0.0, e)));
        float2 n = g / max(length(g), 0.0001);

        float depth = max(-d, 0.0);
        float lens = 1.0 - smoothstep(0.0, halfPill.y * 0.92, depth);
        float pull = lens * lens * 28.0 * uDp;

        // Pronounced convex water-drop magnification + slow organic internal ripples
        float r2 = clamp(uv.x * uv.x * 0.35 + uv.y * uv.y, 0.0, 1.5);
        float dome = 0.72 + 0.22 * (1.0 - smoothstep(0.0, 1.0, r2));

        float2 ripple = float2(
            sin(fragCoord.y / (11.0 * uDp) + uTime * 1.9 + sin(fragCoord.x / (26.0 * uDp) - uTime * 1.1)),
            cos(fragCoord.x / (15.0 * uDp) - uTime * 1.6 + cos(fragCoord.y / (14.0 * uDp) + uTime * 1.3))
        ) * uDp * (1.6 + 1.1 * uEnergy);

        // Voice sends smooth traveling liquid waves across the water drop
        float voice = smoothstep(0.26, 0.80, uEnergy);
        float calm = 1.0 - lens * 0.65;
        float x = uv.x * 7.5;
        float w1 = sin(x - uTime * 5.2);
        float w2 = sin(x * 1.7 + uTime * 6.8 + 1.7);
        ripple += float2(w2 * 2.1, w1 * 4.6) * uDp * voice * calm;
        float2 base = uPillCenter + (fragCoord - uPillCenter) * dome + ripple;

        float3 col = backdrop(base + n * pull);
        col.r = backdrop(base + n * pull * 1.16).r;
        col.b = backdrop(base + n * pull * 0.84).b;
        col = mix(col, (col + backdrop(base + n * pull * 1.42)) * 0.5, lens * 0.85);

        // Clean, bright crystal water: slight saturation and lift
        float grey = dot(col, float3(0.299, 0.587, 0.114));
        col = mix(float3(grey), col, 1.22);
        col = col * 1.04 + float3(0.02);

        // Internal liquid caustic ribbons (clearly visible water-drop shimmer even on flat screens)
        float cWaveA = sin(uv.x * 3.4 - uTime * 1.45 + uv.y * 1.8) * 0.30 + 0.08 * sin(uv.x * 7.0 + uTime * 2.2);
        float cWaveB = cos(uv.x * 2.8 + uTime * 1.15 - uv.y * 2.2) * 0.28 - 0.06 * cos(uv.x * 6.2 - uTime * 1.9);
        float causticA = exp(-sq((uv.y - cWaveA) / 0.24));
        float causticB = exp(-sq((uv.y - cWaveB) / 0.20));
        float causticNet = (causticA * 0.55 + causticB * 0.45) * (0.45 + 0.55 * smoothstep(0.0, 0.9, abs(uv.x)));
        col += mix(float3(1.0), uPrimary, 0.22) * causticNet * (0.14 + 0.10 * uEnergy);

        // Thickness: crisp curved meniscus dark ring just inside the water edge
        col *= 1.0 - 0.26 * exp(-sq((depth - 3.2 * uDp) / (3.2 * uDp)));

        // Bright water-drop light pool gathered at the bottom arc (real droplet refraction)
        float bottom = smoothstep(0.15, 1.0, n.y);
        float pool = exp(-sq((depth - 4.6 * uDp) / (3.6 * uDp))) * bottom;
        float dropLensPool = exp(-sq((uv.y - 0.58) / 0.22) - sq(uv.x / 0.82));
        col += mix(float3(1.0), uHot, 0.35) * (pool * 0.38 + dropLensPool * 0.14);

        // Glossy curved droplet specular arc & crisp micro highlight
        float top = smoothstep(0.12, 1.0, -n.y);
        float gloss = exp(-sq((uv.y + 0.56) / 0.15) - sq(sq((uv.x + 0.06) / 0.78)));
        float dot1 = exp(-sq((uv.x + 0.78) * 10.5) - sq((uv.y + 0.36) * 4.8));
        float dot2 = exp(-sq((uv.x - 0.72) * 13.0) - sq((uv.y + 0.30) * 6.0));
        float edge = exp(-sq((d + 0.9 * uDp) / (0.7 * uDp)));
        float shimmer = exp(-sq((uv.x - sin(uTime * 0.95) * 0.82) * 2.6));
        col += float3(gloss * 0.38 + dot1 * 0.62 + dot2 * 0.28);
        col += uHot * edge * (0.14 + 0.52 * top + 0.26 * bottom + 0.16 * shimmer);
        col = clamp(col, 0.0, 1.0);

        // Ultra-subtle inner meniscus tint (refined, non-neon border)
        float innerRimGlow = exp(-sq(depth / (2.0 * uDp))) * (0.07 + 0.04 * uEnergy);
        col += uPrimary * innerRimGlow;

        // Delicate traveling specular glints along the glass rim
        float ra = atan(uv.y, uv.x + 0.0001);
        float g1 = sq(sq(max(cos(ra - uTime * 1.35), 0.0)));
        float g2 = sq(sq(max(cos(ra - uTime * 1.35 - 3.14159), 0.0)));
        float rimLine = exp(-sq((d + 1.2 * uDp) / (1.0 * uDp)));
        col = mix(col, uPrimary, clamp(rimLine * (0.18 + (g1 + g2) * 0.38), 0.0, 1.0));
        col = mix(col, uHot, clamp(edge * (0.18 + (g1 + g2) * 0.48), 0.0, 1.0));

        // Always stay see-through translucent liquid glass (never paint a frozen opaque screenshot)
        float shine = clamp(edge * 0.9 + gloss * 0.38 + dot1 * 0.62, 0.0, 1.0);
        float body = max(0.18 + 0.24 * lens, shine);
        float glassA = body * inside;
        float fadeOut = fade * (1.0 - inside);
        float gaOut = clamp(glow, 0.0, 0.30) * fadeOut;
        float outsideA = clamp(gaOut + shadow * fadeOut, 0.0, 1.0);
        float alpha = clamp(glassA + outsideA, 0.0, 1.0);
        float3 gColOut = mix(uPrimary, uHot, clamp(glowTight * 0.55, 0.0, 0.45));
        float3 rgb = col * glassA + gColOut * gaOut;
        rgb = min(rgb, float3(alpha));
        return half4(half3(rgb * uAlpha), half(alpha * uAlpha));
    }
"""

private fun triggerLiquidDropVibration(context: Context) {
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
            // Crisp liquid-drop double-tap: delicate splash + velvety settle
            val timings = longArrayOf(0L, 20L, 48L, 12L)
            val amplitudes = intArrayOf(0, 165, 0, 75)
            val effect = if (vibrator.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            vibrator.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(longArrayOf(0L, 20L, 48L, 12L), -1)
        }
    }
}

private const val EQ_BAR_COUNT = 17

@Composable
fun EdgeGlowOverlay(
    isUserSpeaking: Boolean,
    isMJSpeaking: Boolean,
    isConnected: Boolean,
    shouldDismiss: Boolean,
    isNovaActive: Boolean = false,
    audioLevel: Float = 0f,
    ambientTopStrip: Bitmap? = null,
    adaptiveColors: LiquidGlassPalette? = null,
    topCutoutPx: Int = 0
) {
    val context = LocalContext.current
    val view = LocalView.current
    val windowPos = remember { IntArray(2) }
    val screenSize = remember { Point() }
    val density = LocalDensity.current

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(24)
        entered = true
        triggerLiquidDropVibration(context)
    }

    // ── Liquid Spill Physics (Droplet -> Stretch -> Snap -> Pill) ──────────────
    val spillProgress by animateFloatAsState(
        targetValue = if (entered && !shouldDismiss) 1f else 0f,
        animationSpec = if (shouldDismiss) {
            // Anticipation exit: slight dip downward, then fast snap straight up off-screen!
            keyframes {
                durationMillis = 360
                1.00f at 0
                1.22f at 110 using CubicBezierEasing(0.25f, 0.8f, 0.4f, 1f)
                0.00f at 360 using CubicBezierEasing(0.65f, 0f, 0.92f, 0.35f)
            }
        } else {
            spring(dampingRatio = 0.52f, stiffness = 190f)
        },
        label = "liquidSpill"
    )

    val masterAlpha by animateFloatAsState(
        targetValue = if (entered && !shouldDismiss) 1f else 0f,
        animationSpec = if (shouldDismiss) {
            tween(durationMillis = 250, delayMillis = 100, easing = RetractEase)
        } else {
            tween(durationMillis = 260, easing = LiquidDropEase)
        },
        label = "masterAlpha"
    )

    // Fixed size: compact horizontal width, taller water-drop height
    val barWidth = 156.dp
    val barHeight = 58.dp

    val targetEnergy = when {
        isMJSpeaking   -> (0.62f + audioLevel.coerceIn(0f, 1f) * 0.38f)
        isUserSpeaking -> (0.48f + audioLevel.coerceIn(0f, 1f) * 0.52f)
        isConnected    -> 0.24f
        else           -> 0.16f
    }

    val stateEnergy by animateFloatAsState(
        targetValue = targetEnergy,
        animationSpec = tween(durationMillis = 350, easing = LiquidDropEase),
        label = "stateEnergy"
    )

    // ── Theme-Matched Colors (Max = 24k Gold, Nova = Luxury Titanium Grey) ──
    val primaryTarget = if (isNovaActive) Color(0xFFB4BAC4) else Color(0xFFF3C64F)
    val hotTarget = if (isNovaActive) Color(0xFFF2F4F8) else Color(0xFFFFF4D2)
    val deepTarget = if (isNovaActive) Color(0xFF5A6270) else Color(0xFFB57C18)

    val primaryColor by animateColorAsState(primaryTarget, tween(700, easing = TintMorphEase), label = "primary")
    val hotColor by animateColorAsState(hotTarget, tween(700, easing = TintMorphEase), label = "hot")
    val deepColor by animateColorAsState(deepTarget, tween(700, easing = TintMorphEase), label = "deep")

    // ── Smoothly Morphing Screen-Adaptive Colors ──────────────────────────────
    val defaultScreenTint = if (isNovaActive) Color(0xFF14161A) else Color(0xFF17130E)
    val screenLeft by animateColorAsState(adaptiveColors?.leftTint ?: defaultScreenTint, tween(650, easing = TintMorphEase), label = "sL")
    val screenCenter by animateColorAsState(adaptiveColors?.centerTint ?: defaultScreenTint, tween(650, easing = TintMorphEase), label = "sC")
    val screenRight by animateColorAsState(adaptiveColors?.rightTint ?: defaultScreenTint, tween(650, easing = TintMorphEase), label = "sR")
    val screenLum by animateFloatAsState(adaptiveColors?.luminance ?: 0.12f, tween(650, easing = TintMorphEase), label = "sLum")

    // ── 60/120fps Continuous Time + Liquid Equalizer Physics ──────────────────
    var animTime by remember { mutableFloatStateOf(0f) }
    val barHeights = remember { FloatArray(EQ_BAR_COUNT) { 0.08f } }

    val latestAudioLevel by rememberUpdatedStateValue(audioLevel)
    val latestUserSpeaking by rememberUpdatedStateValue(isUserSpeaking)
    val latestMJSpeaking by rememberUpdatedStateValue(isMJSpeaking)
    val latestConnected by rememberUpdatedStateValue(isConnected)

    LaunchedEffect(Unit) {
        var lastNs = 0L
        var smoothedVoice = 0f
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs == 0L) lastNs = frameNs
                val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = frameNs
                animTime += dt

                val rawLvl = latestAudioLevel.coerceIn(0f, 1f)
                val speaking = latestUserSpeaking || latestMJSpeaking
                // Boost live voice level perceptually so soft speech dances fluidly
                val boostedVoice = when {
                    latestMJSpeaking   -> (0.28f + rawLvl * 0.92f).coerceIn(0f, 1f)
                    latestUserSpeaking -> (0.22f + rawLvl * 1.05f).coerceIn(0f, 1f)
                    else               -> rawLvl * 0.2f
                }
                val vRate = if (boostedVoice > smoothedVoice) 16f else 6.5f
                smoothedVoice += (boostedVoice - smoothedVoice) * (1f - exp(-vRate * dt))

                val centerIdx = (EQ_BAR_COUNT - 1) * 0.5f
                for (i in 0 until EQ_BAR_COUNT) {
                    val dist = abs(i - centerIdx)
                    val normDist = dist / centerIdx // 0 center, 1 outer dot

                    // Classic graceful Gaussian bell silhouette matching reference image
                    val envelope = exp(-(normDist * normDist) * 3.1f)

                    val targetH = if (speaking) {
                        val speed = if (latestMJSpeaking) 8.4f else 10.2f
                        val waveA = 0.5f + 0.5f * sin(animTime * speed - dist * 0.68f)
                        val waveB = 0.5f + 0.5f * cos(animTime * (speed * 0.57f) + dist * 1.05f)
                        val dynamicWave = waveA * 0.62f + waveB * 0.38f
                        val floorDot = 0.08f
                        val peak = envelope * (0.24f + 0.76f * smoothedVoice) * (0.45f + 0.72f * dynamicWave)
                        (floorDot + peak).coerceIn(0.08f, 1.0f)
                    } else if (latestConnected) {
                        // Gentle breathing liquid wave while listening
                        val breath = 0.5f + 0.5f * sin(animTime * 2.8f - dist * 0.55f)
                        (0.08f + envelope * (0.14f + 0.22f * breath)).coerceIn(0.08f, 0.52f)
                    } else {
                        // Connecting shimmer ripple
                        val ripple = 0.5f + 0.5f * sin(animTime * 4.2f - dist * 0.75f)
                        (0.08f + envelope * (0.09f + 0.26f * ripple)).coerceIn(0.08f, 0.45f)
                    }

                    // Snappy liquid rise, velvety smooth settle
                    val rate = if (targetH > barHeights[i]) 18f else 8.2f
                    barHeights[i] += (targetH - barHeights[i]) * (1f - exp(-rate * dt))
                }
            }
        }
    }

    // ── AGSL RuntimeShader (API 33+) + Safe 1×1 Fallback Shader ───────────────
    val liquidShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_GLASS_NOTCH_AGSL) }.getOrNull()
        } else null
    }
    val emptyBackdropBitmap = remember {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }
    val emptyBackdropShader = remember(emptyBackdropBitmap) {
        BitmapShader(emptyBackdropBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    val backdropMatrix = remember { Matrix() }
    val backdropShaderState = remember(ambientTopStrip) {
        if (ambientTopStrip != null && !ambientTopStrip.isRecycled) {
            runCatching {
                BitmapShader(ambientTopStrip, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }.getOrNull()
        } else null
    }
    val shaderBrush = remember(liquidShader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && liquidShader != null) {
            ShaderBrush(liquidShader)
        } else null
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }
        val windowH = with(density) { maxHeight.toPx() }
        val dp = density.density
        val maxBarW = screenW - 8f * dp

        val fullPillW = (barWidth.value * dp).coerceAtMost(maxBarW)
        val fullPillH = barHeight.value * dp

        // Compact window (DraggableBar) centers the bar inside itself;
        // full-screen window keeps it anchored at the top middle beneath cutout.
        val isCompactWindow = windowH <= 160f * dp
        val cutoutSafeTopPx = if (topCutoutPx > 0) {
            topCutoutPx.toFloat() + 6f * dp
        } else {
            14f * dp
        }

        // Jelly pop-up from top: width overshoots, height squashes slightly, nothing is clipped
        val spill = spillProgress.coerceAtLeast(0f)
        val s = spill.coerceAtMost(1f)
        val over = (spill - 1f).coerceAtLeast(0f)
        val widthFactor = 0.14f + 0.86f * s * s * (3f - 2f * s) + over * 0.6f
        val heightFactor = 0.38f + 0.62f * s - over * 0.5f

        val currentPillW = (fullPillW * widthFactor).coerceAtMost(screenW - 8f * dp)
        val currentPillH = fullPillH * heightFactor
        val pillCenterX = screenW * 0.5f
        val endCenterY = if (isCompactWindow) windowH * 0.5f else cutoutSafeTopPx + fullPillH * 0.5f
        val startCenterY = if (isCompactWindow) (fullPillH * 0.25f) else cutoutSafeTopPx * 0.25f
        val pillCenterY = startCenterY + (endCenterY - startCenterY) * spill

        val shaderHeight = if (isCompactWindow) {
            windowH
        } else {
            (pillCenterY + fullPillH * 0.5f + 28f * dp)
                .coerceAtLeast(endCenterY + fullPillH * 0.5f + 28f * dp)
                .coerceAtMost(windowH)
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            if (masterAlpha <= 0.005f || currentPillW < 4f) return@Canvas

            val pillTopLeft = Offset(pillCenterX - currentPillW * 0.5f, pillCenterY - currentPillH * 0.5f)
            view.getLocationOnScreen(windowPos)
            @Suppress("DEPRECATION")
            view.display?.getRealSize(screenSize)
            val realW = if (screenSize.x > 0) screenSize.x.toFloat() else size.width
            val realH = if (screenSize.y > 0) screenSize.y.toFloat() else size.height
            val screenLeftPx = -windowPos[0].toFloat()
            val screenTopPx = -windowPos[1].toFloat()

            // Support both full-screen captures (for dragging anywhere) and top-strip captures
            val bmp = ambientTopStrip
            val isFullScreenBackdrop = bmp != null && !bmp.isRecycled && bmp.height > bmp.width * 0.8f
            val backLeft: Float
            val backRight: Float
            val backTop: Float
            val backBottom: Float
            if (isFullScreenBackdrop) {
                backLeft = screenLeftPx
                backTop = screenTopPx
                backRight = screenLeftPx + realW
                backBottom = screenTopPx + realH
            } else {
                val topFrac = ((topCutoutPx - 4f * dp) / realH.coerceAtLeast(1f)).coerceIn(0f, 0.2f)
                val botFrac = ((topCutoutPx + 64f * dp) / realH.coerceAtLeast(1f)).coerceIn(topFrac + 0.03f, 0.3f)
                backLeft = screenLeftPx + realW * 0.14f
                backRight = screenLeftPx + realW * 0.86f
                backTop = screenTopPx + realH * topFrac
                backBottom = screenTopPx + realH * botFrac
            }

            val cornerR = currentPillH * 0.44f

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && liquidShader != null && shaderBrush != null) {
                val activeBackdrop = backdropShaderState
                if (activeBackdrop != null && ambientTopStrip != null && !ambientTopStrip.isRecycled) {
                    val bmpW = ambientTopStrip.width.toFloat().coerceAtLeast(1f)
                    val bmpH = ambientTopStrip.height.toFloat().coerceAtLeast(1f)
                    backdropMatrix.reset()
                    backdropMatrix.setScale(
                        (backRight - backLeft) / bmpW,
                        (backBottom - backTop) / bmpH
                    )
                    backdropMatrix.postTranslate(backLeft, backTop)
                    activeBackdrop.setLocalMatrix(backdropMatrix)
                    liquidShader.setInputShader("uBackdrop", activeBackdrop)
                    liquidShader.setFloatUniform("uHasBackdrop", 1f)
                } else {
                    liquidShader.setInputShader("uBackdrop", emptyBackdropShader)
                    liquidShader.setFloatUniform("uHasBackdrop", 0f)
                }

                liquidShader.setFloatUniform("uBackRect", backLeft, backTop, backRight, backBottom)
                liquidShader.setFloatUniform("uPillCenter", pillCenterX, pillCenterY)
                liquidShader.setFloatUniform("uPillSize", currentPillW, currentPillH)
                liquidShader.setFloatUniform("uCornerRadius", cornerR)
                liquidShader.setFloatUniform("uDp", dp)
                liquidShader.setFloatUniform("uTime", animTime)
                liquidShader.setFloatUniform("uEnergy", stateEnergy)
                liquidShader.setFloatUniform("uAlpha", masterAlpha)
                liquidShader.setFloatUniform("uLuminance", screenLum)
                liquidShader.setFloatUniform("uPrimary", primaryColor.red, primaryColor.green, primaryColor.blue)
                liquidShader.setFloatUniform("uHot", hotColor.red, hotColor.green, hotColor.blue)
                liquidShader.setFloatUniform("uScreenLeft", screenLeft.red, screenLeft.green, screenLeft.blue)
                liquidShader.setFloatUniform("uScreenCenter", screenCenter.red, screenCenter.green, screenCenter.blue)
                liquidShader.setFloatUniform("uScreenRight", screenRight.red, screenRight.green, screenRight.blue)

                drawRect(
                    brush = shaderBrush,
                    topLeft = Offset.Zero,
                    size = Size(size.width, shaderHeight)
                )
            } else {
                // Compose Canvas fallback for Android 8–12 (API 26–32)
                drawFallbackLiquidGlassPill(
                    topLeft = pillTopLeft,
                    pillSize = Size(currentPillW, currentPillH),
                    cornerR = cornerR,
                    primary = primaryColor,
                    hot = hotColor,
                    deep = deepColor,
                    screenLeft = screenLeft,
                    screenCenter = screenCenter,
                    screenRight = screenRight,
                    luminance = screenLum,
                    energy = stateEnergy,
                    time = animTime,
                    alpha = masterAlpha
                )
            }

            // ── Centered Glowing Symmetric 17-Bar Equalizer Waveform ──────────
            val eqReveal = ((spillProgress - 0.30f) / 0.50f).coerceIn(0f, 1f)
            val eqAlpha = masterAlpha * eqReveal
            if (eqAlpha > 0.01f) {
                drawLiquidEqualizerWaveform(
                    center = Offset(pillCenterX, pillCenterY),
                    pillSize = Size(currentPillW, currentPillH),
                    barHeights = barHeights,
                    primary = primaryColor,
                    hot = hotColor,
                    reveal = eqReveal,
                    alpha = eqAlpha
                )
            }
        }
    }
}

@Composable
private fun <T> rememberUpdatedStateValue(value: T): androidx.compose.runtime.State<T> {
    val state = remember { mutableStateOf(value) }
    state.value = value
    return state
}

private fun DrawScope.drawLiquidEqualizerWaveform(
    center: Offset,
    pillSize: Size,
    barHeights: FloatArray,
    primary: Color,
    hot: Color,
    reveal: Float,
    alpha: Float
) {
    val eqWidth = pillSize.width * 0.48f
    val step = eqWidth / (EQ_BAR_COUNT - 1)
    val startX = center.x - eqWidth * 0.5f
    val maxBarH = pillSize.height * 0.42f
    val barThickness = pillSize.height * 0.052f
    val centerIdx = (EQ_BAR_COUNT - 1) * 0.5f

    for (i in 0 until EQ_BAR_COUNT) {
        val distNorm = abs(i - centerIdx) / centerIdx
        // Bars bloom gracefully outward from the center glowing core
        val barReveal = ((reveal - distNorm * 0.32f) / 0.68f).coerceIn(0f, 1f)
        if (barReveal <= 0.02f) continue

        val x = startX + i * step
        val hNorm = barHeights[i]
        val barH = max(barThickness, maxBarH * hNorm * barReveal)
        val topY = center.y - barH * 0.5f
        val barAlpha = alpha * barReveal * (0.68f + 0.32f * (1f - distNorm))

        // Dark backing keeps bars readable on white screens
        drawRoundRect(
            color = Color.Black.copy(alpha = barAlpha * 0.34f),
            topLeft = Offset(x - barThickness, topY - barThickness * 0.5f),
            size = Size(barThickness * 2f, barH + barThickness),
            cornerRadius = CornerRadius(barThickness, barThickness)
        )
        // Soft accent glow
        drawRoundRect(
            color = primary.copy(alpha = barAlpha * 0.30f),
            topLeft = Offset(x - barThickness * 0.85f, topY - barThickness * 0.35f),
            size = Size(barThickness * 1.7f, barH + barThickness * 0.7f),
            cornerRadius = CornerRadius(barThickness * 0.85f, barThickness * 0.85f)
        )
        // Bright core
        drawRoundRect(
            color = hot.copy(alpha = barAlpha),
            topLeft = Offset(x - barThickness * 0.5f, topY),
            size = Size(barThickness, barH),
            cornerRadius = CornerRadius(barThickness * 0.5f, barThickness * 0.5f)
        )
    }
}

private fun DrawScope.drawFallbackLiquidGlassPill(
    topLeft: Offset,
    pillSize: Size,
    cornerR: Float,
    primary: Color,
    hot: Color,
    deep: Color,
    screenLeft: Color,
    screenCenter: Color,
    screenRight: Color,
    luminance: Float,
    energy: Float,
    time: Float,
    alpha: Float
) {
    val cx = topLeft.x + pillSize.width * 0.5f
    val cy = topLeft.y + pillSize.height * 0.5f

    // Subtle outer border shadow (refined, non-neon API 26-32 fallback)
    drawRoundRect(
        color = Color.Black.copy(alpha = (0.14f + 0.08f * luminance) * alpha),
        topLeft = Offset(topLeft.x - 2f, topLeft.y + 3f),
        size = Size(pillSize.width + 4f, pillSize.height + 5f),
        cornerRadius = CornerRadius(cornerR + 2f, cornerR + 2f)
    )
    drawRoundRect(
        color = primary.copy(alpha = (0.06f + 0.04f * energy) * alpha),
        topLeft = Offset(topLeft.x - 3f, topLeft.y - 3f),
        size = Size(pillSize.width + 6f, pillSize.height + 6f),
        cornerRadius = CornerRadius(cornerR + 3f, cornerR + 3f)
    )

    // Clear glass body
    val bodyClip = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                left = topLeft.x,
                top = topLeft.y,
                right = topLeft.x + pillSize.width,
                bottom = topLeft.y + pillSize.height,
                radiusX = cornerR,
                radiusY = cornerR
            )
        )
    }

    drawPath(
        path = bodyClip,
        brush = Brush.horizontalGradient(
            colors = listOf(
                screenLeft.copy(alpha = 0.34f * alpha),
                Color.White.copy(alpha = 0.14f * alpha),
                screenCenter.copy(alpha = 0.22f * alpha),
                Color.White.copy(alpha = 0.14f * alpha),
                screenRight.copy(alpha = 0.34f * alpha)
            ),
            startX = topLeft.x,
            endX = topLeft.x + pillSize.width
        )
    )

    // Top gloss, clipped inside the body
    clipPath(bodyClip) {
        // Glossy top specular glaze
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.36f * alpha), Color.Transparent),
                startY = topLeft.y,
                endY = topLeft.y + pillSize.height * 0.42f
            ),
            topLeft = Offset(topLeft.x + cornerR * 0.35f, topLeft.y + 1.5f),
            size = Size(pillSize.width - cornerR * 0.7f, pillSize.height * 0.38f),
            cornerRadius = CornerRadius(cornerR, cornerR)
        )
    }

    // 4. Thin refined glass outer rim highlight
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                hot.copy(alpha = 0.56f * alpha),
                primary.copy(alpha = 0.30f * alpha),
                hot.copy(alpha = 0.42f * alpha),
                primary.copy(alpha = 0.30f * alpha),
                hot.copy(alpha = 0.56f * alpha)
            ),
            startX = topLeft.x,
            endX = topLeft.x + pillSize.width
        ),
        topLeft = topLeft,
        size = pillSize,
        cornerRadius = CornerRadius(cornerR, cornerR),
        style = Stroke(width = 1.8f)
    )
}