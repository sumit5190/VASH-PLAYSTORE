package com.max.assistant

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

enum class VoiceAuthSensitivity(
    val id: String,
    val label: String,
    val sherpaMinFloor: Float,
    val voskMinFloor: Float,
    val fusedThreshold: Float
) {
    STRICT(
        id = "STRICT",
        label = "Strict",
        sherpaMinFloor = 0.54f,
        voskMinFloor = 0.40f,
        fusedThreshold = 0.56f
    ),
    BALANCED(
        id = "BALANCED",
        label = "Balanced",
        sherpaMinFloor = 0.45f,
        voskMinFloor = 0.33f,
        fusedThreshold = 0.48f
    ),
    RELAXED(
        id = "RELAXED",
        label = "Relaxed",
        sherpaMinFloor = 0.36f,
        voskMinFloor = 0.26f,
        fusedThreshold = 0.40f
    );

    companion object {
        fun fromId(raw: String?): VoiceAuthSensitivity {
            return entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: BALANCED
        }
    }
}

data class DualVoiceEmbedding(
    val sherpa: FloatArray?,
    val vosk: FloatArray?,
    val voicedSeconds: Float
)

data class VoiceAuthResult(
    val verified: Boolean,
    val fusedScore: Float,
    val sherpaScore: Float,
    val voskScore: Float,
    val threshold: Float,
    val reason: String,
    val voicedSeconds: Float = 0f,
    val enginesUsed: String = ""
)

data class PersonaVoicePrint(
    val sherpaSamples: List<FloatArray>,
    val sherpaCentroid: FloatArray?,
    val voskSamples: List<FloatArray>,
    val voskCentroid: FloatArray?
) {
    fun hasAnyModel(): Boolean = (sherpaCentroid != null && sherpaSamples.isNotEmpty()) ||
        (voskCentroid != null && voskSamples.isNotEmpty())
}

data class VoiceAuthProfile(
    val sherpaSamples: List<FloatArray>,
    val sherpaCentroid: FloatArray?,
    val voskSamples: List<FloatArray>,
    val voskCentroid: FloatArray?,
    val sampleCount: Int,
    val enrolledAtMs: Long,
    val maxProfile: PersonaVoicePrint? = null,
    val novaProfile: PersonaVoicePrint? = null
) {
    fun hasAnyModel(): Boolean = (sherpaCentroid != null && sherpaSamples.isNotEmpty()) ||
        (voskCentroid != null && voskSamples.isNotEmpty())
}

/**
 * Dual-Engine On-Device Voice Biometric Authentication.
 *
 * Combines:
 *  1. Sherpa-ONNX WeSpeaker CAM++ LM (neural VoxCeleb embedding, weight 0.70)
 *  2. Vosk SpeakerModel v0.4 (x-vector embedding, weight 0.30)
 *
 * Uses hybrid scoring (centroid + best enrollment sample) with a hard dual-engine
 * gate so impostors/Reels that happen to fool one model are rejected by the other.
 */
object VoiceAuthManager {
    private const val TAG = "VoiceAuthManager"
    const val SAMPLE_RATE = 16000

    private const val SHERPA_ASSET_DIR = "sherpa-spk"
    private const val SHERPA_MODEL_FILE = "wespeaker_en_voxceleb_CAM++_LM.onnx"
    private const val VOSK_SPK_ASSET_DIR = "vosk-model-spk-0.4"
    private const val PROFILE_FILE_NAME = "voice_auth_profile.json"

    // Rolling 3.2-second circular PCM 16-bit mono buffer for wake-word verification
    private const val RING_BUFFER_BYTES = SAMPLE_RATE * 2 * 32 / 10 // 102,400 bytes
    private val ringBuffer = ByteArray(RING_BUFFER_BYTES)
    private var ringWritePos = 0
    private var ringBytesFilled = 0
    private val ringLock = Any()

    private val initMutex = Mutex()
    private val inferenceLock = Any()

    @Volatile
    private var sherpaExtractor: SpeakerEmbeddingExtractor? = null

    @Volatile
    private var voskSpeakerModel: SpeakerModel? = null

    @Volatile
    private var voskAsrModelRef: Model? = null

    // Reusable Vosk SPK recognizer (avoids expensive nnet3 recompilation on every wake word!)
    private var cachedVoskSpkRecognizer: Recognizer? = null

    @Volatile
    private var cachedProfile: VoiceAuthProfile? = null

    @Volatile
    private var isProfileLoaded = false

    @Volatile
    var lastResult: VoiceAuthResult? = null
        private set

    fun isReady(): Boolean = (sherpaExtractor != null || voskSpeakerModel != null)

    fun isSherpaLoaded(): Boolean = sherpaExtractor != null

    fun isVoskSpkLoaded(): Boolean = voskSpeakerModel != null

    fun attachVoskAsrModel(model: Model?) {
        voskAsrModelRef = model
    }

    fun getVoskSpeakerModel(): SpeakerModel? = voskSpeakerModel

