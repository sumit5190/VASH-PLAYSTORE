package com.max.assistant

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/**
 * ═══════════════════════════════════════════════════════════════════════
 * COUNTDOWN OVERLAY - SIMPLE & CLEAN
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Shows visual countdown on screen:
 * 5... 4... 3... 2... 1... ✓
 */
object CountdownOverlay {

    private var overlayView: TextView? = null
    private var windowManager: WindowManager? = null

    /**
     * Show countdown overlay
     *
     * @param context Context
     * @param seconds Countdown duration
     * @param onComplete Callback when countdown finishes
     */
    fun show(
        context: Context,
        seconds: Int,
        onComplete: () -> Unit
    ) {
        // Remove any existing overlay
        hide(context)

        // Create overlay TextView
        val textView = TextView(context).apply {
            textSize = 120f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setShadowLayer(10f, 0f, 0f, Color.BLACK)
        }

        // Setup window manager
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        // Add overlay to screen
        wm.addView(textView, params)

        overlayView = textView
        windowManager = wm

        // Start countdown
        startCountdown(context, textView, seconds, onComplete)
    }

    /**
     * Hide countdown overlay
     */
    fun hide(context: Context) {
        try {
            overlayView?.let { view ->
                windowManager?.removeView(view)
            }
        } catch (e: Exception) {
            // Ignore
        }

        overlayView = null
        windowManager = null
    }

    /**
     * Start countdown animation
     */
    private fun startCountdown(
        context: Context,
        textView: TextView,
        seconds: Int,
        onComplete: () -> Unit
    ) {
        val handler = Handler(Looper.getMainLooper())

        var remaining = seconds

        val runnable = object : Runnable {
            override fun run() {
                if (remaining > 0) {
                    // Show number
                    textView.text = "$remaining"
                    textView.alpha = 1f

                    // Fade out animation
                    textView.animate()
                        .alpha(0.3f)
                        .setDuration(800)
                        .start()

                    remaining--
                    handler.postDelayed(this, 1000)

                } else {
                    // Show checkmark
                    textView.text = "✓"
                    textView.alpha = 1f

                    // Remove overlay after 300ms
                    handler.postDelayed({
                        hide(context)
                        onComplete()
                    }, 300)
                }
            }
        }

        handler.post(runnable)
    }
}