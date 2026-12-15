package com.max.assistant

import android.animation.ValueAnimator
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class NovaOrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    PROCESSING
}

private data class MistSpark(
    val baseAngle: Float,
    val radiusFrac: Float,
    val speedMult: Float,
    val phase: Float
)

private const val SMOOTH_VELVET_AURA_AGSL = """
    uniform float2 uResolution;
    uniform float uTime;
    uniform float uIntensity;

    float hash(float2 p) {
        return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453);
    }

    float noise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        f = f * f * (3.0 - 2.0 * f);
        float a = hash(i);
        float b = hash(i + float2(1.0, 0.0));
        float c = hash(i + float2(0.0, 1.0));
        float d = hash(i + float2(1.0, 1.0));
        return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
    }

    float fbm(float2 p) {
        float v = 0.0;
        float a = 0.5;
        for (int i = 0; i < 3; i++) {
            v += a * noise(p);
            p = p * 1.85 + float2(2.3, 4.1);
            a *= 0.5;
        }
        return v;
    }

    half4 main(float2 fragCoord) {
        float2 uv = (fragCoord - 0.5 * uResolution) / min(uResolution.x, uResolution.y);
        float r = length(uv) * 2.0;
        if (r > 1.0) {
            return half4(0.0);
        }

        // Ultra-smooth low-frequency silk mist (no sun rays, no spiky lines)
        float t = uTime * 0.35;
        float2 q = uv * 1.6 + float2(cos(t * 0.7), sin(t * 0.5)) * 0.25;
        float mist = fbm(q + fbm(q * 0.9 - float2(t * 0.3, -t * 0.25)));
        mist = smoothstep(0.15, 0.85, mist);

        // Smooth Gaussian-like radial falloff
        float falloff = smoothstep(1.0, 0.26, r);
        falloff = falloff * falloff;

        float alpha = falloff * (0.28 + 0.42 * mist) * (0.55 + 0.45 * uIntensity);
        alpha = clamp(alpha, 0.0, 0.78);

        float3 warmGold = float3(0.88, 0.68, 0.26);
        float3 champagne = float3(0.98, 0.88, 0.64);
        float3 softWhite = float3(1.0, 0.97, 0.90);

        float3 col = mix(warmGold, champagne, mist);
        col = mix(col, softWhite, smoothstep(0.55, 0.9, mist) * 0.35);

        return half4(col * alpha, alpha);
    }
"""

/**
 * Circular App Logo inside a smooth sapphire-obsidian crystal lens.
 */
@Composable
fun VLogo(
    modifier: Modifier = Modifier,
    size: Dp = 104.dp,
    goldColor: Color = Color(0xFFF3C64F),
    isActive: Boolean = false
) {
    val champagneLight = Color(0xFFFFF6D6)
    val deepGold = Color(0xFFB8860B)
    val glowAlpha by animateFloatAsState(
        targetValue = if (isActive) 0.92f else 0.58f,
        animationSpec = tween(450, easing = FastOutSlowInEasing),
        label = "vlogo_glow"
    )

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFF07080C), CircleShape)
            .border(
                width = 1.4.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.80f),
                        champagneLight.copy(alpha = 0.72f),
                        goldColor.copy(alpha = glowAlpha),
                        deepGold.copy(alpha = 0.30f),
                        Color(0xFFCBD5E1).copy(alpha = 0.50f)
                    )
                ),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.app_logo),
            contentDescription = "Vash AI Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            drawCircle(
                brush = Brush.radialGradient(
                    0.58f to Color.Transparent,
                    0.88f to Color(0x55050609),
                    1.0f to Color(0x99050609),
                    center = Offset(w / 2f, h / 2f),
                    radius = w * 0.5f
                ),
                radius = w * 0.5f,
                center = Offset(w / 2f, h / 2f)
            )
            drawArc(
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.52f), Color.Transparent),
                    start = Offset(w * 0.15f, h * 0.08f),
                    end = Offset(w * 0.65f, h * 0.45f)
                ),
                startAngle = 205f,
                sweepAngle = 92f,
                useCenter = false,
                topLeft = Offset(w * 0.07f, h * 0.07f),
                size = Size(w * 0.86f, h * 0.86f),
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * Smooth, Velvety Ambient Golden Aura (NO sun-ray tendrils, NO sharp spikes, NO resets):
 * - Ultra-smooth AGSL velvet mist shader (API 33+) + layered soft diffuse radial clouds
 * - Gentle breathing expansion synced with voice state & audio amplitude
 * - Restraint 16 soft floating dust motes
 */