    /**
     * Push raw 16kHz 16-bit mono PCM bytes from the wake-word audio loop into the rolling buffer.
     * Lock-minimal and allocation-free.
     */
    fun pushAudioChunk(bytes: ByteArray, length: Int) {
        if (length <= 0) return
        val safeLen = length.coerceAtMost(bytes.size)
        synchronized(ringLock) {
            if (safeLen >= RING_BUFFER_BYTES) {
                val startOffset = safeLen - RING_BUFFER_BYTES
                System.arraycopy(bytes, startOffset, ringBuffer, 0, RING_BUFFER_BYTES)
                ringWritePos = 0
                ringBytesFilled = RING_BUFFER_BYTES
                return
            }
            val firstPart = (RING_BUFFER_BYTES - ringWritePos).coerceAtMost(safeLen)
            System.arraycopy(bytes, 0, ringBuffer, ringWritePos, firstPart)
            val remaining = safeLen - firstPart
            if (remaining > 0) {
                System.arraycopy(bytes, firstPart, ringBuffer, 0, remaining)
            }
            ringWritePos = (ringWritePos + safeLen) % RING_BUFFER_BYTES
            ringBytesFilled = (ringBytesFilled + safeLen).coerceAtMost(RING_BUFFER_BYTES)
        }
    }

    fun clearRollingBuffer() {
        synchronized(ringLock) {
            ringWritePos = 0
            ringBytesFilled = 0
        }
    }

    /**
     * Copies the most recent PCM audio (up to maxSeconds) in chronological order.
     */
    fun snapshotRecentAudio(maxSeconds: Float = 3.0f): ByteArray {
        val maxBytes = ((SAMPLE_RATE * 2 * maxSeconds).toInt() and -2).coerceIn(3200, RING_BUFFER_BYTES)
        synchronized(ringLock) {
            val count = ringBytesFilled.coerceAtMost(maxBytes)
            if (count <= 0) return ByteArray(0)
            val out = ByteArray(count)
            val startPos = (ringWritePos - count + RING_BUFFER_BYTES) % RING_BUFFER_BYTES
            val firstPart = (RING_BUFFER_BYTES - startPos).coerceAtMost(count)
            System.arraycopy(ringBuffer, startPos, out, 0, firstPart)
            val remaining = count - firstPart
            if (remaining > 0) {
                System.arraycopy(ringBuffer, 0, out, firstPart, remaining)
            }
            return out
        }
    }

    /**
     * Lazily extracts both speaker models (once) and initializes native runtimes on IO thread.
     */
    suspend fun ensureInitialized(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        loadProfileIfNeeded(appCtx)

        if (sherpaExtractor != null && voskSpeakerModel != null) {
            return@withContext true
        }

        initMutex.withLock {
            // 1. Initialize Sherpa-ONNX WeSpeaker CAM++ LM
            if (sherpaExtractor == null) {
                try {
                    val sherpaDir = File(appCtx.filesDir, SHERPA_ASSET_DIR)
                    val modelFile = File(sherpaDir, SHERPA_MODEL_FILE)
                    val marker = File(sherpaDir, ".copied_success")
                    if (!marker.exists() || !modelFile.exists() || modelFile.length() < 1_000_000L) {
                        sherpaDir.mkdirs()
                        copyAssetFile(appCtx, "$SHERPA_ASSET_DIR/$SHERPA_MODEL_FILE", modelFile)
                        marker.createNewFile()
                    }
                    if (modelFile.exists() && modelFile.length() > 1_000_000L) {
                        val cfg = SpeakerEmbeddingExtractorConfig(
                            model = modelFile.absolutePath,
                            numThreads = 4,
                            debug = false,
                            provider = "cpu"
                        )
                        val extractor = SpeakerEmbeddingExtractor(null, cfg)
                        sherpaExtractor = extractor
                        Log.i(TAG, "✅ Sherpa-ONNX CAM++ LM loaded (dim=${extractor.dim()})")
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "❌ Failed to initialize Sherpa-ONNX speaker model: ${e.message}", e)
                }
            }

            // 2. Initialize Vosk SpeakerModel (x-vector)
            if (voskSpeakerModel == null) {
                try {
                    val voskSpkDir = File(appCtx.filesDir, VOSK_SPK_ASSET_DIR)
                    val marker = File(voskSpkDir, ".copied_success")
                    if (!marker.exists() || !File(voskSpkDir, "final.ext.raw").exists()) {
                        voskSpkDir.deleteRecursively()
                        copyAssetFolder(appCtx, VOSK_SPK_ASSET_DIR, voskSpkDir)
                        marker.createNewFile()
                    }
                    if (File(voskSpkDir, "final.ext.raw").exists()) {
                        voskSpeakerModel = SpeakerModel(voskSpkDir.absolutePath)
                        Log.i(TAG, "✅ Vosk SpeakerModel v0.4 loaded")
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "❌ Failed to initialize Vosk SpeakerModel: ${e.message}", e)
                }
            }

            // 3. Fallback: if WakeWordService hasn't attached its ASR model yet (e.g. during fresh onboarding),
            // load the already-copied Vosk ASR model directly so Vosk x-vector works immediately.
            if (voskAsrModelRef == null) {
                try {
                    val candidates = listOf(
                        File(appCtx.filesDir, "vosk-model-small-en-in-0.4"),
                        File(appCtx.filesDir, "vosk-model-small-en-us-0.15")
                    )
                    val existing = candidates.firstOrNull { File(it, ".copied_success").exists() && File(it, "am/final.mdl").exists() }
                    if (existing != null) {
                        voskAsrModelRef = Model(existing.absolutePath)
                        Log.i(TAG, "✅ Vosk ASR model loaded directly for SPK: ${existing.name}")
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Fallback Vosk ASR model load skipped: ${e.message}")
                }
            }
        }
        return@withContext (sherpaExtractor != null || voskSpeakerModel != null)
    }

    /**
     * Extracts dual speaker embeddings (Sherpa CAM++ LM + Vosk x-vector) from 16kHz PCM16 bytes.
     * Optionally accepts a pre-extracted Vosk speaker vector from the active live recognizer.
     */
    suspend fun extractEmbedding(
        context: Context,
        pcm16Bytes: ByteArray,
        preExtractedVoskSpk: FloatArray? = null,
        isolateLastUtterance: Boolean = false,
        needSherpa: Boolean = true,
        needVosk: Boolean = true
    ): DualVoiceEmbedding = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        val trimmed = trimSilenceAndNormalize(pcm16Bytes, isolateLastUtterance = isolateLastUtterance)
        val voicedSec = trimmed.size.toFloat() / SAMPLE_RATE.toFloat()
        if (trimmed.isEmpty() || voicedSec < 0.20f) {
            return@withContext DualVoiceEmbedding(
                sherpa = null,
                vosk = preExtractedVoskSpk?.let { l2Normalize(it) },
                voicedSeconds = voicedSec
            )
        }

        val sherpaVec = if (needSherpa) extractSherpaEmbedding(trimmed) else null
        val voskVec = if (needVosk) {
            preExtractedVoskSpk?.takeIf { it.isNotEmpty() }?.let { l2Normalize(it) }
                ?: extractVoskEmbedding(floatToPcm16(trimmed))
                ?: if (!isolateLastUtterance) extractVoskEmbedding(pcm16Bytes) else null
        } else {
            null
        }

        DualVoiceEmbedding(
            sherpa = sherpaVec,
            vosk = voskVec,
            voicedSeconds = voicedSec
        )
    }

