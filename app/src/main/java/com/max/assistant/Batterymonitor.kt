package com.max.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log

/**
 * ═══════════════════════════════════════════════════════════════════════
 * BATTERY MONITOR - DUAL ALERTS (20% & 100%)
 * ═══════════════════════════════════════════════════════════════════════
 *
 * ✅ Monitors battery level continuously
 * ✅ Alerts when battery reaches 100% (while charging)
 * ✅ Alerts when battery drops to 20% (while NOT charging)
 *
 * 100%: "Boss, 100% ho gaya! Charger se nikal do!"
 * 20%:  "Boss, sirf 20% reh gaya! Charging laga do!"
 */
class BatteryMonitor(private val context: Context) : BroadcastReceiver() {

    companion object {
        private const val TAG = "BatteryMonitor"

        @Volatile
        private var instance: BatteryMonitor? = null

        fun getInstance(context: Context): BatteryMonitor {
            return instance ?: synchronized(this) {
                instance ?: BatteryMonitor(context).also { instance = it }
            }
        }
    }

    private var isRegistered = false
    private var has100AlertFired = false
    private var has20AlertFired = false
    private var lastBatteryLevel = -1

    /**
     * Start monitoring battery
     */
    fun startMonitoring() {
        if (isRegistered) {
            Log.d(TAG, "⚠️ Already monitoring")
            return
        }

        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
            }

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(this, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(this, filter)
            }
            isRegistered = true

            Log.d(TAG, "✅ Battery monitoring started")

        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to start monitoring: ${e.message}")
        }
    }

    /**
     * Stop monitoring battery
     */
    fun stopMonitoring() {
        if (!isRegistered) return

        try {
            context.unregisterReceiver(this)
            isRegistered = false

            Log.d(TAG, "✅ Battery monitoring stopped")

        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to stop monitoring: ${e.message}")
        }
    }

    /**
     * Receive battery updates
     */
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return

        try {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)

            if (level < 0 || scale < 0) return

            val batteryPct = (level * 100 / scale.toFloat()).toInt()
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL

            // Log battery changes
            if (batteryPct != lastBatteryLevel) {
                Log.d(TAG, "🔋 Battery: $batteryPct% (${if (isCharging) "Charging" else "Not charging"})")
                lastBatteryLevel = batteryPct
            }

            // Check for 100% alert
            if (batteryPct == 100 && isCharging && !has100AlertFired) {
                Log.d(TAG, "🎉 Battery reached 100%!")
                alert100Percent()
                has100AlertFired = true
            }

            // Check for 20% low battery alert
            if (batteryPct == 20 && !isCharging && !has20AlertFired) {
                Log.d(TAG, "⚠️ Battery at 20%!")
                alert20Percent()
                has20AlertFired = true
            }

            // Reset 100% alert when unplugged or drops below 100%
            if (batteryPct < 100 || !isCharging) {
                has100AlertFired = false
            }

            // Reset 20% alert when charging or rises above 20%
            if (batteryPct > 20 || isCharging) {
                has20AlertFired = false
            }

        } catch (e: Exception) {
            Log.e(TAG, "❌ Error processing battery update: ${e.message}")
        }
    }

    /**
     * Alert user when battery reaches 100%
     */
    private fun alert100Percent() {
        Log.d(TAG, "🔔 Sending 100% alert to MAX")

        // Send to WakeWordService to speak
        WakeWordService.activeInstance?.injectReminderMessage(
            "Boss, battery 100 percent ho gaya! Charger se nikal do!"
        )
    }

    /**
     * Alert user when battery drops to 20%
     */
    private fun alert20Percent() {
        Log.d(TAG, "🔔 Sending 20% low battery alert to MAX")

        // Send to WakeWordService to speak
        WakeWordService.activeInstance?.injectReminderMessage(
            "Boss, battery sirf 20 percent reh gaya hai! Charging laga do!"
        )
    }

    /**
     * Get current battery level
     */
    fun getCurrentBatteryLevel(): Int {
        val batteryStatus = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1

        return if (level >= 0 && scale > 0) {
            (level * 100 / scale.toFloat()).toInt()
        } else {
            -1
        }
    }

    /**
     * Check if currently charging
     */
    fun isCharging(): Boolean {
        val batteryStatus = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1

        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
    }
}