package com.max.assistant

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator

/**
 * Full-screen opaque black privacy overlay covering status + navigation bars.
 * Prefers TYPE_ACCESSIBILITY_OVERLAY via MJAccessibilityService.instance;
 * falls back to TYPE_APPLICATION_OVERLAY if overlay permission is granted.
 *
 * - Blocks all touches while black.
 * - 150ms fade-in, 100ms fade-out.
 * - Triple tap immediately dismisses and invokes onTripleTapDismiss().
 */
class PrivacyShieldOverlay(
    private val context: Context,
    private val onTripleTapDismiss: () -> Unit
) {
    companion object {
        private const val TAG = "PrivacyShieldOverlay"
        private const val FADE_IN_MS = 320L
        private const val FADE_OUT_MS = 260L
        private const val TRIPLE_TAP_WINDOW_MS = 450L
        private const val MIN_TAP_GAP_MS = 60L
        private val FadeInEasing = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        private val FadeOutEasing = PathInterpolator(0.25f, 0.1f, 0.25f, 1f)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeWindowManager: WindowManager? = null
    private var overlayView: View? = null
    private var isShowing = false
    private var isRemoving = false

    // Triple tap tracker
    private val tapTimestamps = ArrayDeque<Long>()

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
                    .withLayer()
                    .start()
                return@post
            }

            val a11y = MJAccessibilityService.instance
            val useA11y = a11y != null
            if (!useA11y && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                Log.w(TAG, "Neither Accessibility nor Overlay permission available; cannot show shield")
                return@post
            }

            val wm = (if (useA11y) {
                a11y?.getSystemService(Context.WINDOW_SERVICE)
            } else {
                context.getSystemService(Context.WINDOW_SERVICE)
            }) as? WindowManager ?: return@post

            val windowType = if (useA11y) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
            }

            val view = View(if (useA11y) a11y!! else context).apply {
                setBackgroundColor(Color.BLACK)
                alpha = 0f
                isClickable = true
                isFocusable = false
                setOnTouchListener { _, event ->
                    if (event.action == MotionEvent.ACTION_DOWN) {
                        val now = SystemClock.elapsedRealtime()
                        val lastTap = tapTimestamps.lastOrNull()
                        // Ignore accidental bounce/multi-touch firing inside 60ms
                        if (lastTap == null || now - lastTap >= MIN_TAP_GAP_MS) {
                            while (tapTimestamps.isNotEmpty() && now - tapTimestamps.first() > TRIPLE_TAP_WINDOW_MS) {
                                tapTimestamps.removeFirst()
                            }
                            tapTimestamps.addLast(now)
                            if (tapTimestamps.size >= 3) {
                                tapTimestamps.clear()
                                Log.d(TAG, "Triple tap detected -> dismissing shield & pausing 1 min")
                                hideImmediate()
                                onTripleTapDismiss()
                            }
                        }
                    }
                    true // consume all touches while shield is active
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

            try {
                wm.addView(view, params)
                activeWindowManager = wm
                overlayView = view
                isShowing = true
                isRemoving = false
                view.animate()
                    .alpha(1f)
                    .setDuration(FADE_IN_MS)
                    .setInterpolator(FadeInEasing)
                    .withLayer()
                    .start()
                Log.d(TAG, "Privacy shield overlay SHOWN (type=${if (useA11y) "ACCESSIBILITY" else "APP_OVERLAY"})")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to add privacy overlay: ${e.message}", e)
                overlayView = null
                activeWindowManager = null
                isShowing = false
            }
        }
    }

    fun hide() {
        mainHandler.post {
            val view = overlayView ?: return@post
            if (!isShowing || isRemoving) return@post
            isRemoving = true
            isShowing = false
            view.animate().cancel()
            view.animate()
                .alpha(0f)
                .setDuration(FADE_OUT_MS)
                .setInterpolator(FadeOutEasing)
                .withLayer()
                .withEndAction {
                    if (isRemoving) {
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
            activeWindowManager = null
        }
        tapTimestamps.clear()
        Log.d(TAG, "Privacy shield overlay REMOVED")
    }
}
