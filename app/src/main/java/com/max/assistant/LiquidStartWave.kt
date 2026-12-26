package com.max.assistant

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator

/**
 * Siri-style water wave: rises from the bottom edge to the notch in its own
 * full-screen, non-touchable overlay, then removes itself. Clear, colourless water.
 * Call from the main thread.
 */
object LiquidStartWave {

    private const val DURATION_MS = 1500L
    private var running = false

    private const val AGSL = """
    uniform shader uBackdrop;
    uniform float uHasBackdrop;
    uniform float2 uSize;
    uniform float2 uBmp;
    uniform float uDp;
    uniform float uP;
    uniform float uIsNova;

    float sq(float x) { return x * x; }

    float3 back(float2 p) {
        float2 c = clamp(p / uSize, 0.0, 1.0) * (uBmp - 1.0);
        return float3(uBackdrop.eval(c).rgb);
    }

    // height of the water surface: a train of rings leaving the bottom centre
    float water(float2 p) {
        float2 v = p - float2(uSize.x * 0.5, uSize.y + 40.0 * uDp);
        float wob = sin(p.x / (47.0 * uDp) + uP * 7.0) * 9.0 * uDp
                  + sin((p.x + p.y) / (71.0 * uDp) - uP * 9.0) * 7.0 * uDp;
        float d = length(v) + wob - uP * (uSize.y + 380.0 * uDp);
        return sin(d / (21.0 * uDp)) * exp(-sq((d + 50.0 * uDp) / (105.0 * uDp)));
    }

    half4 main(float2 p) {
        float e = 2.0 * uDp;
        float h = water(p);
        float2 g = float2(water(p + float2(e, 0.0)) - water(p - float2(e, 0.0)),
                          water(p + float2(0.0, e)) - water(p - float2(0.0, e))) / (2.0 * e);
        float2 n = g * 21.0 * uDp;                    // surface slope, about -1..1
        float life = smoothstep(0.0, 0.06, uP) * (1.0 - smoothstep(0.78, 1.0, uP));

        float spec = pow(max(dot(n, float2(0.35, 0.94)), 0.0), 6.0) * life;
        float shade = max(-dot(n, float2(0.35, 0.94)), 0.0) * life;
        float body = clamp((abs(h) + length(n)) * 1.4, 0.0, 1.0) * life;

        float3 tint = mix(float3(0.95, 0.82, 0.48), float3(0.76, 0.82, 0.90), uIsNova);
        if (uHasBackdrop > 0.5) {
            float3 col = back(p - n * 22.0 * uDp * life);
            col *= 1.0 - shade * 0.16;
            // Subtle light tint on the water body & lit crests (gold for Max, silver for Nova)
            col = mix(col, col * float3(1.03, 1.00, 0.94) + tint * 0.10, body * 0.45);
            col += tint * spec * 0.32 + float3(spec * 0.28);
            col = clamp(col, 0.0, 1.0);
            return half4(half3(col * body), half(body));
        }

        // no screenshot: clear water with a subtle shimmer (gold for Max, silver for Nova)
        float light = clamp(spec * 0.72 + max(h, 0.0) * 0.10 * life, 0.0, 0.85);
        float dark = clamp(shade * 0.24, 0.0, 0.3);
        float a = light + dark * (1.0 - light);
        return half4(half3(mix(float3(light), tint * light, 0.55)), half(a));
    }
    """

    fun play(
        context: Context,
        backdrop: Bitmap? = null,          // sharp screenshot, optional (bends the screen)
        isNova: Boolean = false,
        onReachTop: () -> Unit             // show the notch bar here
    ) {
        if (running) return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val view = WaveView(context, backdrop, isNova)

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
        )
        // Android 12+ blocks touches under more opaque pass-through overlays
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) params.alpha = 0.8f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        var barShown = false
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        lateinit var safetyTimeout: Runnable
        fun finishWave() {
            mainHandler.removeCallbacks(safetyTimeout)
            running = false
            runCatching { wm.removeView(view) }
            if (!barShown) { barShown = true; onReachTop() }
        }
        safetyTimeout = Runnable { finishWave() }

        if (runCatching { wm.addView(view, params) }.isFailure) {
            if (!barShown) { barShown = true; onReachTop() }
            return
        }
        running = true
        // Safety fallback so the notch bar ALWAYS appears even if animator frames stall
        mainHandler.postDelayed(safetyTimeout, DURATION_MS + 300L)

        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MS
            interpolator = PathInterpolator(0.4f, 0.15f, 0.5f, 1f)
            addUpdateListener {
                view.progress = it.animatedValue as Float
                view.invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    finishWave()
                }
                override fun onAnimationCancel(animation: Animator) {
                    finishWave()
                }
            })
            start()
        }
    }

    private class WaveView(context: Context, bmp: Bitmap?, private val isNova: Boolean) : View(context) {
        var progress = 0f
        private val dp = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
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
                s.setFloatUniform("uIsNova", if (isNova) 1f else 0f)
                paint.shader = s
            }
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && canvas.isHardwareAccelerated) {
                shader.setFloatUniform("uSize", w, h)
                shader.setFloatUniform("uP", progress)
                paint.shader = shader
                canvas.drawRect(0f, 0f, w, h, paint)
                return
            }
            // Android 8-12 or software canvas: clear ripple rings
            paint.shader = null
            val radius = progress * (h + 380 * dp)
            val fade = ((1f - progress) / 0.22f).coerceIn(0f, 1f)
            paint.style = Paint.Style.STROKE
            for (i in 0..2) {
                val r = radius - i * 65 * dp
                if (r <= 0f) continue
                for (k in 3 downTo 1) {
                    paint.strokeWidth = k * 8 * dp
                    paint.color = if (isNova) {
                        Color.argb((26 * fade).toInt(), 210, 218, 232)
                    } else {
                        Color.argb((26 * fade).toInt(), 245, 214, 132)
                    }
                    canvas.drawCircle(w / 2, h + 40 * dp, r, paint)
                }
            }
        }
    }
}