package com.max.assistant

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log

/**
 * VolumeManager — Android 5 (API 21) se Android 16 (API 36) tak ke liye
 *
 * ROOT CAUSE FIX (Gemini Live / voice session issue):
 *  • adjustVolume() use kiya (not adjustStreamVolume) — Android khud sahi
 *    active stream choose karta hai (STREAM_VOICE_CALL, STREAM_MUSIC, etc.)
 *  • setMaxVolume / setVolume mein ALL relevant streams set hote hain
 *  • Active stream detection: STREAM_MUSIC + STREAM_VOICE_CALL dono cover
 *
 * Other fixes:
 *  • ADJUST_MUTE / ADJUST_UNMUTE (API 23+) — actual system mute
 *  • isStreamMute() (API 23+) — accurate mute status
 *  • SecurityException explicitly catch har jagah
 *  • safeUiFlag() — background context se FLAG_SHOW_UI crash fix
 *  • DND check consolidated in setRingerSafe
 */
object VolumeManager {

    private const val TAG = "VolumeManager"

    // Ye streams set honge jab max/percent call ho
    // STREAM_VOICE_CALL zaroori hai Gemini Live / call sessions ke liye
    private val ALL_CONTROLLABLE_STREAMS = listOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_VOICE_CALL,
        AudioManager.STREAM_RING,
        AudioManager.STREAM_NOTIFICATION
    )

    private fun am(context: Context) =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    // ════════════════════════════════════════════════════════════════
    // DND ACCESS
    // ════════════════════════════════════════════════════════════════

    fun hasDndAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.isNotificationPolicyAccessGranted
        } else true
    }

    fun requestDndAccess(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "DND settings nahi khul saki: ${e.message}")
            }
        }
    }

    // ════════════════════════════════════════════════════════════════
    // VOLUME UP
    // KEY FIX: adjustVolume() use karo — Android automatically active
    // stream detect karta hai (media, call, ring jo bhi chal raha ho)
    // ════════════════════════════════════════════════════════════════

    fun volumeUp(context: Context, steps: Int = 2): String {
        val audio = am(context)
        val uiFlag = safeUiFlag(context)
        Log.d(TAG, "volumeUp(steps=$steps) | audio.mode=${audio.mode}")

        // adjustVolume = Android khud active stream choose karta hai
        repeat(steps) {
            try {
                audio.adjustVolume(AudioManager.ADJUST_RAISE, uiFlag)
            } catch (se: SecurityException) {
                Log.e(TAG, "SecurityException volumeUp: ${se.message}")
                fallbackAdjust(audio, AudioManager.ADJUST_RAISE, uiFlag)
                return@repeat
            } catch (e: Exception) {
                Log.w(TAG, "adjustVolume failed: ${e.message}")
                fallbackAdjust(audio, AudioManager.ADJUST_RAISE, uiFlag)
                return@repeat
            }
        }

        // Belt-and-suspenders: explicitly bhi raise karo
        ALL_CONTROLLABLE_STREAMS.forEach { stream ->
            try {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, 0)
            } catch (_: Exception) {}
        }

        val current = getActiveStreamPercent(context)
        Log.d(TAG, "Volume up -> $current%")
        return "Volume badha diya Boss! Abhi $current percent hai."
    }

    // ════════════════════════════════════════════════════════════════
    // VOLUME DOWN
    // ════════════════════════════════════════════════════════════════

    fun volumeDown(context: Context, steps: Int = 2): String {
        val audio = am(context)
        val uiFlag = safeUiFlag(context)
        Log.d(TAG, "volumeDown(steps=$steps) | audio.mode=${audio.mode}")

        repeat(steps) {
            try {
                audio.adjustVolume(AudioManager.ADJUST_LOWER, uiFlag)
            } catch (se: SecurityException) {
                Log.e(TAG, "SecurityException volumeDown: ${se.message}")
                fallbackAdjust(audio, AudioManager.ADJUST_LOWER, uiFlag)
                return@repeat
            } catch (e: Exception) {
                Log.w(TAG, "adjustVolume failed: ${e.message}")
                fallbackAdjust(audio, AudioManager.ADJUST_LOWER, uiFlag)
                return@repeat
            }
        }

        ALL_CONTROLLABLE_STREAMS.forEach { stream ->
            try {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, 0)
            } catch (_: Exception) {}
        }

        val current = getActiveStreamPercent(context)
        Log.d(TAG, "Volume down -> $current%")
        return "Volume kam kar diya Boss! Abhi $current percent hai."
    }

    // ════════════════════════════════════════════════════════════════
    // MAX VOLUME
    // KEY FIX: Sirf STREAM_MUSIC nahi — sabhi relevant streams max karo
    // Gemini Live session mein STREAM_VOICE_CALL active hota hai
    // ════════════════════════════════════════════════════════════════

    fun setMaxVolume(context: Context): String {
        val audio = am(context)
        val uiFlag = safeUiFlag(context)
        var anySuccess = false

        // Debug: audio mode log karo — session ke beech mode change hona common problem hai
        Log.d(TAG, "setMaxVolume called | audio.mode=${audio.mode} " +
                "(0=NORMAL, 1=RINGTONE, 2=IN_CALL, 3=IN_COMMUNICATION)")

        // STEP 1: Har relevant stream explicitly max karo (before/after log karo)
        ALL_CONTROLLABLE_STREAMS.forEach { stream ->
            try {
                val before = audio.getStreamVolume(stream)
                // Unmute karo agar muted hai (API 23+)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    if (audio.isStreamMute(stream)) {
                        audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                    }
                }
                val max = audio.getStreamMaxVolume(stream)
                audio.setStreamVolume(stream, max, if (stream == AudioManager.STREAM_MUSIC) uiFlag else 0)
                val after = audio.getStreamVolume(stream)
                Log.d(TAG, "Stream $stream: $before -> $after (max=$max)")
                anySuccess = true
            } catch (se: SecurityException) {
                Log.w(TAG, "SecurityException stream $stream: ${se.message}")
            } catch (e: Exception) {
                Log.w(TAG, "setMaxVolume stream $stream failed: ${e.message}")
            }
        }

        // STEP 2: adjustVolume(RAISE) bhi karo — ye active stream ko OS level pe raise karta hai
        // Gemini Live ka AudioTrack gain is se influence hota hai jab setStreamVolume miss kare
        try {
            repeat(20) { // 20 steps = kisi bhi max tak pahunch jaayega
                audio.adjustVolume(AudioManager.ADJUST_RAISE, 0)
            }
            Log.d(TAG, "adjustVolume RAISE x20 done")
        } catch (e: Exception) {
            Log.w(TAG, "adjustVolume raise failed: ${e.message}")
        }

        val finalPercent = getActiveStreamPercent(context)
        Log.d(TAG, "Final active stream percent: $finalPercent%")
        return if (anySuccess) "Full volume kar diya Boss! Abhi $finalPercent percent pe hai."
        else "Boss, volume max nahi ho saka — system ne block kiya."
    }

    // ════════════════════════════════════════════════════════════════
    // SET SPECIFIC PERCENT
    // KEY FIX: Sabhi active streams pe percent set karo
    // ════════════════════════════════════════════════════════════════

    fun setVolume(context: Context, percent: Int): String {
        val audio = am(context)
        val uiFlag = safeUiFlag(context)
        var anySuccess = false

        Log.d(TAG, "setVolume($percent%) called | audio.mode=${audio.mode}")

        // STEP 1: Sabhi streams pe target percent set karo
        ALL_CONTROLLABLE_STREAMS.forEach { stream ->
            try {
                val max = audio.getStreamMaxVolume(stream)
                val target = (percent.coerceIn(0, 100) * max / 100)
                val before = audio.getStreamVolume(stream)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && target > 0) {
                    if (audio.isStreamMute(stream)) {
                        audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                    }
                }

                audio.setStreamVolume(stream, target, if (stream == AudioManager.STREAM_MUSIC) uiFlag else 0)
                val after = audio.getStreamVolume(stream)
                Log.d(TAG, "Stream $stream: $before -> $after (target=$target/$max)")
                anySuccess = true
            } catch (se: SecurityException) {
                Log.w(TAG, "SecurityException stream $stream: ${se.message}")
            } catch (e: Exception) {
                Log.w(TAG, "setVolume stream $stream failed: ${e.message}")
            }
        }

        // STEP 2: adjustVolume se active stream ko bhi nudge karo
        // Current volume se target tak steps calculate karo
        val activeStream = getActiveStream(context)
        val curPercent = getCurrentPercent(context, activeStream)
        val diff = percent - curPercent
        if (diff != 0) {
            val direction = if (diff > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            val steps = Math.abs(diff) / 7 + 1 // approximate steps
            try {
                repeat(steps) { audio.adjustVolume(direction, 0) }
                Log.d(TAG, "adjustVolume $direction x$steps done (diff=$diff%)")
            } catch (e: Exception) {
                Log.w(TAG, "adjustVolume failed: ${e.message}")
            }
        }

        val finalPercent = getActiveStreamPercent(context)
        Log.d(TAG, "Final active stream percent: $finalPercent%")
        return if (anySuccess) "Volume $percent percent kar diya Boss! Abhi $finalPercent pe hai."
        else "Boss, volume set nahi ho saka — system ne block kiya."
    }

    // ════════════════════════════════════════════════════════════════
    // MUTE
    // API 23+: ADJUST_MUTE use karo — volume 0 actual mute nahi hai
    // Sabhi streams mute karo
    // ════════════════════════════════════════════════════════════════

    fun mute(context: Context): String {
        val audio = am(context)
        val uiFlag = safeUiFlag(context)

        ALL_CONTROLLABLE_STREAMS.forEach { stream ->
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                } else {
                    audio.setStreamVolume(stream, 0, 0)
                }
                Log.d(TAG, "Stream $stream muted")
            } catch (se: SecurityException) {
                Log.w(TAG, "SecurityException muting stream $stream: ${se.message}")
                // Fallback: volume 0
                try { audio.setStreamVolume(stream, 0, 0) } catch (_: Exception) {}
            } catch (e: Exception) {
                Log.w(TAG, "Mute stream $stream failed: ${e.message}")
            }
        }

        // Ringer bhi silent karo
        setRingerSafe(context, AudioManager.RINGER_MODE_SILENT)
        return "Phone mute kar diya Boss!"
    }

    // ════════════════════════════════════════════════════════════════
    // UNMUTE
    // API 23+: ADJUST_UNMUTE use karo
    // ════════════════════════════════════════════════════════════════

    fun unmute(context: Context): String {
        val audio = am(context)

        ALL_CONTROLLABLE_STREAMS.forEach { stream ->
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                }
                // Agar volume 0 tha (ya API < 23), 50% set karo
                val cur = audio.getStreamVolume(stream)
                if (cur == 0) {
                    val max = audio.getStreamMaxVolume(stream)
                    audio.setStreamVolume(stream, (max * 0.5).toInt().coerceAtLeast(1), 0)
                }
                Log.d(TAG, "Stream $stream unmuted")
            } catch (se: SecurityException) {
                Log.w(TAG, "SecurityException unmuting stream $stream: ${se.message}")
                try {
                    val max = audio.getStreamMaxVolume(stream)
                    audio.setStreamVolume(stream, (max * 0.5).toInt().coerceAtLeast(1), 0)
                } catch (_: Exception) {}
            } catch (e: Exception) {
                Log.w(TAG, "Unmute stream $stream failed: ${e.message}")
            }
        }

        setRingerSafe(context, AudioManager.RINGER_MODE_NORMAL)
        return "Phone unmute kar diya Boss!"
    }

    // ════════════════════════════════════════════════════════════════
    // SILENT / VIBRATE / NORMAL MODES
    // ════════════════════════════════════════════════════════════════

    fun setSilentMode(context: Context): String {
        if (!hasDndAccess(context)) {
            requestDndAccess(context)
            return "Boss, pehle DND permission do — Settings khol rahi hoon!"
        }
        return if (setRingerSafe(context, AudioManager.RINGER_MODE_SILENT))
            "Phone silent mode pe Boss!"
        else "Boss, silent mode set nahi ho saka."
    }

    fun setVibrateMode(context: Context): String {
        if (!hasDndAccess(context)) {
            requestDndAccess(context)
            return "Boss, pehle DND permission do — Settings khol rahi hoon!"
        }
        return if (setRingerSafe(context, AudioManager.RINGER_MODE_VIBRATE))
            "Vibrate mode on kar diya Boss!"
        else "Boss, vibrate mode set nahi ho saka."
    }

    fun setNormalMode(context: Context): String {
        if (!hasDndAccess(context)) {
            requestDndAccess(context)
            return "Boss, pehle DND permission do — Settings khol rahi hoon!"
        }
        return if (setRingerSafe(context, AudioManager.RINGER_MODE_NORMAL))
            "Normal mode on kar diya Boss!"
        else "Boss, normal mode set nahi ho saka."
    }

    // ════════════════════════════════════════════════════════════════
    // STATUS
    // ════════════════════════════════════════════════════════════════

    fun getVolumeStatus(context: Context): String {
        val audio = am(context)
        val activeStream = getActiveStream(context)
        val percent = getCurrentPercent(context, activeStream)

        val isMuted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            audio.isStreamMute(activeStream)
        } else {
            percent == 0
        }

        val ringerMode = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_SILENT  -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else                             -> "normal"
        }

        val muteStr = if (isMuted) ", aur muted bhi hai" else ""
        return "Volume abhi $percent percent hai Boss$muteStr, ringer $ringerMode mode mein hai."
    }

    // ════════════════════════════════════════════════════════════════
    // PUBLIC HELPERS
    // ════════════════════════════════════════════════════════════════

    fun getCurrentVolume(context: Context): Int =
        getActiveStreamPercent(context)

    fun isStreamMuted(context: Context, stream: Int = AudioManager.STREAM_MUSIC): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            am(context).isStreamMute(stream)
        } else {
            getCurrentPercent(context, stream) == 0
        }

    // ════════════════════════════════════════════════════════════════
    // PRIVATE HELPERS
    // ════════════════════════════════════════════════════════════════

    /**
     * Abhi konsa stream active hai detect karo — sirf public APIs use karke.
     *
     * audio.mode returns:
     *   MODE_IN_CALL          (2) → regular phone call     → STREAM_VOICE_CALL
     *   MODE_IN_COMMUNICATION (3) → VoIP / Gemini Live     → STREAM_VOICE_CALL
     *   MODE_RINGTONE         (1) → incoming call ringing  → STREAM_RING
     *   MODE_NORMAL           (0) → normal                 → check isMusicActive
     *
     * isMusicActive() — public API, checks STREAM_MUSIC activity.
     */
    private fun getActiveStream(context: Context): Int {
        val audio = am(context)
        return when (audio.mode) {
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_IN_COMMUNICATION -> AudioManager.STREAM_VOICE_CALL
            AudioManager.MODE_RINGTONE         -> AudioManager.STREAM_RING
            else -> if (audio.isMusicActive) AudioManager.STREAM_MUSIC
            else AudioManager.STREAM_MUSIC
        }
    }

    private fun getActiveStreamPercent(context: Context): Int =
        getCurrentPercent(context, getActiveStream(context))

    private fun getCurrentPercent(context: Context, stream: Int): Int {
        val audio = am(context)
        val cur = audio.getStreamVolume(stream)
        val max = audio.getStreamMaxVolume(stream)
        return if (max > 0) (cur * 100 / max) else 0
    }

    /**
     * FLAG_SHOW_UI sirf Activity context pe safe hai.
     * Service / BroadcastReceiver se call hone par 0 return karo.
     */
    private fun safeUiFlag(context: Context): Int {
        return try {
            if (context is Activity && !context.isFinishing && !context.isDestroyed)
                AudioManager.FLAG_SHOW_UI
            else 0
        } catch (e: Exception) { 0 }
    }

    /**
     * Ringer mode safely set karo — DND check ke saath.
     */
    private fun setRingerSafe(context: Context, mode: Int): Boolean {
        if (!hasDndAccess(context)) {
            Log.w(TAG, "No DND access — cannot change ringer mode")
            return false
        }
        return try {
            am(context).ringerMode = mode
            Log.d(TAG, "Ringer mode set to $mode")
            true
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException - setRingerMode: ${se.message}")
            false
        } catch (e: Exception) {
            Log.e(TAG, "setRingerMode failed: ${e.message}")
            false
        }
    }

    /**
     * Fallback: jab adjustVolume() fail ho, direct STREAM_MUSIC set karo.
     */
    private fun fallbackAdjust(audio: AudioManager, direction: Int, uiFlag: Int) {
        try {
            val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = if (direction == AudioManager.ADJUST_RAISE)
                (cur + 1).coerceAtMost(max)
            else
                (cur - 1).coerceAtLeast(0)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, uiFlag)
            Log.d(TAG, "Fallback adjust -> $target/$max")
        } catch (e: Exception) {
            Log.e(TAG, "fallbackAdjust failed: ${e.message}")
        }
    }
}