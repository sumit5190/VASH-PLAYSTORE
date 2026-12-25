package com.max.assistant

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.hypot

/**
 * Full-screen opaque black privacy overlay covering status + navigation bars.
 * Prefers TYPE_ACCESSIBILITY_OVERLAY via MJAccessibilityService.instance;
 * falls back to TYPE_APPLICATION_OVERLAY if overlay permission is granted.
 *
 * - Blocks all touches while black.
 * - Snappy fade-in (220ms) and fast fade-out (140ms) when looking back.
 * - Deliberate triple-tap (3 single-finger taps within 650ms inside 140dp radius)
 *   pauses the shield for 1 minute; accidental 1-2 taps show a subtle hint pill.
 */
class PrivacyShieldOverlay(
    private val context: Context,
    private val onTripleTapDismiss: () -> Unit
) {
    companion object {
        private const val TAG = "PrivacyShieldOverlay"
        private const val FADE_IN_MS = 220L
        private const val FADE_OUT_MS = 140L
        private const val TRIPLE_TAP_WINDOW_MS = 650L
        private const val MIN_TAP_GAP_MS = 70L
        private const val MAX_TAP_DISTANCE_DP = 140f
        private const val HINT_VISIBLE_MS = 1800L
        private val FadeInEasing = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        private val FadeOutEasing = PathInterpolator(0.25f, 0.1f, 0.25f, 1f)
    }

    private data class TapPoint(val x: Float, val y: Float, val timeMs: Long)

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeWindowManager: WindowManager? = null
    private var overlayView: FrameLayout? = null
    private var hintView: TextView? = null
    private var isShowing = false
    private var isRemoving = false

    private val tapHistory = ArrayDeque<TapPoint>()
    private val hideHintRunnable = Runnable {
        hintView?.animate()?.cancel()
        hintView?.animate()?.alpha(0f)?.setDuration(250L)?.start()
    }

    fun show() {
        mainHandler.post {
            if (isShowing && !isRemoving) return@post

            val existing = overlayView
            if (existing != null && isRemoving) {
                isRemoving = false
                isShowing = true
                existing.animate().cancel()
                existing.animate()
                    .alpha(1f)
                    .setDuration(FADE_IN_MS)
                    .setInterpolator(FadeInEasing)
                    .start()
                return@post
            }

            val a11y = MJAccessibilityService.instance
            val canAppOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

            if (a11y != null && tryAddOverlay(a11y, useA11yType = true)) {
                return@post
            }
            if (canAppOverlay && tryAddOverlay(context, useA11yType = false)) {
                return@post
            }
            Log.w(TAG, "Neither Accessibility nor Overlay permission available; cannot show shield")
        }
    }

    private fun tryAddOverlay(hostContext: Context, useA11yType: Boolean): Boolean {
        val wm = hostContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        val windowType = if (useA11yType) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
        }

        val maxTapDistPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            MAX_TAP_DISTANCE_DP,
            hostContext.resources.displayMetrics
        )

        val hint = TextView(hostContext).apply {
            text = "Privacy Shield Active • Triple-tap to pause 1 min"
            setTextColor(Color.argb(190, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            alpha = 0f
            val hPad = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                16f,
                hostContext.resources.displayMetrics
            ).toInt()
            val vPad = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                9f,
                hostContext.resources.displayMetrics
            ).toInt()
            setPadding(hPad, vPad, hPad, vPad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    20f,
                    hostContext.resources.displayMetrics
                )
                setColor(Color.argb(140, 24, 24, 28))
                setStroke(1, Color.argb(55, 255, 255, 255))
            }
        }

        val container = FrameLayout(hostContext).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            isClickable = true
            isFocusable = false
            addView(
                hint,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    handleSingleTap(event.rawX, event.rawY, maxTapDistPx)
                }
                true // Consume all touches while shield is active
            }
        }

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            flags,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        return try {
            wm.addView(container, params)
            activeWindowManager = wm
            overlayView = container
            hintView = hint
            isShowing = true
            isRemoving = false
            tapHistory.clear()
            container.animate()
                .alpha(1f)
                .setDuration(FADE_IN_MS)
                .setInterpolator(FadeInEasing)
                .start()
            Log.d(TAG, "Privacy shield overlay SHOWN (type=${if (useA11yType) "ACCESSIBILITY" else "APP_OVERLAY"})")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add privacy overlay (a11y=$useA11yType): ${e.message}")
            false
        }
    }

    private fun handleSingleTap(x: Float, y: Float, maxTapDistPx: Float) {
        val now = SystemClock.elapsedRealtime()
        val last = tapHistory.lastOrNull()
        if (last != null && now - last.timeMs < MIN_TAP_GAP_MS) {
            return // ignore bounce
        }

        // Remove expired taps
        while (tapHistory.isNotEmpty() && now - tapHistory.first().timeMs > TRIPLE_TAP_WINDOW_MS) {
            tapHistory.removeFirst()
        }

        // If new tap is far away from previous tap, start fresh so stray taps don't sum up
        if (last != null && hypot(x - last.x, y - last.y) > maxTapDistPx) {
            tapHistory.clear()
        }

        tapHistory.addLast(TapPoint(x, y, now))
        if (tapHistory.size >= 3) {
            tapHistory.clear()
            mainHandler.removeCallbacks(hideHintRunnable)
            Log.d(TAG, "Deliberate triple tap detected -> dismissing shield & pausing 1 min")
            hideImmediate()
            onTripleTapDismiss()
        } else {
            showHintBriefly()
        }
    }

    private fun showHintBriefly() {
        val hint = hintView ?: return
        mainHandler.removeCallbacks(hideHintRunnable)
        hint.animate().cancel()
        hint.animate().alpha(1f).setDuration(140L).start()
        mainHandler.postDelayed(hideHintRunnable, HINT_VISIBLE_MS)
    }

    fun hide() {
        mainHandler.post {
            val view = overlayView ?: return@post
            if (!isShowing || isRemoving) return@post
            isRemoving = true
            isShowing = false
            tapHistory.clear()
            mainHandler.removeCallbacks(hideHintRunnable)
            view.animate().cancel()
            view.animate()
                .alpha(0f)
                .setDuration(FADE_OUT_MS)
                .setInterpolator(FadeOutEasing)
                .withEndAction {
                    if (isRemoving && overlayView === view) {
                        removeViewSafely(view)
                    }
                }
                .start()
        }
    }

    fun hideImmediate() {
        mainHandler.post {
            val view = overlayView ?: return@post
            view.animate().cancel()
            mainHandler.removeCallbacks(hideHintRunnable)
            isShowing = false
            isRemoving = false
            removeViewSafely(view)
        }
    }

    private fun removeViewSafely(view: View) {
        try {
            activeWindowManager?.removeViewImmediate(view)
        } catch (_: Exception) {
            try {
                activeWindowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        if (overlayView === view) {
            overlayView = null
            hintView = null
            activeWindowManager = null
        }
        tapHistory.clear()
        Log.d(TAG, "Privacy shield overlay REMOVED")
    }
}
