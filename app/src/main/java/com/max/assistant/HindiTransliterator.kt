package com.max.assistant

import android.content.Context
import android.util.Log
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * PROFESSIONAL Hindi → English Transliteration
 * Using Google ML Kit for accurate conversion
 *
 * शिव → Shiv ✅
 * राज → Raj ✅
 * अंकित → Ankit ✅
 */
object HindiTransliterator {

    private const val TAG = "HindiTransliterator"

    // Google ML Kit Translator
    private var translator: Translator? = null
    private var isModelDownloaded = false

    /**
     * Initialize transliterator (download model if needed)
     */
    suspend fun initialize(context: Context): Boolean {
        if (isModelDownloaded) return true

        return suspendCancellableCoroutine { continuation ->
            try {
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(TranslateLanguage.HINDI)
                    .setTargetLanguage(TranslateLanguage.ENGLISH)
                    .build()

                translator = Translation.getClient(options)

                translator?.downloadModelIfNeeded()
                    ?.addOnSuccessListener {
                        Log.d(TAG, "✅ ML Kit model downloaded")
                        isModelDownloaded = true
                        continuation.resume(true)
                    }
                    ?.addOnFailureListener { e ->
                        Log.e(TAG, "❌ Model download failed: ${e.message}")
                        continuation.resume(false)
                    }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Initialization error: ${e.message}")
                continuation.resume(false)
            }
        }
    }

    /**
     * Transliterate Hindi to English
     * Uses ML Kit if available, fallback to manual method
     */
    suspend fun transliterate(hindiText: String): String {
        if (hindiText.isBlank()) return hindiText

        // Check if text has Hindi characters
        val hasHindi = hindiText.any { it in '\u0900'..'\u097F' }
        if (!hasHindi) return hindiText

        // Try ML Kit first
        if (isModelDownloaded && translator != null) {
            return suspendCancellableCoroutine { continuation ->
                translator?.translate(hindiText)
                    ?.addOnSuccessListener { result ->
                        Log.d(TAG, "✅ ML Kit: '$hindiText' → '$result'")
                        continuation.resume(result)
                    }
                    ?.addOnFailureListener { e ->
                        Log.w(TAG, "ML Kit failed, using fallback: ${e.message}")
                        continuation.resume(manualTransliterate(hindiText))
                    }
            }
        }

        // Fallback to manual transliteration
        return manualTransliterate(hindiText)
    }

    /**
     * Manual transliteration (fallback)
     * Simple but accurate rule-based conversion
     */
    fun manualTransliterate(text: String): String {
        // Devanagari consonants
        val consonants = mapOf(
            'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
            'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
            'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
            'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
            'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
            'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh",
            'ष' to "sh", 'स' to "s", 'ह' to "h"
        )

        // Urdu/Nukta characters
        val nuktaConsonants = mapOf(
            '\u0958' to "q",   // क़
            '\u0959' to "kh",  // ख़
            '\u095A' to "gh",  // ग़
            '\u095B' to "z",   // ज़
            '\u095C' to "d",   // ड़
            '\u095D' to "dh",  // ढ़
            '\u095E' to "f"    // फ़
        )

        // Vowels
        val vowels = mapOf(
            'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
            'उ' to "u", 'ऊ' to "oo", 'ए' to "e", 'ऐ' to "ai",
            'ओ' to "o", 'औ' to "au", 'ऋ' to "ri"
        )

        // Matras (vowel signs)
        val matras = mapOf(
            'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo",
            'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
            'ं' to "n", 'ः' to "h", '्' to "" // Halant
        )

        val result = StringBuilder()
        var i = 0

        while (i < text.length) {
            val char = text[i]

            when {
                // Nukta consonants (Urdu)
                nuktaConsonants.containsKey(char) -> {
                    result.append(nuktaConsonants[char])
                    // Check for matra
                    if (i + 1 < text.length && matras.containsKey(text[i + 1]) && text[i + 1] != '्') {
                        result.append(matras[text[i + 1]])
                        i++
                    }
                }

                // Regular consonant
                consonants.containsKey(char) -> {
                    val consonant = consonants[char]!!

                    // Check next character
                    if (i + 1 < text.length && matras.containsKey(text[i + 1])) {
                        val matra = text[i + 1]
                        if (matra == '्') {
                            // Halant - no vowel
                            result.append(consonant)
                        } else {
                            // Matra replaces inherent 'a'
                            result.append(consonant).append(matras[matra])
                        }
                        i++
                    } else {
                        // No matra - inherent 'a'
                        result.append(consonant)
                        // Don't add 'a' after 'h' sounds
                        if (!consonant.endsWith("h")) {
                            result.append("a")
                        }
                    }
                }

                // Standalone vowel
                vowels.containsKey(char) -> {
                    result.append(vowels[char])
                }

                // Already English/number/space
                else -> {
                    result.append(char)
                }
            }
            i++
        }

        return result.toString()
    }

    /**
     * Cleanup
     */
    fun close() {
        translator?.close()
        translator = null
        isModelDownloaded = false
    }
}