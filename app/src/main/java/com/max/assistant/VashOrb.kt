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

/** Ring + live orb. energy: 0 = idle (slightly softer glow, calm motion), 1 = full active (golden ring glow). */
@Composable
fun VashReactorHero(energy: Float, onClick: () -> Unit) {
    val power by animateFloatAsState(energy.coerceIn(0f, 1f), tween(650), label = "ring_power")

    Box(
        modifier = Modifier
            .size(320.dp)
            .drawBehind {
                if (power > 0.02f) {
                    val maxR = size.minDimension * 0.495f
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to Color.Transparent,
                            0.42f to Color.Transparent,
                            0.62f to Color(0xFFFFE599).copy(alpha = 0.24f * power),
                            0.74f to Color(0xFFF3C64F).copy(alpha = 0.28f * power),
                            0.86f to Color(0xFFD4AF37).copy(alpha = 0.12f * power),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = maxR
                        ),
                        radius = maxR,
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
            Modifier.fillMaxSize(),
            alpha = 0.85f + 0.15f * power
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
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                time += (now - last) / 1e9f * (0.55f + 1.95f * latestEnergy)
                last = now
            }
        }
    }

    val res = LocalContext.current.resources
    val bitmap = remember { BitmapFactory.decodeResource(res, R.drawable.vash_orb_live) }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ShaderOrb(bitmap, modifier, { time }, { e })
    } else {
        // Android 12 and older: steady orb with gentle glow change (no zoom in/out)
        Image(
            bitmap.asImageBitmap(), null,
            modifier,
            alpha = 0.84f + 0.16f * e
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

    // light running around the rim + gentle glow difference between idle and active
    float band = exp(-pow(abs(d - 0.95) / 0.09, 2.0));
    c *= 1.0 + band * (0.14 + 0.28 * e) * sin(atan(p.y, p.x) - t * 2.2);
    float brightness = 0.84 + 0.28 * e;
    c *= brightness;
    return half4(half3(min(c, float3(A.a))), A.a);
}
"""