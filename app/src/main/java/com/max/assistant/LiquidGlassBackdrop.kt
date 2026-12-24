package com.max.assistant

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RectF
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Adaptive colors extracted strictly on-device in memory from the screen area
 * behind the floating Liquid Glass notch bar. Never saved or transmitted.
 */
@Immutable
data class LiquidGlassPalette(
    val leftTint: Color,
    val centerTint: Color,
    val rightTint: Color,
    val accentTint: Color,
    val luminance: Float
)

data class LiquidGlassSample(
    val blurredStrip: Bitmap,
    val palette: LiquidGlassPalette
)

object LiquidGlassSampler {

    /** Top of the resting bar, in screen px. */
    fun barTopPx(density: Float, topCutoutPx: Int): Float =
        if (topCutoutPx > 0) topCutoutPx + 6f * density else 14f * density

    /**
     * The whole screen, so the glass has the right pixels wherever it is dragged.
     * Parameters are kept so existing calls still compile.
     */
    @Suppress("UNUSED_PARAMETER")
    fun captureRectNormalized(
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        topCutoutPx: Int
    ): RectF = RectF(0f, 0f, 1f, 1f)

    /**
     * Crops the normalized region from [fullBitmap], produces a small silky-blurred
     * strip suitable for AGSL lens refraction, and extracts adaptive left/center/right
     * tints + perceptual luminance. Caller owns recycling of [fullBitmap].
     */
    fun extractSample(
        fullBitmap: Bitmap,
        normalizedRect: RectF,
        outWidth: Int = 540,
        outHeight: Int = 1200,
        includeBlurredStrip: Boolean = true
    ): LiquidGlassSample? {
        return runCatching {
            // HARDWARE bitmaps cannot be read with getPixels
            val source = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                fullBitmap.config == Bitmap.Config.HARDWARE
            ) {
                fullBitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
            } else {
                fullBitmap
            }

            val bw = source.width
            val bh = source.height
            if (bw < 8 || bh < 8) return null

            val left = (normalizedRect.left.coerceIn(0f, 0.98f) * bw).roundToInt()
            val top = (normalizedRect.top.coerceIn(0f, 0.98f) * bh).roundToInt()
            val right = (normalizedRect.right.coerceIn(0.02f, 1f) * bw).roundToInt()
            val bottom = (normalizedRect.bottom.coerceIn(0.02f, 1f) * bh).roundToInt()

            val cropW = (right - left).coerceAtLeast(4).coerceAtMost(bw - left)
            val cropH = (bottom - top).coerceAtLeast(4).coerceAtMost(bh - top)
            if (cropW < 4 || cropH < 4) return null

            val cropped = Bitmap.createBitmap(source, left, top, cropW, cropH)
            val scaled = Bitmap.createScaledBitmap(cropped, outWidth, outHeight, true)
            // Never recycle the caller's bitmap
            if (scaled !== cropped && cropped !== fullBitmap) cropped.recycle()
            if (source !== fullBitmap && source !== cropped && source !== scaled) source.recycle()

            val pixels = IntArray(outWidth * outHeight)
            scaled.getPixels(pixels, 0, outWidth, 0, 0, outWidth, outHeight)

            val palette = computePalette(pixels, outWidth, outHeight)

            val blurred = if (includeBlurredStrip) {
                val blurPixels = pixels.copyOf()
                boxBlurHorizontal(blurPixels, outWidth, outHeight, radius = 1)
                boxBlurVertical(blurPixels, outWidth, outHeight, radius = 1)
                Bitmap.createBitmap(blurPixels, outWidth, outHeight, Bitmap.Config.ARGB_8888)
            } else {
                scaled
            }
            if (blurred !== scaled && scaled !== fullBitmap) scaled.recycle()

            LiquidGlassSample(blurredStrip = blurred, palette = palette)
        }.getOrNull()
    }

    /**
     * Resolves safe top offset (in px) so the notch bar hovers cleanly beneath
     * any center punch-hole/display cutout while remaining anchored at the top.
     */
    fun resolveTopCutoutBottomPx(windowManager: WindowManager?, fallbackPx: Int): Int {
        if (windowManager == null) return fallbackPx
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cutout = windowManager.currentWindowMetrics.windowInsets.displayCutout
                val safeTop = cutout?.safeInsetTop ?: 0
                if (safeTop > 0) safeTop else fallbackPx
            } else {
                fallbackPx
            }
        }.getOrDefault(fallbackPx)
    }

    private fun computePalette(pixels: IntArray, w: Int, h: Int): LiquidGlassPalette {
        var lr = 0L; var lg = 0L; var lb = 0L; var lc = 0L
        var cr = 0L; var cg = 0L; var cb = 0L; var cc = 0L
        var rr = 0L; var rg = 0L; var rb = 0L; var rc = 0L

        var bestSat = -1f
        var bestAccent = AndroidColor.rgb(243, 198, 79)
        val hsv = FloatArray(3)

        val third = w / 3
        val twoThird = (w * 2) / 3
        val stride = 2

        var y = 0
        while (y < h) {
            val rowOffset = y * w
            var x = 0
            while (x < w) {
                val c = pixels[rowOffset + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                when {
                    x < third -> { lr += r; lg += g; lb += b; lc++ }
                    x < twoThird -> { cr += r; cg += g; cb += b; cc++ }
                    else -> { rr += r; rg += g; rb += b; rc++ }
                }

                AndroidColor.RGBToHSV(r, g, b, hsv)
                val vibrance = hsv[1] * hsv[2]
                if (vibrance > bestSat && hsv[2] > 0.22f) {
                    bestSat = vibrance
                    bestAccent = c
                }
                x += stride
            }
            y += stride
        }

        val leftColor = avgColor(lr, lg, lb, lc)
        val centerColor = avgColor(cr, cg, cb, cc)
        val rightColor = avgColor(rr, rg, rb, rc)

        val lum = (0.299f * centerColor.red + 0.587f * centerColor.green + 0.114f * centerColor.blue) * 0.6f +
            (0.299f * leftColor.red + 0.587f * leftColor.green + 0.114f * leftColor.blue) * 0.2f +
            (0.299f * rightColor.red + 0.587f * rightColor.green + 0.114f * rightColor.blue) * 0.2f

        val accent = if (bestSat > 0.18f) Color(bestAccent) else centerColor

        return LiquidGlassPalette(
            leftTint = leftColor,
            centerTint = centerColor,
            rightTint = rightColor,
            accentTint = accent,
            luminance = lum.coerceIn(0f, 1f)
        )
    }

    private fun avgColor(r: Long, g: Long, b: Long, count: Long): Color {
        if (count <= 0L) return Color(0xFF1A1612)
        return Color(
            red = (r.toFloat() / count / 255f).coerceIn(0f, 1f),
            green = (g.toFloat() / count / 255f).coerceIn(0f, 1f),
            blue = (b.toFloat() / count / 255f).coerceIn(0f, 1f),
            alpha = 1f
        )
    }

    /** Fast sliding-window horizontal box blur operating in-place. */
    private fun boxBlurHorizontal(pixels: IntArray, w: Int, h: Int, radius: Int) {
        if (radius <= 0 || w <= 1) return
        val temp = IntArray(w)
        val div = radius * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var rSum = 0; var gSum = 0; var bSum = 0
            for (i in -radius..radius) {
                val px = pixels[row + min(w - 1, max(0, i))]
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (x in 0 until w) {
                temp[x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outIdx = row + max(0, x - radius)
                val inIdx = row + min(w - 1, x + radius + 1)
                val pOut = pixels[outIdx]
                val pIn = pixels[inIdx]
                rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
            System.arraycopy(temp, 0, pixels, row, w)
        }
    }

    /** Fast sliding-window vertical box blur operating in-place. */
    private fun boxBlurVertical(pixels: IntArray, w: Int, h: Int, radius: Int) {
        if (radius <= 0 || h <= 1) return
        val temp = IntArray(h)
        val div = radius * 2 + 1
        for (x in 0 until w) {
            var rSum = 0; var gSum = 0; var bSum = 0
            for (i in -radius..radius) {
                val px = pixels[min(h - 1, max(0, i)) * w + x]
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (y in 0 until h) {
                temp[y] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outRow = max(0, y - radius) * w + x
                val inRow = min(h - 1, y + radius + 1) * w + x
                val pOut = pixels[outRow]
                val pIn = pixels[inRow]
                rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
            for (y in 0 until h) {
                pixels[y * w + x] = temp[y]
            }
        }
    }
}