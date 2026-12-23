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

    // Only Media (also drives Gemini/TTS voice announcements) & Voice Call streams — NEVER touch Ringtone or Notification
    private val ALL_CONTROLLABLE_STREAMS = listOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_VOICE_CALL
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

        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val targetPct = (AudioPlayerManager.getGlobalVolumePercent() + (steps * 10)).coerceIn(0, 100)
        val target = (targetPct * max / 100).coerceIn(0, max)
        AudioPlayerManager.setGlobalVolume(targetPct / 100f)
        val after = setMusicVolumeReliably(audio, target, uiFlag)
        val mediaPct = if (max > 0) (after * 100 / max) else 0
        return if (after > before || after == max) {
            "Volume $targetPct percent kar diya Boss! (Announcement aur Media dono synced)"
        } else {
            "Voice announcement volume $targetPct percent kar diya Boss! (System ne media volume $mediaPct percent par lock rakha hai.)"
        }
    }

    // ════════════════════════════════════════════════════════════════
    // VOLUME DOWN
    // ════════════════════════════════════════════════════════════════

    fun volumeDown(context: Context, steps: Int = 2): String {
        val audio = am(context)
        val uiFlag = safeUiFlag(context)
        Log.d(TAG, "volumeDown(steps=$steps) | audio.mode=${audio.mode}")

        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val targetPct = (AudioPlayerManager.getGlobalVolumePercent() - (steps * 10)).coerceIn(5, 100)
        val target = (targetPct * max / 100).coerceIn(0, max)
        AudioPlayerManager.setGlobalVolume(targetPct / 100f)
        val after = setMusicVolumeReliably(audio, target, uiFlag)
        val mediaPct = if (max > 0) (after * 100 / max) else 0
        return if (after < before || after == 0) {
            "Volume $targetPct percent kar diya Boss! (Announcement aur Media dono synced)"
        } else {
            "Voice announcement volume $targetPct percent kar diya Boss! (System ne media volume $mediaPct percent par lock rakha hai.)"
        }
    }

    // ════════════════════════════════════════════════════════════════
    // MAX VOLUME
    // KEY FIX: Sirf STREAM_MUSIC nahi — sabhi relevant streams max karo
    // Gemini Live session mein STREAM_VOICE_CALL active hota hai
    // ════════════════════════════════════════════════════════════════

    private fun setMusicVolumeReliably(audio: AudioManager, target: Int, uiFlag: Int): Int {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val clamped = target.coerceIn(0, max)
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && clamped > 0 && audio.isStreamMute(AudioManager.STREAM_MUSIC)) {
            try { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) } catch (_: Exception) {}
        }

        // Strategy 1: direct setStreamVolume with FLAG_SHOW_UI (some OEMs like Vivo ignore silent 0 flag for STREAM_MUSIC)
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, uiFlag or AudioManager.FLAG_SHOW_UI)
        } catch (e: Exception) {
            try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0) } catch (_: Exception) {}
        }

        var after = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (after == clamped) {
            Log.d(TAG, "🎵 STREAM_MUSIC set directly: $before -> $after/$max")
            return after
        }

        // Strategy 2: step-by-step adjustStreamVolume toward target
        var guard = 0
        while (after != clamped && guard < max + 2) {
            val dir = if (after < clamped) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            try {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
            } catch (_: Exception) { break }
            val next = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (next == after) break
            after = next
            guard++
        }
        Log.d(TAG, "🎵 STREAM_MUSIC after adjust loop: $before -> $after/$max (target=$clamped)")
        if (after == clamped) return after

        // Strategy 3: retry once on Main thread with FLAG_SHOW_UI (some OEMs ignore background-thread STREAM_MUSIC updates)
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            val latch = java.util.concurrent.CountDownLatch(1)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                try {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, AudioManager.FLAG_SHOW_UI)
                } catch (_: Exception) {}
                latch.countDown()
            }
            try { latch.await(300, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: Exception) {}
            after = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (after == clamped) {
                Log.d(TAG, "🎵 STREAM_MUSIC set via MainLooper: $before -> $after/$max")
                return after
            }
        }

        // Strategy 4: check if OS explicitly locked/blocked STREAM_MUSIC (e.g., Vivo Safe Volume / Hearing Protection / Bluetooth Absolute Volume)
        if (after == before) {
            Log.w(TAG, "⚠️ OS blocked STREAM_MUSIC change ($before -> $clamped). isVolumeFixed=${audio.isVolumeFixed} mode=${audio.mode}")
        }
        return after
    }

    fun setMaxVolume(context: Context): String {
        val audio = am(context)
        val uiFlag = safeUiFlag(context)
        val maxMusic = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

        Log.d(TAG, "setMaxVolume called | audio.mode=${audio.mode} (0=NORMAL, 1=RINGTONE, 2=IN_CALL, 3=IN_COMMUNICATION)")

        val finalMusic = setMusicVolumeReliably(audio, maxMusic, uiFlag)
        AudioPlayerManager.setGlobalVolume(1.0f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                audio.setStreamVolume(AudioManager.STREAM_ACCESSIBILITY, audio.getStreamMaxVolume(AudioManager.STREAM_ACCESSIBILITY), 0)
            } catch (_: Exception) {}
        }
        ALL_CONTROLLABLE_STREAMS.filter { it != AudioManager.STREAM_MUSIC }.forEach { stream ->
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && audio.isStreamMute(stream)) {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                }
                audio.setStreamVolume(stream, audio.getStreamMaxVolume(stream), 0)
            } catch (_: Exception) {}
        }

        val finalPercent = if (maxMusic > 0) (finalMusic * 100 / maxMusic) else 0
        Log.d(TAG, "Final media volume percent: $finalPercent% ($finalMusic/$maxMusic), assistant=100%")
        return if (finalMusic >= maxMusic - 1) {
            "Full volume kar diya Boss! Abhi 100 percent pe hai."
        } else {
            "Voice announcement 100 percent kar diya Boss! (Phone ke system ne media volume $finalPercent percent par lock rakha hai.)"
        }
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

        val clampedPct = percent.coerceIn(0, 100)
        val maxMusic = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val targetMusic = (clampedPct * maxMusic / 100).coerceIn(0, maxMusic)
        val finalMusic = setMusicVolumeReliably(audio, targetMusic, uiFlag)
        // Always update in-app assistant/announcement gain immediately (works on EVERY phone even if OS locks STREAM_MUSIC)
        AudioPlayerManager.setGlobalVolume(clampedPct / 100f)

        // Also align STREAM_ACCESSIBILITY (API 26+) and STREAM_VOICE_CALL (never touch ringtone or notification)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val maxA11y = audio.getStreamMaxVolume(AudioManager.STREAM_ACCESSIBILITY)
                audio.setStreamVolume(AudioManager.STREAM_ACCESSIBILITY, (clampedPct * maxA11y / 100).coerceIn(0, maxA11y), 0)
            } catch (_: Exception) {}
        }
        try {
            val maxCall = audio.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
            val targetCall = (clampedPct * maxCall / 100).coerceIn(0, maxCall)
            audio.setStreamVolume(AudioManager.STREAM_VOICE_CALL, targetCall, 0)
        } catch (_: Exception) {}

        val finalPercent = if (maxMusic > 0) (finalMusic * 100 / maxMusic) else 0
        Log.d(TAG, "Final media=$finalPercent% ($finalMusic/$maxMusic), assistant=$clampedPct%")
        return if (Math.abs(finalPercent - clampedPct) <= 15) {
            "Volume $finalPercent percent kar diya Boss!"
        } else {
            "Voice announcement volume $clampedPct percent kar diya Boss! (System ne media volume $finalPercent percent par lock rakha hai.)"
        }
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