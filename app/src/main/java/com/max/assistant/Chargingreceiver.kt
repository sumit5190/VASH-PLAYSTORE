package com.max.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class ChargingReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ChargingReceiver"

        // WakeWordService set karega yeh callbacks
        var onChargerConnected: (() -> Unit)? = null
        var onChargerDisconnected: (() -> Unit)? = null
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_POWER_CONNECTED -> {
                Log.d(TAG, "🔌 Charger connected")
                onChargerConnected?.invoke()
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                Log.d(TAG, "🔋 Charger disconnected")
                onChargerDisconnected?.invoke()
            }
        }
    }
}