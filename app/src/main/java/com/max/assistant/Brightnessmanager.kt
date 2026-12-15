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

        // Pehle manual mode karo
        Settings.System.putInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )

        // 0–255 range mein convert karo
        val value = (percent.coerceIn(1, 100) * 255 / 100)
        Settings.System.putInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,
            value
        )
        Log.d(TAG, "💡 Brightness set to $percent% → $value")
        return "Brightness $percent percent kar diya Boss!"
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