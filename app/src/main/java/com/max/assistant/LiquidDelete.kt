package com.max.assistant

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private val Gold = Color(0xFFF3C64F)
private val PaleGold = Color(0xFFFFF4D2)

const val MORPH_END = 220f
const val FLY_START = 320f
const val IMPACT = 760f
const val FLIGHT_TOTAL = 1180f
private const val STAGGER = 220f
private const val MAX_DROPS = 12

/** One message flying into the bin. [from] is in root coordinates. */
class DropFlight(val from: Rect?, val delay: Float, val side: Float)

/** A running delete. [clock] is read only in layout and draw, so nothing recomposes per frame. */
class DeleteRun(val flights: Map<String, DropFlight>) {
    var clock by mutableFloatStateOf(0f)
    val total: Float = (flights.values.maxOfOrNull { it.delay } ?: 0f) + FLIGHT_TOTAL

    companion object {
        fun create(keys: List<String>, bounds: Map<String, Rect>): DeleteRun {
            var visible = 0
            return DeleteRun(keys.associateWith { key ->
                val from = bounds[key]?.takeIf { visible < MAX_DROPS }
                val order = if (from != null) visible++ else 0
                DropFlight(from, minOf(order, 3) * STAGGER, if (order % 2 == 0) -1f else 1f)
            })
        }
    }
}

fun dropEase(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Round glass dustbin. Draws its lid, bounce and count from the running delete. */
@Composable
fun LiquidTrashButton(
    run: DeleteRun?,
    selectedCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val badgePaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
            color = 0xFF1A1303.toInt()
        }
    }
    Canvas(
        modifier = modifier
            .size(84.dp)
            .semantics { contentDescription = "Delete selected messages" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = run == null && selectedCount > 0,
                onClick = onClick
            )
    ) {
        val u = size.width / 168f
        val time = run?.clock ?: 0f
        var opening = 0f
        var hit = 0f
        var landed = 0
        run?.flights?.values?.forEach { f ->
            if (f.from == null) return@forEach
            val m = time - f.delay
            opening = maxOf(opening, ((m - 300f) / 150f).coerceIn(0f, 1f) * (1f - ((m - 790f) / 120f).coerceIn(0f, 1f)))
            if (m >= IMPACT) {
                landed++
                if (m < IMPACT + 380f) hit = (m - IMPACT) / 380f
            }
        }
        val bounce = if (hit > 0f) sin(hit * 3f * PI.toFloat()) * (1f - hit) else 0f
        val badge = if (run == null) selectedCount else if (landed == run.flights.values.count { it.from != null }) run.flights.size else landed
        val cx = size.width / 2f
        val cy = size.height / 2f

        scale(1f + 0.22f * bounce, 1f - 0.2f * bounce, Offset(cx, size.height)) {
            drawCircle(Color(0xF21E1E25), radius = 80f * u)
            drawCircle(Color(0x70FFFFFF), radius = 80f * u, style = Stroke(3f * u))

            val y = cy - 18f * u
            val w = 7f * u
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
                Color(0xFFF4F4F6), Offset(cx + x1 * u, y + y1 * u), Offset(cx + x2 * u, y + y2 * u),
                strokeWidth = w, cap = StrokeCap.Round
            )
            line(-28f, 2f, -22f, 56f)
            line(-22f, 56f, 22f, 56f)
            line(22f, 56f, 28f, 2f)
            line(-10f, 16f, -10f, 40f)
            line(10f, 16f, 10f, 40f)
            rotate(-48f * opening, Offset(cx - 38f * u, y - 8f * u)) {
                line(-38f, -8f, 38f, -8f)
                line(-12f, -22f, 12f, -22f)
            }
        }
        if (badge > 0) {
            val at = Offset(cx + 56f * u, cy - 56f * u)
            drawCircle(Gold, radius = 25f * u, center = at)
            badgePaint.textSize = 28f * u
            drawIntoCanvas { it.nativeCanvas.drawText(badge.toString(), at.x, at.y + 10f * u, badgePaint) }
        }
    }
}

private class Splash(val angle: Float, val distance: Float, val radius: Float)

