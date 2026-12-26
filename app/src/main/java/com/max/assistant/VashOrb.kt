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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** Ring + live orb. energy: 0 = idle (dim steel ring), 1 = active (illuminated outer & inner coil glow). */
@Composable
fun VashReactorHero(energy: Float, onClick: () -> Unit) {
    val power by animateFloatAsState(energy.coerceIn(0f, 1f), tween(700), label = "ring_power")
    var coilPhase by remember { mutableFloatStateOf(0f) }
    var ringAngleDeg by remember { mutableFloatStateOf(0f) }
    var ringVelDegPerSec by remember { mutableFloatStateOf(0f) }
    var isDraggingRing by remember { mutableStateOf(false) }
    val latestPower by rememberUpdatedState(power)
    val latestOnClick by rememberUpdatedState(onClick)
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                coilPhase += dt * (0.25f + 1.15f * latestPower)

                if (!isDraggingRing) {
                    if (latestPower > 0.08f) {
                        // ON state: ultra-calm slow rotation (6 deg/sec)
                        val targetVel = 6f * latestPower
                        ringVelDegPerSec += (targetVel - ringVelDegPerSec) * (dt * 2.5f).coerceAtMost(1f)
                        ringAngleDeg += ringVelDegPerSec * dt
                    } else {
                        // OFF state: free momentum spin that smoothly slows down to a stop
                        if (abs(ringVelDegPerSec) > 0.4f) {
                            ringAngleDeg += ringVelDegPerSec * dt
                            ringVelDegPerSec *= exp(-dt * 1.45f)
                        } else {
                            ringVelDegPerSec = 0f
                        }
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .size(320.dp)
            .drawBehind {
                if (power > 0.02f) {
                    val maxR = size.minDimension * 0.495f
                    val outerRingR = size.minDimension * 0.372f
                    val coilRingR = size.minDimension * 0.270f

                    // 1. Wide soft golden ambient glow behind the whole Arc Reactor
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to Color.Transparent,
                            0.44f to Color(0xFFFFE599).copy(alpha = 0.22f * power),
                            0.62f to Color(0xFFF3C64F).copy(alpha = 0.28f * power),
                            0.80f to Color(0xFFD4AF37).copy(alpha = 0.14f * power),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = maxR
                        ),
                        radius = maxR,
                        center = center
                    )

                    // 2. Crisp glowing golden ring right behind the outer bezel edge
                    drawCircle(
                        color = Color(0xFFF3C64F).copy(alpha = 0.36f * power),
                        radius = outerRingR,
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 7.dp.toPx())
                    )

                    // 3. Inner segmented coil glow ring (lights up the small golden coils inside the reactor!)
                    drawCircle(
                        color = Color(0xFFFFF3B8).copy(alpha = 0.58f * power),
                        radius = coilRingR,
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 11.dp.toPx())
                    )
                    drawCircle(
                        color = Color(0xFFFFD866).copy(alpha = 0.85f * power),
                        radius = coilRingR,
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.5.dp.toPx())
                    )

                    // 4. Slow luminous energy arc rotating around the inner reactor coils (no zoom!)
                    val startDeg = (coilPhase * 57.2958f) % 360f
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.25f to Color(0xFFFFF8D6).copy(alpha = 0.70f * power),
                            0.45f to Color.Transparent,
                            0.75f to Color(0xFFFFE599).copy(alpha = 0.55f * power),
                            1.0f to Color.Transparent,
                            center = center
                        ),
                        startAngle = startDeg,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(center.x - coilRingR, center.y - coilRingR),
                        size = androidx.compose.ui.geometry.Size(coilRingR * 2f, coilRingR * 2f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 6.dp.toPx(),
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                    )
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val startX = down.position.x
                    val startY = down.position.y
                    val distFromCenter = hypot((startX - cx).toDouble(), (startY - cy).toDouble()).toFloat()
                    // Outer ring spin zone (outside the 139dp inner orb radius)
                    val innerOrbRadiusPx = size.width * 0.24f
                    val canSpin = (latestPower <= 0.08f) && (distFromCenter > innerOrbRadiusPx)

                    var prevAngle = atan2((startY - cy).toDouble(), (startX - cx).toDouble()) * (180.0 / PI)
                    var prevTimeMs = down.uptimeMillis
                    var spun = false
                    var tickAccum = 0f
                    var totalMove = 0f
                    val touchSlop = viewConfiguration.touchSlop

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            isDraggingRing = false
                            if (!spun && change != null && totalMove <= touchSlop * 1.6f) {
                                latestOnClick()
                            }
                            break
                        }

                        val dx = change.position.x - startX
                        val dy = change.position.y - startY
                        totalMove = hypot(dx.toDouble(), dy.toDouble()).toFloat()

                        if (canSpin && (spun || totalMove > touchSlop * 0.8f)) {
                            spun = true
                            isDraggingRing = true
                            change.consume()

                            val curAngle = atan2(
                                (change.position.y - cy).toDouble(),
                                (change.position.x - cx).toDouble()
                            ) * (180.0 / PI)
                            var delta = (curAngle - prevAngle).toFloat()
                            if (delta > 180f) delta -= 360f
                            if (delta < -180f) delta += 360f
                            prevAngle = curAngle

                            val dtMs = (change.uptimeMillis - prevTimeMs).coerceAtLeast(1L)
                            prevTimeMs = change.uptimeMillis

                            ringAngleDeg += delta
                            // Smooth angular velocity for buttery momentum flick
                            val instVel = (delta / (dtMs / 1000f)).coerceIn(-900f, 900f)
                            ringVelDegPerSec = ringVelDegPerSec * 0.55f + instVel * 0.45f

                            // Subtle mechanical dial tick every 32 degrees while spinning
                            tickAccum += abs(delta)
                            if (tickAccum >= 32f) {
                                tickAccum = 0f
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painterResource(R.drawable.vash_ring_glow),
            "Vash AI Reactor",
            Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = ringAngleDeg },
            // Low fade when idle (0.48f) so active power-up glow pops dramatically (1.0f)
            alpha = 0.48f + 0.52f * power
        )
        VashLiveOrb(energy, Modifier.size(139.dp).offset(y = 4.dp))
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