package com.max.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

object OfflineTTS {
    private const val TAG = "OfflineTTS"
    private const val GOOGLE_TTS_ENGINE = "com.google.android.tts"
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var pendingSpeech: String? = null
    private var pendingOnDone: (() -> Unit)? = null
    private val utteranceCallbacks = java.util.concurrent.ConcurrentHashMap<String, () -> Unit>()

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    var onSpeakingStateChanged: ((Boolean) -> Unit)? = null

    @Volatile
    var isSpeaking: Boolean = false
        private set

    fun init(context: Context) {
        val appCtx = context.applicationContext
        if (tts == null) {
            setupTtsInstance(appCtx)
        }
    }

    private fun setupTtsInstance(appCtx: Context, useGoogleEngine: Boolean = true) {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                configureVoiceForUser(appCtx)

                try {
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Could not set AudioAttributes on TTS: ${e.message}")
                }

                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        isSpeaking = true
                        onSpeakingStateChanged?.invoke(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        isSpeaking = false
                        abandonFocus()
                        onSpeakingStateChanged?.invoke(false)
                        utteranceId?.let { utteranceCallbacks.remove(it)?.invoke() }
                        Log.d(TAG, "🗣️ Local Offline TTS finished utterance: $utteranceId")
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        isSpeaking = false
                        abandonFocus()
                        onSpeakingStateChanged?.invoke(false)
                        utteranceId?.let { utteranceCallbacks.remove(it)?.invoke() }
                        Log.e(TAG, "❌ Local Offline TTS error on utterance: $utteranceId")
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        isSpeaking = false
                        abandonFocus()
                        onSpeakingStateChanged?.invoke(false)
                        utteranceId?.let { utteranceCallbacks.remove(it)?.invoke() }
                        Log.e(TAG, "❌ Local Offline TTS error code $errorCode on utterance: $utteranceId")
                    }
                })

                isInitialized = true
                Log.d(TAG, "✅ Local Offline Google TTS initialized (Indian voice)")

                val pending = pendingSpeech
                val pendingCb = pendingOnDone
                pendingSpeech = null
                pendingOnDone = null
                if (!pending.isNullOrBlank()) {
                    doSpeak(appCtx, pending, pendingCb)
                }
            } else if (useGoogleEngine) {
                Log.w(TAG, "⚠️ Google TTS engine init failed, falling back to system default TTS")
                tts = null
                isInitialized = false
                setupTtsInstance(appCtx, useGoogleEngine = false)
            } else {
                Log.e(TAG, "❌ Local Offline TTS init failed")
                tts = null
                isInitialized = false
                pendingOnDone?.invoke()
                pendingOnDone = null
            }
        }

        tts = if (useGoogleEngine) {
            TextToSpeech(appCtx, listener, GOOGLE_TTS_ENGINE)
        } else {
            TextToSpeech(appCtx, listener)
        }
    }

    private fun configureVoiceForUser(appCtx: Context) {
        val engine = tts ?: return
        try {
            val userLang = AppPreferences(appCtx).language.trim().lowercase()
            val candidateLocales: List<Locale> = when (userLang) {
                "", "hinglish", "hindi" -> listOf(Locale("en", "IN"), Locale("hi", "IN"))
                "english" -> if (Locale.getDefault().country.equals("IN", ignoreCase = true)) {
                    listOf(Locale("en", "IN"), Locale.US, Locale.UK)
                } else {
                    listOf(Locale.getDefault(), Locale.US, Locale.UK, Locale("en", "IN"))
                }
                "spanish", "español" -> listOf(Locale("es", "ES"), Locale("es", "US"))
                "french", "français" -> listOf(Locale.FRANCE, Locale.CANADA_FRENCH)
                "german", "deutsch" -> listOf(Locale.GERMANY)
                "portuguese", "português" -> listOf(Locale("pt", "BR"), Locale("pt", "PT"))
                "arabic", "العربية" -> listOf(Locale("ar", "SA"), Locale("ar"))
                "japanese", "日本語" -> listOf(Locale.JAPAN)
                "korean", "한국어" -> listOf(Locale.KOREA)
                "italian", "italiano" -> listOf(Locale.ITALY)
                "russian", "русский" -> listOf(Locale("ru", "RU"))
                "bengali", "bangla" -> listOf(Locale("bn", "IN"), Locale("en", "IN"))
                "tamil" -> listOf(Locale("ta", "IN"), Locale("en", "IN"))
                "telugu" -> listOf(Locale("te", "IN"), Locale("en", "IN"))
                "marathi" -> listOf(Locale("mr", "IN"), Locale("en", "IN"))
                "gujarati" -> listOf(Locale("gu", "IN"), Locale("en", "IN"))
                "kannada" -> listOf(Locale("kn", "IN"), Locale("en", "IN"))
                "malayalam" -> listOf(Locale("ml", "IN"), Locale("en", "IN"))
                "punjabi" -> listOf(Locale("pa", "IN"), Locale("en", "IN"))
                "urdu" -> listOf(Locale("ur", "IN"), Locale("ur", "PK"), Locale("en", "IN"))
                else -> listOf(Locale("en", "IN"), Locale("hi", "IN"), Locale.ENGLISH)
            }

            var selectedLocale: Locale? = null
            for (loc in candidateLocales) {
                val res = engine.setLanguage(loc)
                if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                    selectedLocale = loc
                    Log.d(TAG, "🌍 Selected TTS locale: $loc (userLang='$userLang')")
                    break
                }
            }
            if (selectedLocale == null) {
                engine.language = Locale.ENGLISH
                selectedLocale = Locale.ENGLISH
            }

            val targetTagPrefix = selectedLocale.language.lowercase()
            val targetCountry = selectedLocale.country.lowercase()
            val voices = engine.voices
            if (!voices.isNullOrEmpty()) {
                val bestVoice = voices
                    .filter { v ->
                        val lang = v.locale?.toLanguageTag()?.lowercase() ?: ""
                        lang.startsWith(targetTagPrefix)
                    }
                    .sortedWith(
                        compareByDescending<android.speech.tts.Voice> {
                            targetCountry.isNotEmpty() && (vTag(it).contains("-$targetCountry"))
                        }.thenByDescending {
                            !it.isNetworkConnectionRequired
                        }.thenByDescending {
                            val n = it.name.lowercase()
                            n.contains("ene") || n.contains("end") || n.contains("hid") || n.contains("female")
                        }
                    )
                    .firstOrNull()

                if (bestVoice != null) {
                    engine.voice = bestVoice
                    Log.d(TAG, "🎙️ Voice selected: ${bestVoice.name} (${bestVoice.locale}, offline=${!bestVoice.isNetworkConnectionRequired})")
                }
            }

            val speed = AppPreferences(appCtx).offlineTtsSpeed
            engine.setSpeechRate(speed)
            engine.setPitch(1.02f)
        } catch (e: Exception) {
            Log.w(TAG, "configureVoiceForUser warning: ${e.message}")
            try {
                engine.language = Locale("en", "IN")
            } catch (_: Exception) {
                engine.language = Locale.ENGLISH
            }
        }
    }

    private fun vTag(voice: android.speech.tts.Voice): String =
        voice.locale?.toLanguageTag()?.lowercase() ?: ""

    private fun requestFocus(context: Context) {
        try {
            if (audioManager == null) {
                audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            }
            val am = audioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener { /* no-op */ }
                    .build()
                am.requestAudioFocus(audioFocusRequest!!)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        } catch (e: Exception) {
            Log.w(TAG, "requestFocus error: ${e.message}")
        }
    }

    private fun abandonFocus() {
        try {
            val am = audioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "abandonFocus error: ${e.message}")
        }
    }

    fun speak(context: Context, text: String, onDone: (() -> Unit)? = null) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        val callName = prefs.callName
        val adjustedText = if (!callName.equals("Boss", ignoreCase = true) && callName.isNotBlank()) {
            text.replace(Regex("(?i)\\bBoss\\b"), callName)
        } else {
            text
        }

        if (tts == null) {
            pendingSpeech = adjustedText
            pendingOnDone = onDone
            setupTtsInstance(appCtx)
        } else if (!isInitialized) {
            pendingSpeech = adjustedText
            pendingOnDone = onDone
        } else {
            doSpeak(appCtx, adjustedText, onDone)
        }
    }

    private fun doSpeak(context: Context, text: String, onDone: (() -> Unit)? = null) {
        if (text.isBlank()) {
            onDone?.invoke()
            return
        }
        val isNova = runCatching { AppPreferences.getInstance(context).isNovaActive }.getOrDefault(false)
        val sanitizedText = if (isNova) text else FeminineGrammarEnforcer.enforceFemininePersona(text, context)
        try {
            tts?.setSpeechRate(AppPreferences(context).offlineTtsSpeed)
            requestFocus(context)
            isSpeaking = true
            onSpeakingStateChanged?.invoke(true)
            Log.d("VoiceSession", "[AUDIO_PLAYBACK_SOURCE] ANDROID_GOOGLE_TTS")
            val utteranceId = "OFFLINE_TTS_${System.currentTimeMillis()}"
            if (onDone != null) {
                utteranceCallbacks[utteranceId] = onDone
            }
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, (AudioPlayerManager.getGlobalVolumePercent() / 100f).coerceIn(0f, 1f))
            }
            val res = tts?.speak(sanitizedText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (res != TextToSpeech.SUCCESS) {
                val fallbackRes = tts?.speak(sanitizedText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                if (fallbackRes != TextToSpeech.SUCCESS) {
                    isSpeaking = false
                    abandonFocus()
                    onSpeakingStateChanged?.invoke(false)
                    utteranceCallbacks.remove(utteranceId)?.invoke()
                }
            }
            Log.d(TAG, "🗣️ Local Offline Google TTS spoke: '$sanitizedText'")
        } catch (e: Exception) {
            isSpeaking = false
            abandonFocus()
            onSpeakingStateChanged?.invoke(false)
            onDone?.invoke()
            Log.e(TAG, "Local Offline TTS speak error: ${e.message}")
        }
    }

    fun stop() {
        try {
            pendingSpeech = null
            pendingOnDone = null
            utteranceCallbacks.clear()
            tts?.stop()
            abandonFocus()
            if (isSpeaking) {
                isSpeaking = false
                onSpeakingStateChanged?.invoke(false)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping TTS: ${e.message}")
        }
    }

    fun shutdown() {
        try {
            pendingSpeech = null
            pendingOnDone = null
            utteranceCallbacks.clear()
            tts?.stop()
            tts?.shutdown()
            abandonFocus()
            tts = null
            isSpeaking = false
            isInitialized = false
            Log.d(TAG, "🔌 Local Offline TTS shutdown")
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TTS: ${e.message}")
        }
    }
}
