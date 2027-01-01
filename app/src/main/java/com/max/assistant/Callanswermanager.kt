package com.max.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object CallAnswerManager {

    private const val TAG = "CallAnswerManager"

    @Volatile
    var pendingSpeakerOnAnswer: Boolean = false

    // ══════════════════════════════════════════════════════
    // SPEAKERPHONE CONTROLS
    // ══════════════════════════════════════════════════════

    fun enableSpeakerphone(context: Context, durationMs: Long = 8000L): Boolean {
        Log.d(TAG, "📢 Enabling speakerphone (duration=${durationMs}ms)...")
        var success = false
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = true

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val speakerDevice = am.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speakerDevice != null) {
                        val setOk = am.setCommunicationDevice(speakerDevice)
                        Log.d(TAG, "📢 setCommunicationDevice(SPEAKER) result: $setOk")
                    }
                }
                success = true
                Log.d(TAG, "✅ Speakerphone turned ON via AudioManager")
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ enableSpeakerphone AudioManager error: ${e.message}")
        }

        // Also launch single controlled enforcer in accessibility service
        try {
            MJAccessibilityService.instance?.startSpeakerphoneEnforcer(durationMs = durationMs)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Accessibility startSpeakerphoneEnforcer error: ${e.message}")
        }

        // For outgoing calls across OEM dialers (Samsung, Vivo, Oppo, Realme, OnePlus, Xiaomi, etc.),
        // AudioManager.mode switches to IN_CALL after the dialer initializes — retry cleanly until active.
        CoroutineScope(Dispatchers.IO).launch {
            var sawActiveCall = false
            listOf(500L, 1200L, 2500L, 4000L, 6000L, 8000L, 10000L).forEach { waitTime ->
                delay(waitTime)
                try {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@forEach
                    val inCall = am.mode == AudioManager.MODE_IN_CALL ||
                        am.mode == AudioManager.MODE_IN_COMMUNICATION ||
                        am.mode == AudioManager.MODE_RINGTONE
                    if (inCall) sawActiveCall = true
                    if (sawActiveCall && !inCall && waitTime >= 2500L) return@launch

                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = true
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val speakerDevice = am.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        }
                        if (speakerDevice != null) {
                            am.setCommunicationDevice(speakerDevice)
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        return success
    }

    fun disableSpeakerphone(context: Context): Boolean {
        Log.d(TAG, "🔇 Disabling speakerphone...")
        try {
            MJAccessibilityService.instance?.stopSpeakerphoneEnforcer()
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            }
            Log.d(TAG, "✅ Speakerphone turned OFF")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "❌ disableSpeakerphone error: ${e.message}")
            return false
        }
    }

    fun isWhatsAppCallIncoming(): Boolean {
        if (MJNotificationListener.activeWhatsAppCallNotification != null) return true
        val topPkg = MJAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString() ?: ""
        return topPkg == "com.whatsapp" || topPkg == "com.whatsapp.w4b"
    }

    fun isNormalCallRinging(context: Context): Boolean {
        // When a WhatsApp call notification is actively ringing, only treat as a normal call
        // if TelephonyManager explicitly reports CALL_STATE_RINGING (prevents stale OFFHOOK from blocking WhatsApp).
        val realTelephonyRinging = try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.callState == TelephonyManager.CALL_STATE_RINGING
        } catch (_: Exception) { false }
        if (MJNotificationListener.activeWhatsAppCallNotification != null) {
            return realTelephonyRinging
        }
        if (realTelephonyRinging) return true
        if (CallReceiver.isRingingOrOffhook() || CallReceiver.pendingCallNumber != null) return true
        if (MJNotificationListener.activePhoneCallNotification != null) return true
        return false
    }

    // ══════════════════════════════════════════════════════
    // CALL ACCEPT
    // ══════════════════════════════════════════════════════

    fun acceptCall(context: Context, enableSpeaker: Boolean = true): Boolean {
        Log.d(TAG, "📞 Accepting call (enableSpeaker=$enableSpeaker)...")
        var accepted = false

        val isWhatsApp = isWhatsAppCallIncoming()
        val isNormal = isNormalCallRinging(context)
        Log.d(TAG, "📞 Incoming call routing: isWhatsApp=$isWhatsApp, isNormal=$isNormal")

        if (isWhatsApp && !isNormal) {
            // ── WHATSAPP CALL ACCEPT ──
            if (MJNotificationListener.answerWhatsAppCall()) {
                Log.d(TAG, "✅ WhatsApp call accepted via Notification Action")
                accepted = true
            } else if (MJAccessibilityService.instance?.answerWhatsAppCall() == true) {
                Log.d(TAG, "✅ WhatsApp call accepted via Accessibility")
                accepted = true
            }
        } else {
            // ── REGULAR TELEPHONY CALL ACCEPT (Priority) ──

            // 1. Android 8.0+ TelecomManager (Official system API)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED
            ) {
                try {
                    val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                    tm?.acceptRingingCall()
                    Log.d(TAG, "✅ Regular call accepted via TelecomManager.acceptRingingCall()")
                    accepted = true
                } catch (e: SecurityException) {
                    Log.e(TAG, "❌ TelecomManager accept SecurityException: ${e.message}")
                } catch (e: Exception) {
                    Log.e(TAG, "❌ TelecomManager accept failed: ${e.message}")
                }
            }

            // 2. Regular call Notification Action
            if (!accepted && MJNotificationListener.answerRegularCall()) {
                Log.d(TAG, "✅ Regular call accepted via Notification Action")
                accepted = true
            }

            // 3. Accessibility Service UI Click / Puck Swipe on dialer window
            if (!accepted && MJAccessibilityService.instance?.answerPhoneCall() == true) {
                Log.d(TAG, "✅ Regular call accepted via Accessibility Service")
                accepted = true
            }

            // 4. Universal Hardware Key Fallback (Simulate Headset Hook button)
            if (!accepted) {
                try {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    if (am != null) {
                        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HEADSETHOOK)
                        val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HEADSETHOOK)
                        am.dispatchMediaKeyEvent(down)
                        am.dispatchMediaKeyEvent(up)
                        Log.d(TAG, "✅ Regular call accepted via KEYCODE_HEADSETHOOK event")
                        accepted = true
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Headset hook accept failed: ${e.message}")
                }
            }

            // 5. Fallback: Check if WhatsApp call is waiting
            if (!accepted && MJNotificationListener.activeWhatsAppCallNotification != null) {
                if (MJNotificationListener.answerWhatsAppCall()) {
                    Log.d(TAG, "✅ WhatsApp call accepted via Notification Action fallback")
                    accepted = true
                } else if (MJAccessibilityService.instance?.answerWhatsAppCall() == true) {
                    Log.d(TAG, "✅ WhatsApp call accepted via Accessibility fallback")
                    accepted = true
                }
            }
        }

        // 6. Always activate Speakerphone reliably on call receive (triggered both on accept
        //    and confirmed on real CALL_STATE_OFFHOOK transition in WakeWordService).
        if (accepted && enableSpeaker) {
            pendingSpeakerOnAnswer = true
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                delay(700)
                if (pendingSpeakerOnAnswer) {
                    enableSpeakerphone(appCtx, durationMs = 12_000L)
                }
            }
        }

        return accepted
    }

    // ══════════════════════════════════════════════════════
    // CALL REJECT / END
    // ══════════════════════════════════════════════════════

    @SuppressLint("SoonBlockedPrivateApi", "DiscouragedPrivateApi")
    fun rejectCall(context: Context): Boolean {
        Log.d(TAG, "📵 Rejecting call...")
        var rejected = false

        val isWhatsApp = isWhatsAppCallIncoming()
        val isNormal = isNormalCallRinging(context)
        Log.d(TAG, "📵 Incoming call reject routing: isWhatsApp=$isWhatsApp, isNormal=$isNormal")

        if (isWhatsApp && !isNormal) {
            // ── WHATSAPP CALL REJECT ──
            if (MJNotificationListener.declineWhatsAppCall()) {
                Log.d(TAG, "✅ WhatsApp call rejected via Notification Action")
                return true
            }
            if (MJAccessibilityService.instance?.rejectWhatsAppCall() == true) {
                Log.d(TAG, "✅ WhatsApp call rejected via Accessibility")
                return true
            }
        } else {
            // ── REGULAR TELEPHONY CALL REJECT (Priority) ──

            // 1. Android 9.0+ TelecomManager.endCall()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED
            ) {
                try {
                    val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                    val result = tm?.endCall() ?: false
                    Log.d(TAG, "✅ Regular call rejected via TelecomManager: $result")
                    if (result) rejected = true
                } catch (e: SecurityException) {
                    Log.e(TAG, "❌ TelecomManager endCall SecurityException: ${e.message}")
                } catch (e: Exception) {
                    Log.e(TAG, "❌ TelecomManager endCall failed: ${e.message}")
                }
            }

            // 2. Regular call Notification Action
            if (!rejected && MJNotificationListener.declineRegularCall()) {
                Log.d(TAG, "✅ Regular call declined via Notification Action")
                rejected = true
            }

            // 3. ITelephony reflection fallback (Android < P only)
            if (!rejected && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                try {
                    val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                    if (tm != null) {
                        val getITelephony = tm.javaClass.getDeclaredMethod("getITelephony")
                        getITelephony.isAccessible = true
                        val iTelephony = getITelephony.invoke(tm)
                        val endCallMethod = iTelephony.javaClass.getDeclaredMethod("endCall")
                        endCallMethod.isAccessible = true
                        endCallMethod.invoke(iTelephony)
                        Log.d(TAG, "✅ Regular call rejected via ITelephony reflection")
                        rejected = true
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "❌ ITelephony reflection reject failed: ${e.message}")
                }
            }

            // 4. Accessibility Service UI Click / Swipe on dialer UI
            if (!rejected && MJAccessibilityService.instance?.rejectPhoneCall() == true) {
                Log.d(TAG, "✅ Regular call rejected via Accessibility Service")
                rejected = true
            }

            // 5. Universal Hardware Key Fallback (KEYCODE_ENDCALL and KEYCODE_HEADSETHOOK)
            if (!rejected) {
                try {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    if (am != null) {
                        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENDCALL)
                        val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENDCALL)
                        am.dispatchMediaKeyEvent(down)
                        am.dispatchMediaKeyEvent(up)
                        Log.d(TAG, "✅ Regular call rejected via KEYCODE_ENDCALL")
                        rejected = true
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "❌ EndCall key event failed: ${e.message}")
                }
            }

            // 6. Fallback: Check if WhatsApp call is waiting to decline
            if (!rejected && MJNotificationListener.activeWhatsAppCallNotification != null) {
                if (MJNotificationListener.declineWhatsAppCall()) {
                    Log.d(TAG, "✅ WhatsApp call rejected via Notification Action fallback")
                    return true
                }
                if (MJAccessibilityService.instance?.rejectWhatsAppCall() == true) {
                    Log.d(TAG, "✅ WhatsApp call rejected via Accessibility fallback")
                    return true
                }
            }
        }

        return rejected
    }

    fun isCallRinging(context: Context): Boolean {
        if (MJNotificationListener.activeWhatsAppCallNotification != null) return true
        if (CallReceiver.isRingingOrOffhook() || CallReceiver.pendingCallNumber != null) return true
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            tm.callState == TelephonyManager.CALL_STATE_RINGING
        } catch (e: Exception) { false }
    }

    fun isCallActive(context: Context): Boolean {
        if (MJNotificationListener.activeWhatsAppCallNotification != null) return true
        if (CallReceiver.isRingingOrOffhook() || CallReceiver.pendingCallNumber != null) return true
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.callState != null && tm.callState != TelephonyManager.CALL_STATE_IDLE
        } catch (e: Exception) { false }
    }

    fun isCallOffhook(context: Context): Boolean {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.callState == TelephonyManager.CALL_STATE_OFFHOOK
        } catch (e: Exception) { false }
    }
}
