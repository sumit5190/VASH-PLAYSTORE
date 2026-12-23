package com.max.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log

/**
 * ═══════════════════════════════════════════════════════════════════════
 * HELP MAX SMS RECEIVER
 * ═══════════════════════════════════════════════════════════════════════
 *
 * Listens for SMS_RECEIVED system broadcasts.
 * When an incoming SMS contains strictly "help max", it triggers [HelpMaxEmergencyManager].
 */
class HelpMaxSmsReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "HelpMaxSmsReceiver"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        try {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            if (messages.isNullOrEmpty()) return

            // Group multi-part SMS parts by originating address
            val messagesBySender = mutableMapOf<String, StringBuilder>()

            for (sms in messages) {
                val sender = sms.displayOriginatingAddress ?: sms.originatingAddress ?: continue
                val body = sms.displayMessageBody ?: sms.messageBody ?: ""

                val sb = messagesBySender.getOrPut(sender) { StringBuilder() }
                sb.append(body)
            }

            for ((sender, bodyBuilder) in messagesBySender) {
                val fullBody = bodyBuilder.toString()
                if (HelpMaxEmergencyManager.isHelpMaxCommand(context, fullBody)) {
                    Log.i(TAG, "🚨 [SMS_RECEIVED] Emergency trigger detected from: $sender")
                    val pendingResult = goAsync()
                    var finished = false
                    val finishOnce = {
                        if (!finished) {
                            finished = true
                            try { pendingResult.finish() } catch (_: Exception) {}
                        }
                    }
                    val started = HelpMaxEmergencyManager.processIncomingMessage(
                        context = context.applicationContext,
                        senderNumber = sender,
                        messageBody = fullBody,
                        onComplete = finishOnce
                    )
                    if (!started) {
                        finishOnce()
                    }
                    break
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in SMS_RECEIVED onReceive: ${e.message}", e)
        }
    }
}
