package com.max.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log

object BrightnessManager {

    private const val TAG = "BrightnessManager"

    // ── Permission check ───────────────────────────────────────────────
    fun hasPermission(context: Context): Boolean =
        Settings.System.canWrite(context)

    // ── AUTO brightness ON ─────────────────────────────────────────────
    fun setAutoMode(context: Context): String {
        if (!hasPermission(context)) return permissionMessage(context)
        Settings.System.putInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        )
        Log.d(TAG, "☀️ Auto brightness on")
        return "Auto brightness on kar diya Boss!"
    }

    // ── MANUAL mode + set level ────────────────────────────────────────
    fun setBrightness(context: Context, percent: Int): String {
        if (!hasPermission(context)) return permissionMessage(context)

        // Force MANUAL mode first so system never stays on Auto brightness
        val resolver = context.contentResolver
        Settings.System.putInt(
            resolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )

        // Official Android 0–255 brightness key only (avoids vendor reset bugs from hidden keys)
        val clampedPercent = percent.coerceIn(1, 100)
        val value = (clampedPercent * 255 / 100).coerceIn(1, 255)
        Settings.System.putInt(
            resolver,
            Settings.System.SCREEN_BRIGHTNESS,
            value
        )

        // Notify official system observers so brightness bar updates
        try {
            resolver.notifyChange(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE), null)
            resolver.notifyChange(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), null)
        } catch (_: Exception) {}

        // Ensure current Activity window isn't holding a stale local screenBrightness override
        try {
            MainActivity.activeInstance?.let { act ->
                act.runOnUiThread {
                    val lp = act.window.attributes
                    if (lp.screenBrightness != android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                        lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                        act.window.attributes = lp
                    }
                }
            }
        } catch (_: Exception) {}

        Log.d(TAG, "💡 Brightness set to $clampedPercent% → $value (MANUAL mode)")
        return "Brightness $clampedPercent percent kar diya Boss!"
    }

    // ── UP (step = 15%) ────────────────────────────────────────────────
    fun brightnessUp(context: Context): String {
        if (!hasPermission(context)) return permissionMessage(context)
        val current = getCurrentPercent(context)
        val newVal = minOf(current + 15, 100)
        return setBrightness(context, newVal)
    }

    // ── DOWN (step = 15%) ──────────────────────────────────────────────
    fun brightnessDown(context: Context): String {
        if (!hasPermission(context)) return permissionMessage(context)
        val current = getCurrentPercent(context)
        val newVal = maxOf(current - 15, 5)  // 5% se kam nahi
        return setBrightness(context, newVal)
    }

    // ── MAX ────────────────────────────────────────────────────────────
    fun setMaxBrightness(context: Context): String {
        return setBrightness(context, 100)
    }

    // ── MIN ────────────────────────────────────────────────────────────
    fun setMinBrightness(context: Context): String {
        return setBrightness(context, 5)
    }

    // ── GET CURRENT ────────────────────────────────────────────────────
    fun getCurrentPercent(context: Context): Int {
        return try {
            val raw = Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS
            )
            (raw * 100 / 255).coerceIn(0, 100)
        } catch (e: Exception) {
            50
        }
    }

    fun getBrightnessStatus(context: Context): String {
        val percent = getCurrentPercent(context)
        val isAuto = try {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE
            ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } catch (e: Exception) { false }

        return if (isAuto) "Auto brightness on hai Boss!"
        else "Screen brightness abhi $percent percent hai Boss."
    }

    // ── Permission request ─────────────────────────────────────────────
    private fun permissionMessage(context: Context): String {
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Boss, ek baar permission do — settings khol diya!"
    }
}