@Composable
fun AudioAura(
    orbState: NovaOrbState,
    goldColor: Color = Color(0xFFF3C64F),
    audioAmplitude: Float = 0f,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val champagne = Color(0xFFFFF4D2)

    val targetIntensity = when (orbState) {
        NovaOrbState.IDLE -> 0.52f
        NovaOrbState.LISTENING -> 0.92f + audioAmplitude.coerceIn(0f, 1f) * 0.22f
        NovaOrbState.THINKING -> 0.78f
        NovaOrbState.SPEAKING -> 0.96f + audioAmplitude.coerceIn(0f, 1f) * 0.22f
        NovaOrbState.PROCESSING -> 0.82f
    }
    val targetSpeed = when (orbState) {
        NovaOrbState.IDLE -> 1.0f
        NovaOrbState.LISTENING -> 1.65f
        NovaOrbState.THINKING -> 1.45f
        NovaOrbState.SPEAKING -> 1.8f
        NovaOrbState.PROCESSING -> 1.55f
    }

    val smoothIntensity by animateFloatAsState(targetIntensity, tween(550, easing = FastOutSlowInEasing), label = "aura_int")
    val smoothSpeed by animateFloatAsState(targetSpeed, tween(600, easing = FastOutSlowInEasing), label = "aura_spd")

    // Monotonic continuous time (never resets)
    var continuousTime by remember { mutableFloatStateOf(0f) }
    val currentSpeed by rememberUpdatedState(smoothSpeed)
    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withInfiniteAnimationFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    continuousTime += dt * currentSpeed
                }
                lastNanos = frameNanos
            }
        }
    }

    val mistShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(SMOOTH_VELVET_AURA_AGSL) }.getOrNull()
        } else null
    }

    val motes = remember {
        List(16) { i ->
            MistSpark(
                baseAngle = (i / 16f) * (2f * PI).toFloat(),
                radiusFrac = 0.62f + ((i * 17) % 24) / 100f,
                speedMult = 0.25f + (i % 4) * 0.08f,
                phase = (i * 0.41f) % (2f * PI).toFloat()
            )
        }
    }
    val motePts = remember { ArrayList<Offset>(16) }

    Box(
        modifier = modifier.size(258.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val maxR = size.minDimension * 0.49f
            val breath = 0.94f + 0.06f * sin(continuousTime * 1.2f)

            // 1. Primary smooth diffuse golden aura
            drawCircle(
                brush = Brush.radialGradient(
                    0.22f to champagne.copy(alpha = 0.26f * smoothIntensity),
                    0.50f to goldColor.copy(alpha = 0.24f * smoothIntensity),
                    0.78f to goldColor.copy(alpha = 0.07f * smoothIntensity),
                    1.0f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = maxR * breath
                ),
                radius = maxR * breath,
                center = Offset(cx, cy)
            )

            // 2. Smooth drifting velvet mist (AGSL on API 33+, dual-offset soft clouds on older APIs)
            if (mistShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                mistShader.setFloatUniform("uResolution", w, h)
                mistShader.setFloatUniform("uTime", continuousTime)
                mistShader.setFloatUniform("uIntensity", smoothIntensity)
                drawRect(brush = ShaderBrush(mistShader))
            } else {
                val dx = cos(continuousTime * 0.6f) * 14.dp.toPx()
                val dy = sin(continuousTime * 0.5f) * 12.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to champagne.copy(alpha = 0.22f * smoothIntensity),
                        0.6f to goldColor.copy(alpha = 0.12f * smoothIntensity),
                        1f to Color.Transparent,
                        center = Offset(cx + dx, cy + dy),
                        radius = maxR * 0.78f
                    ),
                    radius = maxR * 0.78f,
                    center = Offset(cx + dx, cy + dy)
                )
            }

            // 3. Subtle floating dust motes (soft, minimal, never spiky)
            motePts.clear()
            motes.forEach { m ->
                val ang = m.baseAngle + continuousTime * m.speedMult
                val r = maxR * m.radiusFrac * (0.94f + 0.06f * sin(continuousTime + m.phase))
                motePts.add(Offset(cx + cos(ang) * r, cy + sin(ang) * r))
            }
            if (motePts.isNotEmpty()) {
                drawPoints(
                    points = motePts,
                    pointMode = PointMode.Points,
                    color = champagne.copy(alpha = 0.42f * smoothIntensity),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        content()
    }
}

/**
 * Combined Circular App Logo + Smooth Velvet Golden Aura.
 */
@Composable
fun NovaCentralOrb(
    orbState: NovaOrbState,
    goldColor: Color = Color(0xFFF3C64F),
    silverColor: Color = Color(0xFFE2E8F0),
    audioAmplitude: Float = 0f,
    onClick: () -> Unit
) {
    AudioAura(
        orbState = orbState,
        goldColor = goldColor,
        audioAmplitude = audioAmplitude,
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { onClick() }
    ) {
        VLogo(
            size = 132.dp,
            goldColor = goldColor,
            isActive = orbState != NovaOrbState.IDLE
        )
    }
}
