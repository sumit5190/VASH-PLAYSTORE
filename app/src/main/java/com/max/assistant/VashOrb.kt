package com.max.assistant

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlin.math.sin

/** Ring + live orb. energy: 0 = idle (dim, slow), 1 = full active (bright glow + lively motion). */
@Composable
fun VashReactorHero(energy: Float, onClick: () -> Unit) {
    val power by animateFloatAsState(energy.coerceIn(0f, 1f), tween(700), label = "ring_power")
    var pulsePhase by remember { mutableFloatStateOf(0f) }
    val latestPower by rememberUpdatedState(power)

    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                pulsePhase += (now - last) / 1e9f * (0.9f + 2.2f * latestPower)
                last = now
            }
        }
    }

    val breath = 0.90f + 0.10f * sin(pulsePhase * 1.4f)

    Box(
        modifier = Modifier
            .size(320.dp)
            .drawBehind {
                if (power > 0.02f) {
                    val r = size.minDimension * 0.495f
                    val glowA = power * breath
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to Color.Transparent,
                            0.38f to Color(0xFFFFE599).copy(alpha = 0.16f * glowA),
                            0.62f to Color(0xFFF3C64F).copy(alpha = 0.22f * glowA),
                            0.84f to Color(0xFFD4AF37).copy(alpha = 0.09f * glowA),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = r
                        ),
                        radius = r,
                        center = center
                    )
                }
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painterResource(R.drawable.vash_ring_glow),
            "Vash AI Reactor",
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 1f + 0.018f * power * sin(pulsePhase * 1.4f)
                    scaleX = s
                    scaleY = s
                },
            alpha = 0.36f + 0.64f * power
        )
        VashLiveOrb(energy, Modifier.size(139.dp))
    }
}

@Composable
fun VashLiveOrb(energy: Float, modifier: Modifier = Modifier) {
    val e by animateFloatAsState(energy, tween(700), label = "orb_energy")
    val latestEnergy by rememberUpdatedState(e)
    var time by remember { mutableFloatStateOf(0f) }

    // Phase is accumulated, so speed changes never make the orb jump.
    // Idle (e=0): calm slow drift (0.22x). Active (e=1): fast lively motion (2.5x).
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                time += (now - last) / 1e9f * (0.22f + 2.28f * latestEnergy)
                last = now
            }
        }
    }

    val res = LocalContext.current.resources
    val bitmap = remember { BitmapFactory.decodeResource(res, R.drawable.vash_orb_live) }

    val motionModifier = modifier.graphicsLayer {
        val breathScale = 1f + (0.008f + 0.032f * e) * sin(time * 1.6f)
        scaleX = breathScale
        scaleY = breathScale
        alpha = 0.62f + 0.38f * e
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ShaderOrb(bitmap, motionModifier, { time }, { e })
    } else {
        // Android 12 and older: orb stays still and breathes gently with energy
        Image(
            bitmap.asImageBitmap(), null,
            motionModifier
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ShaderOrb(bitmap: Bitmap, modifier: Modifier, time: () -> Float, energy: () -> Float) {
    val shader = remember {
        RuntimeShader(ORB_SHADER).apply {
            setInputShader("img", BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            setFloatUniform("tex", bitmap.width.toFloat(), bitmap.height.toFloat())
        }
    }
    val brush = remember { ShaderBrush(shader) }
    Canvas(modifier) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("t", time())
        shader.setFloatUniform("e", energy())
        drawRect(brush)
    }
}

private const val ORB_SHADER = """
uniform shader img;
uniform float2 size;
uniform float2 tex;
uniform float t;
uniform float e;

float2 rot(float2 p, float a) {
    return float2(p.x * cos(a) - p.y * sin(a), p.x * sin(a) + p.y * cos(a));
}
half4 sampleAt(float2 q) {
    return img.eval(clamp((q + 1.0) * 0.5, 0.0, 1.0) * tex);
}

float seg(float2 p, float2 a, float2 b) {
    float2 v = b - a;
    return length(p - a - v * clamp(dot(p - a, v) / dot(v, v), 0.0, 1.0));
}

float vDist(float2 p) {
    return min(min(seg(p, float2(-0.30, -0.39), float2(-0.17, -0.07)),
                   seg(p, float2(-0.17, -0.07), float2(0.0, 0.27))),
               min(seg(p, float2(0.0, 0.27), float2(0.14, -0.07)),
                   seg(p, float2(0.14, -0.07), float2(0.31, -0.38))));
}

half4 main(float2 xy) {
    float2 p = xy / size * 2.0 - 1.0;
    float d = length(p) / 0.848;                 // 1.0 = orb rim
    float w = clamp(1.0 - d * d, 0.0, 1.0);      // centre moves, rim stays round

    // keep the V perfectly still: no movement close to it
    float dv = vDist(p);
    float still = smoothstep(0.05, 0.19, dv);
    w *= still;

    // main ribbons: twist, ripple and 3D-like sway (calm at idle, dynamic when active)
    float motion = 0.35 + 0.95 * e;
    float2 a = rot(p, sin(t * 0.9) * (0.14 + 0.24 * e) * w);
    a += w * motion * float2(0.06 * sin(p.y * 5.0 + t * 1.8) + 0.045 * sin(t * 0.8),
                             0.06 * cos(p.x * 4.5 - t * 1.5) + 0.03 * sin(t * 0.6));
    half4 A = sampleAt(a);

    // second copy circling inside, gives depth
    float2 b = rot(p / 0.93, t * 0.55);
    half4 B = sampleAt(b);
    float m = clamp((0.93 - d) / 0.3, 0.0, 1.0) * (0.08 + 0.40 * e) * still
        * smoothstep(0.08, 0.24, vDist(b * 0.93));   // never copy the V elsewhere
    float3 c = float3(A.rgb) + float3(B.rgb) * m * (1.0 - float3(A.rgb));

    // light running around the rim + energy-driven glow intensity (dim on stop, radiant on active)
    float band = exp(-pow(abs(d - 0.95) / 0.09, 2.0));
    c *= 1.0 + band * (0.06 + 0.38 * e) * sin(atan(p.y, p.x) - t * 2.2);
    float brightness = 0.58 + 0.62 * e;
    c *= brightness;
    return half4(half3(min(c, float3(A.a))), A.a);
}
"""