package com.max.assistant

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator

/**
 * Stone-drop water ripple that spreads from the notch bar, in its own
 * full-screen, non-touchable overlay, then removes itself. Clear, colourless water.
 * Call from the main thread.
 */
object LiquidStartWave {

    private const val DURATION_MS = 1900L
    private var running = false

    private const val AGSL = """
    uniform shader uBackdrop;
    uniform float uHasBackdrop;
    uniform float2 uSize;
    uniform float2 uBmp;
    uniform float uDp;
    uniform float uP;
    uniform float uHitY;

    float sq(float x) { return x * x; }

    float3 back(float2 p) {
        float2 c = clamp(p / uSize, 0.0, 1.0) * (uBmp - 1.0);
        return float3(uBackdrop.eval(c).rgb);
    }

    // one smooth swell leaving the notch: a main crest with a soft trough on each side
    float water(float2 p) {
        float2 v = p - float2(uSize.x * 0.5, uHitY);
        v.x *= 0.82;                                  // slightly wider than tall
        float dist = length(v);
        float front = uP * (uSize.y - uHitY + 260.0 * uDp) - 40.0 * uDp;
        float u = (front - dist) / (58.0 * uDp);
        float crest = cos(u * 2.2) * exp(-u * u * 0.55);
        float tail = 0.22 * cos(u * 2.6) * exp(-sq(u - 2.3) * 0.5);
        return (crest + tail) / (1.0 + dist / (900.0 * uDp));
    }

    half4 main(float2 p) {
        float e = 2.5 * uDp;
        float h = water(p);
        float xp = water(p + float2(e, 0.0));
        float xm = water(p - float2(e, 0.0));
        float yp = water(p + float2(0.0, e));
        float ym = water(p - float2(0.0, e));
        float2 n = float2(xp - xm, yp - ym) / (2.0 * e) * 28.0 * uDp;
        float curve = (xp + xm + yp + ym - 4.0 * h) / (e * e) * sq(28.0 * uDp);
        float life = smoothstep(0.0, 0.02, uP) * (1.0 - smoothstep(0.72, 1.0, uP));

        float facing = dot(n, float2(-0.55, -0.83));
        float spec = pow(clamp(facing, 0.0, 1.0), 3.0) * life;    // glint on wave faces
        float shade = clamp(-facing, 0.0, 1.0) * life;
        float caustic = sq(clamp(-curve * 0.55, 0.0, 1.0)) * life; // light focused by crests

        if (uHasBackdrop > 0.5) {
            float2 bend = -n * 13.0 * uDp * life;
            float3 col = float3(back(p + bend * 1.03).r, back(p + bend).g, back(p + bend * 0.97).b);
            col *= 1.0 - shade * 0.14;
            col += float3(spec * 0.32 + caustic * 0.07);
            col = clamp(col, 0.0, 1.0);
            float body = smoothstep(0.0, 0.10, length(n) * life + spec + caustic);
            return half4(half3(col * body), half(body));
        }

        float light = clamp(spec * 0.80 + caustic * 0.35, 0.0, 0.9);
        float dark = clamp(shade * 0.40, 0.0, 0.4);
        float a = light + dark * (1.0 - light);
        return half4(half3(float3(light)), half(a));
    }
    """

    fun play(
        context: Context,
        backdrop: Bitmap? = null,          // sharp screenshot, optional (bends the screen)
        isNova: Boolean = false,
        barCenterY: Float? = null,         // screen px where the bar sits
        onReachTop: () -> Unit             // show the notch bar here
    ) {
        if (running) return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val view = WaveView(context, backdrop, barCenterY)

        @Suppress("DEPRECATION")
        val screen = Point().also { wm.defaultDisplay.getRealSize(it) }
        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            screen.x, screen.y,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        // Android 12+ blocks touches under more opaque pass-through overlays
        val bends = backdrop != null && !backdrop.isRecycled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (!bends) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) params.alpha = 0.8f
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        var barShown = false
        fun showBar() {
            if (!barShown) { barShown = true; onReachTop() }
        }

        if (runCatching { wm.addView(view, params) }.isFailure) {
            showBar()
            return
        }
        running = true

        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MS
            interpolator = PathInterpolator(0.3f, 0.2f, 0.55f, 1f)
            addUpdateListener {
                view.progress = it.animatedValue as Float
                view.invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    running = false
                    runCatching { wm.removeView(view) }
                    showBar()
                }
                override fun onAnimationCancel(animation: Animator) {
                    running = false
                    runCatching { wm.removeView(view) }
                    showBar()
                }
            })
            showBar()
            view.postDelayed({ start() }, 110L)
        }
    }

    private class WaveView(context: Context, bmp: Bitmap?, hitY: Float?) : View(context) {
        var progress = 0f
        private val dp = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val hit = hitY ?: (56 * dp)
        private val shader: RuntimeShader? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                runCatching { RuntimeShader(AGSL) }.getOrNull() else null

        init {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) shader?.let { s ->
                val source = bmp?.takeIf { !it.isRecycled }
                val input = source ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                val tex = BitmapShader(input, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                tex.filterMode = BitmapShader.FILTER_MODE_LINEAR
                s.setInputShader("uBackdrop", tex)
                s.setFloatUniform("uHasBackdrop", if (source != null) 1f else 0f)
                s.setFloatUniform("uBmp", input.width.toFloat(), input.height.toFloat())
                s.setFloatUniform("uDp", dp)
                paint.shader = s
            }
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && canvas.isHardwareAccelerated) {
                shader.setFloatUniform("uSize", w, h)
                shader.setFloatUniform("uP", progress)
                shader.setFloatUniform("uHitY", hit)
                paint.shader = shader
                canvas.drawRect(0f, 0f, w, h, paint)
                return
            }
            // Android 8-12 or software canvas: clear ripple rings
            paint.shader = null
            val radius = progress * (h + 120 * dp)
            val fade = ((1f - progress) / 0.3f).coerceIn(0f, 1f)
            paint.style = Paint.Style.STROKE
            for (i in 0..2) {
                val r = radius - i * 65 * dp
                if (r <= 0f) continue
                for (k in 3 downTo 1) {
                    paint.strokeWidth = k * 8 * dp
                    paint.color = Color.argb((22 * fade).toInt(), 255, 255, 255)
                    canvas.drawCircle(w / 2, hit, r, paint)
                }
            }
        }
    }
}