    private fun extractSherpaEmbedding(floatSamples: FloatArray): FloatArray? {
        val extractor = sherpaExtractor ?: return null
        return synchronized(inferenceLock) {
            var stream: com.k2fsa.sherpa.onnx.OnlineStream? = null
            try {
                stream = extractor.createStream()
                stream.acceptWaveform(floatSamples, SAMPLE_RATE)
                stream.inputFinished()
                if (!extractor.isReady(stream)) {
                    Log.w(TAG, "Sherpa stream not ready (samples=${floatSamples.size})")
                    return@synchronized null
                }
                val raw = extractor.compute(stream)
                if (raw.isEmpty()) null else l2Normalize(raw)
            } catch (e: Throwable) {
                Log.e(TAG, "Sherpa compute failed: ${e.message}")
                null
            } finally {
                try { stream?.release() } catch (_: Throwable) {}
            }
        }
    }

    private fun extractVoskEmbedding(pcm16Bytes: ByteArray): FloatArray? {
        val spkModel = voskSpeakerModel ?: run {
            Log.w(TAG, "Vosk SPK skipped: voskSpeakerModel is null")
            return null
        }
        val asrModel = voskAsrModelRef ?: run {
            Log.w(TAG, "Vosk SPK skipped: voskAsrModelRef is null")
            return null
        }
        if (pcm16Bytes.size < 3200) return null
        return synchronized(inferenceLock) {
            try {
                // Reuse persistent Recognizer so we never pay Kaldi nnet3 compile latency on wake word!
                val rec = cachedVoskSpkRecognizer ?: Recognizer(asrModel, SAMPLE_RATE.toFloat(), spkModel).also {
                    cachedVoskSpkRecognizer = it
                }
                rec.reset()

                // Compact padding (100ms lead + 220ms trail) for faster Kaldi end-of-utterance emit
                val leadPad = SAMPLE_RATE / 5       // 100ms
                val trailPad = (SAMPLE_RATE * 22) / 50 // 220ms
                val padded = ByteArray(leadPad + pcm16Bytes.size + trailPad)
                System.arraycopy(pcm16Bytes, 0, padded, leadPad, pcm16Bytes.size)

                var bestSpk: FloatArray? = null
                var offset = 0
                val chunk = 4800
                while (offset < padded.size) {
                    val len = minOf(chunk, padded.size - offset)
                    val slice = padded.copyOfRange(offset, offset + len)
                    if (rec.acceptWaveForm(slice, len)) {
                        parseVoskSpkVector(rec.result)?.let { bestSpk = it }
                    }
                    offset += len
                }
                val finalJson = rec.finalResult
                parseVoskSpkVector(finalJson)?.let { bestSpk = it }
                rec.reset()

                if (bestSpk == null) {
                    Log.w(TAG, "Vosk SPK missing in result JSON (len=${padded.size}): $finalJson")
                    null
                } else {
                    l2Normalize(bestSpk!!)
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Vosk SPK compute failed: ${e.message}")
                try { cachedVoskSpkRecognizer?.close() } catch (_: Throwable) {}
                cachedVoskSpkRecognizer = null
                null
            }
        }
    }

    /**
     * Parses the "spk" float array from Vosk Recognizer JSON result, if present.
     */
    fun parseVoskSpkVector(jsonStr: String?): FloatArray? {
        if (jsonStr.isNullOrBlank() || !jsonStr.contains("\"spk\"")) return null
        return try {
            val obj = JSONObject(jsonStr)
            val arr = obj.optJSONArray("spk") ?: return null
            if (arr.length() < 32) return null
            val out = FloatArray(arr.length())
            for (i in 0 until arr.length()) {
                out[i] = arr.getDouble(i).toFloat()
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Verifies a probe embedding against the saved profile using Dual-Engine scoring.
     */
    suspend fun verifyAudio(
        context: Context,
        pcm16Bytes: ByteArray,
        preExtractedVoskSpk: FloatArray? = null,
        overrideSensitivity: VoiceAuthSensitivity? = null,
        isolateLastUtterance: Boolean = true,
        targetPersona: String? = null
    ): VoiceAuthResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val prefs = AppPreferences(appCtx)
        loadProfileIfNeeded(appCtx)
        val profile = cachedProfile

        if (profile == null || !profile.hasAnyModel()) {
            return@withContext VoiceAuthResult(
                verified = true,
                fusedScore = 1f,
                sherpaScore = 1f,
                voskScore = 1f,
                threshold = 0f,
                reason = "Voice profile not enrolled yet"
            )
        }

        // Choose persona-specific voiceprint (separate Max / Nova) when available
        val activePersonaPrint: PersonaVoicePrint? = when (targetPersona?.lowercase()?.trim()) {
            "nova" -> profile.novaProfile?.takeIf { it.hasAnyModel() }
            "max" -> profile.maxProfile?.takeIf { it.hasAnyModel() }
            else -> null
        }
        val activeSherpaCentroid = activePersonaPrint?.sherpaCentroid ?: profile.sherpaCentroid
        val activeSherpaSamples = activePersonaPrint?.sherpaSamples ?: profile.sherpaSamples
        val activeVoskCentroid = activePersonaPrint?.voskCentroid ?: profile.voskCentroid
        val activeVoskSamples = activePersonaPrint?.voskSamples ?: profile.voskSamples
        val matchedLabel = when {
            activePersonaPrint != null && targetPersona.equals("nova", ignoreCase = true) -> "nova"
            activePersonaPrint != null && targetPersona.equals("max", ignoreCase = true) -> "max"
            else -> "combined"
        }

        val sensitivity = overrideSensitivity ?: VoiceAuthSensitivity.fromId(prefs.voiceAuthSensitivity)
        // Skip running any engine whose profile vector isn't enrolled (saves 400–800ms!)
        val needSherpa = activeSherpaCentroid != null && activeSherpaSamples.isNotEmpty()
        val needVosk = activeVoskCentroid != null && activeVoskSamples.isNotEmpty()
        val startMs = System.currentTimeMillis()
        val probe = extractEmbedding(
            appCtx,
            pcm16Bytes,
            preExtractedVoskSpk,
            isolateLastUtterance = isolateLastUtterance,
            needSherpa = needSherpa,
            needVosk = needVosk
        )
        val elapsedMs = System.currentTimeMillis() - startMs

        if (probe.voicedSeconds < 0.20f) {
            return@withContext VoiceAuthResult(
                verified = false,
                fusedScore = 0f,
                sherpaScore = 0f,
                voskScore = 0f,
                threshold = sensitivity.fusedThreshold,
                reason = "Audio too short (${"%.2f".format(probe.voicedSeconds)}s)",
                voicedSeconds = probe.voicedSeconds
            )
        }

        val sherpaOk = probe.sherpa != null && activeSherpaCentroid != null && activeSherpaSamples.isNotEmpty()
        val voskOk = probe.vosk != null && activeVoskCentroid != null && activeVoskSamples.isNotEmpty()

        if (!sherpaOk && !voskOk) {
            Log.w(TAG, "⚠️ No speaker engine produced an embedding — denying strict match safely")
            return@withContext VoiceAuthResult(
                verified = false,
                fusedScore = 0f,
                sherpaScore = 0f,
                voskScore = 0f,
                threshold = sensitivity.fusedThreshold,
                reason = "Could not extract voiceprint",
                voicedSeconds = probe.voicedSeconds
            )
        }

        val sherpaCentroidSim = if (sherpaOk) {
            cosineSimilarity(probe.sherpa!!, activeSherpaCentroid!!).coerceIn(0f, 1f)
        } else 0f

        val sherpaScore = if (sherpaOk) {
            hybridScore(probe.sherpa!!, activeSherpaCentroid!!, activeSherpaSamples)
        } else 0f

        val voskScore = if (voskOk) {
            hybridScore(probe.vosk!!, activeVoskCentroid!!, activeVoskSamples)
        } else 0f

        val verified: Boolean
        val fusedScore: Float
        val enginesUsed: String
        val reason: String

        when {
            sherpaOk && voskOk -> {
                fusedScore = 0.72f * sherpaScore + 0.28f * voskScore
                val passFused = fusedScore >= sensitivity.fusedThreshold
                val passSherpaFloor = sherpaScore >= sensitivity.sherpaMinFloor
                val passVoskFloor = voskScore >= sensitivity.voskMinFloor
                // Anti-outlier centroid guard: prevents an impostor from passing via a single noisy enrolled sample
                val passCentroid = activeSherpaSamples.size < 3 || sherpaCentroidSim >= (sensitivity.sherpaMinFloor - 0.04f)
                verified = passFused && passSherpaFloor && passVoskFloor && passCentroid
                enginesUsed = "CAM++ + Vosk"
                reason = when {
                    verified -> "Dual-engine voice match confirmed"
                    !passCentroid -> "Voice centroid mismatch (anti-spoof ${(sherpaCentroidSim * 100).toInt()}%)"
                    !passSherpaFloor -> "Neural voiceprint mismatch (CAM++ ${(sherpaScore * 100).toInt()}%)"
                    !passVoskFloor -> "x-vector mismatch (Vosk ${(voskScore * 100).toInt()}%)"
                    else -> "Combined score below threshold (${(fusedScore * 100).toInt()}%)"
                }
            }
            sherpaOk -> {
                fusedScore = sherpaScore
                val strictSingleFloor = sensitivity.sherpaMinFloor + 0.06f
                verified = sherpaScore >= strictSingleFloor
                enginesUsed = "CAM++ only (strict)"
                reason = if (verified) "Neural voice match confirmed" else "Single-engine voiceprint below strict threshold"
            }
            else -> {
                fusedScore = voskScore
                val strictSingleFloor = sensitivity.voskMinFloor + 0.06f
                verified = voskScore >= strictSingleFloor
                enginesUsed = "Vosk only (strict)"
                reason = if (verified) "x-vector voice match confirmed" else "Single-engine x-vector below strict threshold"
            }
        }

        val result = VoiceAuthResult(
            verified = verified,
            fusedScore = fusedScore,
            sherpaScore = sherpaScore,
            voskScore = voskScore,
            threshold = sensitivity.fusedThreshold,
            reason = reason,
            voicedSeconds = probe.voicedSeconds,
            enginesUsed = enginesUsed
        )
        lastResult = result
        Log.i(
            TAG,
            "🔐 [VOICE_AUTH] verified=$verified profile=$matchedLabel mode=${sensitivity.id} engines='$enginesUsed' " +
                "fused=${"%.3f".format(fusedScore)} (thr=${sensitivity.fusedThreshold}) " +
                "cam++=${"%.3f".format(sherpaScore)} (centroid=${"%.3f".format(sherpaCentroidSim)}, floor=${sensitivity.sherpaMinFloor}) " +
                "vosk=${"%.3f".format(voskScore)} (floor=${sensitivity.voskMinFloor}) " +
                "voiced=${"%.2f".format(probe.voicedSeconds)}s time=${elapsedMs}ms reason='$reason'"
        )
        return@withContext result
    }

    private fun buildPersonaPrint(samples: List<DualVoiceEmbedding>): PersonaVoicePrint? {
        val sherpaList = samples.mapNotNull { it.sherpa?.takeIf { v -> v.isNotEmpty() }?.let { l2Normalize(it) } }
        val voskList = samples.mapNotNull { it.vosk?.takeIf { v -> v.isNotEmpty() }?.let { l2Normalize(it) } }
        if (sherpaList.isEmpty() && voskList.isEmpty()) return null
        return PersonaVoicePrint(
            sherpaSamples = sherpaList,
            sherpaCentroid = if (sherpaList.isNotEmpty()) computeCentroid(sherpaList) else null,
            voskSamples = voskList,
            voskCentroid = if (voskList.isNotEmpty()) computeCentroid(voskList) else null
        )
    }

    /**
     * Saves a newly enrolled multi-sample profile from enrollment embeddings,
     * including separate Max and Nova voiceprints when provided.
     */
    suspend fun saveEnrollmentProfile(
        context: Context,
        samples: List<DualVoiceEmbedding>,
        maxSamples: List<DualVoiceEmbedding> = emptyList(),
        novaSamples: List<DualVoiceEmbedding> = emptyList()
    ): Boolean = withContext(Dispatchers.IO) {
        val sherpaList = samples.mapNotNull { it.sherpa?.takeIf { v -> v.isNotEmpty() }?.let { l2Normalize(it) } }
        val voskList = samples.mapNotNull { it.vosk?.takeIf { v -> v.isNotEmpty() }?.let { l2Normalize(it) } }

        if (sherpaList.isEmpty() && voskList.isEmpty()) {
            Log.e(TAG, "❌ Cannot save empty voice profile")
            return@withContext false
        }

        val sherpaCentroid = if (sherpaList.isNotEmpty()) computeCentroid(sherpaList) else null
        val voskCentroid = if (voskList.isNotEmpty()) computeCentroid(voskList) else null
        val maxPrint = buildPersonaPrint(maxSamples)
        val novaPrint = buildPersonaPrint(novaSamples)
        val now = System.currentTimeMillis()
        val count = max(sherpaList.size, voskList.size)

        val profile = VoiceAuthProfile(
            sherpaSamples = sherpaList,
            sherpaCentroid = sherpaCentroid,
            voskSamples = voskList,
            voskCentroid = voskCentroid,
            sampleCount = count,
            enrolledAtMs = now,
            maxProfile = maxPrint,
            novaProfile = novaPrint
        )

        val saved = persistProfile(context.applicationContext, profile)
        if (saved) {
            cachedProfile = profile
            isProfileLoaded = true
            val prefs = AppPreferences(context.applicationContext)
            prefs.isVoiceAuthEnrolled = true
            prefs.isVoiceAuthEnabled = true
            prefs.voiceAuthSampleCount = count
            prefs.requireHelloWakePhrase = false
            // Ensure wake vocabulary includes max, hello max, and (if enrolled) nova, hello nova
            val wakeWords = mutableListOf("max", "hello max")
            if (novaPrint != null) {
                wakeWords.add("nova")
                wakeWords.add("hello nova")
            }
            prefs.saveCustomWakeWords((prefs.getCustomWakeWords() + wakeWords).distinct())
            Log.i(
                TAG,
                "✅ Dual-engine voice profile saved (total sherpa=${sherpaList.size}, vosk=${voskList.size}, " +
                    "max=${maxPrint != null}, nova=${novaPrint != null})"
            )
        }
        return@withContext saved
    }

    fun clearProfile(context: Context) {
        cachedProfile = null
        isProfileLoaded = true
        try {
            File(context.applicationContext.filesDir, PROFILE_FILE_NAME).delete()
        } catch (_: Exception) {}
        val prefs = AppPreferences(context.applicationContext)
        prefs.isVoiceAuthEnrolled = false
        prefs.isVoiceAuthEnabled = false
        prefs.voiceAuthSampleCount = 0
        prefs.requireHelloWakePhrase = false
        Log.i(TAG, "🗑️ Voice authentication profile cleared")
    }

    fun hasEnrolledProfile(context: Context): Boolean {
        loadProfileIfNeeded(context.applicationContext)
        return cachedProfile?.hasAnyModel() == true
    }

    fun getEnrolledSampleCount(context: Context): Int {
        loadProfileIfNeeded(context.applicationContext)
        return cachedProfile?.sampleCount ?: 0
    }

    /**
     * Strong consensus hybrid score:
     * combines centroid similarity (45%), top-2 sample average (35%), and median sample (20%).
     * Prevents a single noisy/outlier enrollment sample from letting an impostor unlock the app.
     */
    private fun hybridScore(probe: FloatArray, centroid: FloatArray, samples: List<FloatArray>): Float {
        val centroidSim = cosineSimilarity(probe, centroid).coerceIn(0f, 1f)
        if (samples.isEmpty()) return centroidSim
        val sims = samples.map { cosineSimilarity(probe, it).coerceIn(0f, 1f) }.sortedDescending()
        val top2Mean = if (sims.size >= 2) (sims[0] + sims[1]) / 2f else sims[0]
        val median = sims[sims.size / 2]
        return (0.45f * centroidSim + 0.35f * top2Mean + 0.20f * median).coerceIn(0f, 1f)
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom <= 1e-8f) 0f else dot / denom
    }

    private fun l2Normalize(vec: FloatArray): FloatArray {
        var sumSq = 0f
        for (v in vec) sumSq += v * v
        val norm = sqrt(sumSq)
        if (norm <= 1e-8f) return vec.copyOf()
        return FloatArray(vec.size) { vec[it] / norm }
    }

    private fun computeCentroid(vectors: List<FloatArray>): FloatArray {
        val dim = vectors.first().size
        val sum = FloatArray(dim)
        var used = 0
        for (vec in vectors) {
            if (vec.size == dim) {
                for (i in 0 until dim) sum[i] += vec[i]
                used++
            }
        }
        if (used == 0) return FloatArray(dim)
        for (i in 0 until dim) sum[i] /= used.toFloat()
        return l2Normalize(sum)
    }

    /**
     * Converts PCM16 mono bytes to normalized FloatArray, strips leading/trailing silence using
     * adaptive frame RMS energy, and gently peak-normalizes quiet far-field speech.
     *
     * When [isolateLastUtterance] is true (used during live wake-word detection), it walks
     * backward from the end and keeps only the most recent contiguous speech segment
     * (breaking on silence gaps >= 280ms) so prior background noise or earlier attempts
     * never pollute the wake phrase embedding.
     */
    fun trimSilenceAndNormalize(pcm16Bytes: ByteArray, isolateLastUtterance: Boolean = false): FloatArray {
        val totalSamples = pcm16Bytes.size / 2
        if (totalSamples < 320) return FloatArray(0)

        val samples = FloatArray(totalSamples)
        var peak = 0f
        for (i in 0 until totalSamples) {
            val lo = pcm16Bytes[i * 2].toInt() and 0xFF
            val hi = pcm16Bytes[i * 2 + 1].toInt()
            val s = (hi shl 8) or lo
            val f = s / 32768f
            samples[i] = f
            val a = abs(f)
            if (a > peak) peak = a
        }

        if (peak < 0.004f) {
            Log.d(TAG, "trimSilenceAndNormalize: peak too quiet ($peak)")
            return FloatArray(0)
        }

        val frameSize = 320 // 20ms at 16kHz
        val numFrames = totalSamples / frameSize
        if (numFrames <= 0) return samples

        val frameRms = FloatArray(numFrames)
        var maxRms = 0f
        for (f in 0 until numFrames) {
            val start = f * frameSize
            var sumSq = 0f
            for (j in 0 until frameSize) {
                val v = samples[start + j]
                sumSq += v * v
            }
            val rms = sqrt(sumSq / frameSize)
            frameRms[f] = rms
            if (rms > maxRms) maxRms = rms
        }

        // Compute adaptive noise floor (20th percentile) so normal & soft speech aren't clipped
        val sortedRms = frameRms.copyOf().also { it.sort() }
        val noiseFloorRms = sortedRms[(numFrames * 0.20f).toInt().coerceIn(0, numFrames - 1)]
        val threshold = max(
            0.0012f,
            minOf(
                maxRms * 0.08f,
                max(noiseFloorRms * 2.2f, 0.002f)
            )
        )
        val padFrames = 6 // 120ms padding keeps soft onset/offset syllables intact
        val kept = ArrayList<Float>(totalSamples)

        if (isolateLastUtterance) {
            var endFrame = numFrames - 1
            while (endFrame >= 0 && frameRms[endFrame] < threshold) {
                endFrame--
            }
            if (endFrame < 0) return FloatArray(0)

            var startFrame = endFrame
            var silenceStreak = 0
            val maxGapFrames = 14 // 280ms silence separates previous attempt from current "Hello Max"
            var f = endFrame - 1
            while (f >= 0) {
                if (frameRms[f] >= threshold) {
                    startFrame = f
                    silenceStreak = 0
                } else {
                    silenceStreak++
                    if (silenceStreak >= maxGapFrames) break
                }
                f--
            }
            val safeStart = (startFrame - padFrames).coerceAtLeast(0)
            val safeEnd = (endFrame + padFrames).coerceAtMost(numFrames - 1)
            for (frameIdx in safeStart..safeEnd) {
                val start = frameIdx * frameSize
                for (j in 0 until frameSize) kept.add(samples[start + j])
            }
            // Cap live utterance to last 1.9 seconds max so trailing/extra chatter can't dilute
            val maxSamples = (SAMPLE_RATE * 19) / 10
            if (kept.size > maxSamples) {
                kept.subList(0, kept.size - maxSamples).clear()
            }
        } else {
            for (f in 0 until numFrames) {
                var active = false
                val loF = (f - padFrames).coerceAtLeast(0)
                val hiF = (f + padFrames).coerceAtMost(numFrames - 1)
                for (k in loF..hiF) {
                    if (frameRms[k] >= threshold) {
                        active = true
                        break
                    }
                }
                if (active) {
                    val start = f * frameSize
                    for (j in 0 until frameSize) kept.add(samples[start + j])
                }
            }
        }

        if (kept.isEmpty()) return FloatArray(0)
        val out = FloatArray(kept.size)
        var outPeak = 0f
        for (i in kept.indices) {
            val v = kept[i]
            out[i] = v
            val a = abs(v)
            if (a > outPeak) outPeak = a
        }

        // Gentle peak normalization for consistent normal, soft, far-field & high volume voices
        if (outPeak in 0.004f..0.60f) {
            val gain = (0.75f / outPeak).coerceAtMost(24.0f)
            for (i in out.indices) {
                out[i] = (out[i] * gain).coerceIn(-1f, 1f)
            }
        }
        return out
    }

    private fun floatToPcm16(samples: FloatArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = (samples[i].coerceIn(-1f, 1f) * 32767f).toInt()
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun personaPrintToJson(print: PersonaVoicePrint): JSONObject {
        return JSONObject().apply {
            print.sherpaCentroid?.let { put("sherpaCentroid", floatArrayToJson(it)) }
            print.voskCentroid?.let { put("voskCentroid", floatArrayToJson(it)) }
            put("sherpaSamples", JSONArray().apply {
                print.sherpaSamples.forEach { put(floatArrayToJson(it)) }
            })
            put("voskSamples", JSONArray().apply {
                print.voskSamples.forEach { put(floatArrayToJson(it)) }
            })
        }
    }

    private fun jsonToPersonaPrint(obj: JSONObject?): PersonaVoicePrint? {
        if (obj == null) return null
        val sherpaSamples = parseListOfFloatArrays(obj.optJSONArray("sherpaSamples"))
        val voskSamples = parseListOfFloatArrays(obj.optJSONArray("voskSamples"))
        val sherpaCentroid = obj.optJSONArray("sherpaCentroid")?.let { jsonToFloatArray(it) }
        val voskCentroid = obj.optJSONArray("voskCentroid")?.let { jsonToFloatArray(it) }
        val print = PersonaVoicePrint(sherpaSamples, sherpaCentroid, voskSamples, voskCentroid)
        return if (print.hasAnyModel()) print else null
    }

    private fun persistProfile(context: Context, profile: VoiceAuthProfile): Boolean {
        return try {
            val root = JSONObject().apply {
                put("sampleCount", profile.sampleCount)
                put("enrolledAtMs", profile.enrolledAtMs)
                profile.sherpaCentroid?.let { put("sherpaCentroid", floatArrayToJson(it)) }
                profile.voskCentroid?.let { put("voskCentroid", floatArrayToJson(it)) }
                put("sherpaSamples", JSONArray().apply {
                    profile.sherpaSamples.forEach { put(floatArrayToJson(it)) }
                })
                put("voskSamples", JSONArray().apply {
                    profile.voskSamples.forEach { put(floatArrayToJson(it)) }
                })
                profile.maxProfile?.let { put("maxProfile", personaPrintToJson(it)) }
                profile.novaProfile?.let { put("novaProfile", personaPrintToJson(it)) }
            }
            val file = File(context.filesDir, PROFILE_FILE_NAME)
            file.writeText(root.toString())
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist voice profile: ${e.message}", e)
            false
        }
    }

    private fun loadProfileIfNeeded(context: Context) {
        if (isProfileLoaded) return
        synchronized(this) {
            if (isProfileLoaded) return
            try {
                val file = File(context.filesDir, PROFILE_FILE_NAME)
                if (file.exists()) {
                    val obj = JSONObject(file.readText())
                    val sherpaSamples = parseListOfFloatArrays(obj.optJSONArray("sherpaSamples"))
                    val voskSamples = parseListOfFloatArrays(obj.optJSONArray("voskSamples"))
                    val sherpaCentroid = obj.optJSONArray("sherpaCentroid")?.let { jsonToFloatArray(it) }
                    val voskCentroid = obj.optJSONArray("voskCentroid")?.let { jsonToFloatArray(it) }
                    val maxProfile = jsonToPersonaPrint(obj.optJSONObject("maxProfile"))
                    val novaProfile = jsonToPersonaPrint(obj.optJSONObject("novaProfile"))
                    cachedProfile = VoiceAuthProfile(
                        sherpaSamples = sherpaSamples,
                        sherpaCentroid = sherpaCentroid,
                        voskSamples = voskSamples,
                        voskCentroid = voskCentroid,
                        sampleCount = obj.optInt("sampleCount", max(sherpaSamples.size, voskSamples.size)),
                        enrolledAtMs = obj.optLong("enrolledAtMs", 0L),
                        maxProfile = maxProfile,
                        novaProfile = novaProfile
                    )
                    Log.i(
                        TAG,
                        "Loaded saved voice profile (samples=${cachedProfile?.sampleCount}, " +
                            "sherpa=${sherpaSamples.size}, vosk=${voskSamples.size}, " +
                            "max=${maxProfile != null}, nova=${novaProfile != null})"
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load voice profile: ${e.message}")
            }
            isProfileLoaded = true
        }
    }

    private fun floatArrayToJson(arr: FloatArray): JSONArray {
        val ja = JSONArray()
        for (v in arr) ja.put(v.toDouble())
        return ja
    }

    private fun jsonToFloatArray(ja: JSONArray): FloatArray {
        val out = FloatArray(ja.length())
        for (i in 0 until ja.length()) out[i] = ja.getDouble(i).toFloat()
        return out
    }

    private fun parseListOfFloatArrays(ja: JSONArray?): List<FloatArray> {
        if (ja == null) return emptyList()
        val list = ArrayList<FloatArray>(ja.length())
        for (i in 0 until ja.length()) {
            val inner = ja.optJSONArray(i) ?: continue
            list.add(jsonToFloatArray(inner))
        }
        return list
    }

    private fun copyAssetFolder(context: Context, assetPath: String, destDir: File) {
        destDir.mkdirs()
        val list = context.assets.list(assetPath) ?: return
        for (item in list) {
            val src = "$assetPath/$item"
            val dest = File(destDir, item)
            val sub = context.assets.list(src)
            if (!sub.isNullOrEmpty()) {
                copyAssetFolder(context, src, dest)
            } else {
                copyAssetFile(context, src, dest)
            }
        }
    }

    private fun copyAssetFile(context: Context, assetPath: String, destFile: File) {
        destFile.parentFile?.mkdirs()
        context.assets.open(assetPath).use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        }
    }
}