/** Full-screen layer above the list: drops, trails and splash. */
@Composable
fun LiquidDeleteOverlay(
    run: DeleteRun?,
    origin: () -> Offset,
    bin: () -> Offset,
    modifier: Modifier = Modifier
) {
    val splashes = remember {
        val r = Random(5)
        List(22) {
            Splash(-r.nextFloat() * PI.toFloat(), 45f + r.nextFloat() * 70f, 2.5f + r.nextFloat() * 4f)
        }
    }
    val glow = remember {
        Paint().apply { asFrameworkPaint().isAntiAlias = true }
    }
    if (run == null) return

    Canvas(modifier = modifier) {
        val dp = density
        val shift = origin()
        val target = bin() - shift
        run.flights.values.forEach { flight ->
            val from = flight.from ?: return@forEach
            val m = run.clock - flight.delay
            if (m <= 0f) return@forEach
            val start = from.center - shift
            val drop = 46f * dp

            if (m < MORPH_END) {
                val t = dropEase(m / MORPH_END)
                val w = mix(from.width, drop, t)
                val h = mix(from.height, drop, t) + 7f * dp * sin(PI.toFloat() * t)
                glassDrop(start, w, h, (t * 2.2f).coerceAtMost(1f), glow)
            } else if (m < FLY_START) {
                val s = sin(PI.toFloat() * (m - MORPH_END) / (FLY_START - MORPH_END))
                glassDrop(start.copy(y = start.y - 5f * dp * s), drop + 9f * dp * s, drop - 7f * dp * s, 1f, glow)
            } else if (m < IMPACT) {
                val t = (m - FLY_START) / (IMPACT - FLY_START)
                val e = dropEase(t) * dropEase(t) * (1.7f - 0.7f * dropEase(t))
                val control = Offset(
                    (size.width / 2f + flight.side * 165f * dp).coerceIn(20f * dp, size.width - 20f * dp),
                    start.y - 130f * dp
                )
                fun at(q: Float) = Offset(
                    (1 - q).pow(2) * start.x + 2 * (1 - q) * q * control.x + q * q * target.x,
                    (1 - q).pow(2) * start.y + 2 * (1 - q) * q * control.y + q * q * target.y
                )
                for (k in 8 downTo 1) {
                    drawCircle(
                        Gold.copy(alpha = 0.55f * (1f - k / 9f)),
                        radius = (13f - k * 1.3f) * dp,
                        center = at((e - k * 0.035f).coerceAtLeast(0f))
                    )
                }
                val p = at(e)
                val next = at((e + 0.02f).coerceAtMost(1f))
                val angle = atan2(next.y - p.y, next.x - p.x) * 180f / PI.toFloat()
                val base = mix(46f, 27f, e) * dp
                val stretch = 1f + 0.45f * sin(PI.toFloat() * t)
                translate(p.x, p.y) {
                    rotate(angle, Offset.Zero) {
                        glassDrop(Offset.Zero, base * stretch, base / stretch.pow(0.6f), 1f, glow)
                    }
                }
            } else {
                val t = (m - IMPACT) / (FLIGHT_TOTAL - IMPACT)
                if (t < 1f) {
                    drawCircle(
                        Gold.copy(alpha = 0.86f * (1f - t)),
                        radius = (45f + 75f * dropEase(t)) * dp,
                        center = target,
                        style = Stroke((4f * (1f - t) + 0.5f) * dp)
                    )
                    splashes.forEach { s ->
                        val x = target.x + cos(s.angle) * s.distance * t * 1.4f * dp
                        val y = target.y - 10f * dp + (sin(s.angle) * s.distance * 1.3f * t + 130f * t * t) * dp
                        drawCircle(Color(0xFFFFE39A).copy(alpha = 1f - t * 0.5f), s.radius * (1f - t) * dp, Offset(x, y))
                    }
                }
            }
        }
    }
}

private fun DrawScope.glassDrop(center: Offset, w: Float, h: Float, alpha: Float, glow: Paint) {
    val topLeft = Offset(center.x - w / 2f, center.y - h / 2f)
    val size = Size(w, h)
    val radius = CornerRadius(minOf(w, h) / 2f)

    glow.asFrameworkPaint().apply {
        color = Gold.copy(alpha = 0.02f).toArgb()
        setShadowLayer(9.dp.toPx(), 0f, 0f, Gold.copy(alpha = 0.55f * alpha).toArgb())
    }
    drawIntoCanvas {
        it.nativeCanvas.drawRoundRect(
            topLeft.x, topLeft.y, topLeft.x + w, topLeft.y + h, radius.x, radius.x, glow.asFrameworkPaint()
        )
    }
    drawRoundRect(
        brush = Brush.radialGradient(
            0f to Color(0xF0FFF6D8), 0.45f to Color(0xD9F3C64F), 1f to Color(0xE68A5B10),
            center = Offset(center.x - w * 0.18f, center.y - h * 0.25f),
            radius = (maxOf(w, h) * 0.75f).coerceAtLeast(1f)
        ),
        topLeft = topLeft, size = size, cornerRadius = radius, alpha = alpha
    )
    drawRoundRect(PaleGold.copy(alpha = 0.8f * alpha), topLeft, size, radius, style = Stroke(1.5.dp.toPx()))
    drawOval(
        Color.White.copy(alpha = 0.85f * alpha),
        topLeft = Offset(center.x - w * 0.3f, center.y - h * 0.36f),
        size = Size(w * 0.32f, h * 0.2f)
    )
}