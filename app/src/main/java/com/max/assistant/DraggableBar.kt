package com.max.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt

/**
 * Small touchable overlay window for the Liquid Glass bar that starts
 * at the top-middle beneath the notch and can be dragged anywhere on screen.
 */
object DraggableBar {

    private const val WIDTH_DP = 196
    private const val HEIGHT_DP = 104
    private const val PREFS_NAME = "liquid_bar_prefs"
    private const val KEY_POS_X = "bar_pos_x"
    private const val KEY_POS_Y = "bar_pos_y"
    private const val KEY_HAS_CUSTOM = "bar_has_custom_pos"

    fun layoutParams(
        context: Context,
        topCutoutPx: Int,
        restoreSavedPosition: Boolean = false
    ): WindowManager.LayoutParams {
        val metrics = context.resources.displayMetrics
        val width = (WIDTH_DP * metrics.density).roundToInt()
        val height = (HEIGHT_DP * metrics.density).roundToInt()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val defaultX = ((metrics.widthPixels - width) / 2).coerceAtLeast(0)
        // Center the visible bar right beneath the display cutout / status notch
        val defaultY = (LiquidGlassSampler.barTopPx(metrics.density, topCutoutPx) -
            ((HEIGHT_DP - 58f) * 0.5f) * metrics.density).roundToInt().coerceAtLeast(0)

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasCustom = restoreSavedPosition && prefs.getBoolean(KEY_HAS_CUSTOM, false)
        val startX = if (hasCustom) {
            prefs.getInt(KEY_POS_X, defaultX)
                .coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
        } else {
            defaultX
        }
        val startY = if (hasCustom) {
            prefs.getInt(KEY_POS_Y, defaultY)
                .coerceIn(0, (metrics.heightPixels - height).coerceAtLeast(0))
        } else {
            defaultY
        }

        @Suppress("DEPRECATION")
        return WindowManager.LayoutParams(
            width,
            height,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    /** Clears saved custom position so next show starts at the top middle again. */
    fun resetPosition(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_POS_X)
            .remove(KEY_POS_Y)
            .putBoolean(KEY_HAS_CUSTOM, false)
            .apply()
    }

    /** Call once with the ComposeView that was added using [layoutParams]. */
    @SuppressLint("ClickableViewAccessibility")
    fun attach(view: View, windowManager: WindowManager, params: WindowManager.LayoutParams) {
        var startX = 0
        var startY = 0
        var downX = 0f
        var downY = 0f
        var moved = false

        fun relayoutAndClamp(v: View) {
            val metrics = v.resources.displayMetrics
            val maxX = (metrics.widthPixels - params.width).coerceAtLeast(0)
            val maxY = (metrics.heightPixels - params.height).coerceAtLeast(0)
            val clampedX = params.x.coerceIn(0, maxX)
            val clampedY = params.y.coerceIn(0, maxY)
            params.x = clampedX
            params.y = clampedY
            if (v.isAttachedToWindow) {
                runCatching {
                    windowManager.updateViewLayout(v, params)
                    v.requestLayout()
                    v.invalidate()
                }
            }
        }

        val layoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val metrics = v.resources.displayMetrics
            val maxX = (metrics.widthPixels - params.width).coerceAtLeast(0)
            val maxY = (metrics.heightPixels - params.height).coerceAtLeast(0)
            if (params.x !in 0..maxX || params.y !in 0..maxY) {
                relayoutAndClamp(v)
            }
        }

        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                // Re-sync layout when Android restores the overlay after Settings/system windows hide it
                v.post { relayoutAndClamp(v) }
                v.addOnLayoutChangeListener(layoutListener)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.removeOnLayoutChangeListener(layoutListener)
            }
        })

        // Also re-sync immediately after returning from hidden overlay states (e.g. Android Settings)
        view.viewTreeObserver.addOnWindowFocusChangeListener {
            view.post { relayoutAndClamp(view) }
        }
        view.viewTreeObserver.addOnGlobalLayoutListener {
            if (view.isAttachedToWindow && view.visibility == View.VISIBLE) {
                val metrics = view.resources.displayMetrics
                val maxX = (metrics.widthPixels - params.width).coerceAtLeast(0)
                val maxY = (metrics.heightPixels - params.height).coerceAtLeast(0)
                if (params.x !in 0..maxX || params.y !in 0..maxY) {
                    relayoutAndClamp(view)
                }
            }
        }

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!moved && (dx * dx + dy * dy) > 16f) moved = true
                    val metrics = v.resources.displayMetrics
                    params.x = (startX + dx.roundToInt())
                        .coerceIn(0, (metrics.widthPixels - params.width).coerceAtLeast(0))
                    params.y = (startY + dy.roundToInt())
                        .coerceIn(0, (metrics.heightPixels - params.height).coerceAtLeast(0))
                    if (v.isAttachedToWindow) {
                        runCatching { windowManager.updateViewLayout(v, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        v.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putInt(KEY_POS_X, params.x)
                            .putInt(KEY_POS_Y, params.y)
                            .putBoolean(KEY_HAS_CUSTOM, true)
                            .apply()
                    }
                    true
                }
                else -> true
            }
        }
    }
}
