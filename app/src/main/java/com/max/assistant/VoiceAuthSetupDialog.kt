package com.max.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

private val VaBg = Color(0xFF0A0E17)
private val VaCard = Color(0xFF121826)
private val VaGold = Color(0xFFF3C64F)
private val VaGoldSoft = Color(0xFFE9C46A)
private val VaGreen = Color(0xFF34D399)
private val VaRed = Color(0xFFF87171)
private val VaCyan = Color(0xFF60A5FA)
private val VaText = Color(0xFFF8FAFC)
private val VaMuted = Color(0xFF94A3B8)

enum class VoiceAuthDialogMode {
    ENROLL,
    VERIFY_TEST
}

private data class VoiceEnrollPrompt(
    val phrase: String,
    val volumeLabel: String,
    val persona: String, // "max" or "nova"
    val hint: String
)

@Composable
fun VoiceAuthSetupDialog(
    mode: VoiceAuthDialogMode = VoiceAuthDialogMode.ENROLL,
    onDismiss: () -> Unit,
    onEnrollmentCompleted: () -> Unit = {}
) {
    val context = LocalContext.current

    DisposableEffect(Unit) {
        WakeWordService.activeInstance?.pauseMicForVoiceEnrollment()
        onDispose {
            WakeWordService.activeInstance?.resumeMicAfterVoiceEnrollment()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .background(VaBg, RoundedCornerShape(24.dp))
                .border(1.dp, VaGold.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .padding(22.dp)
        ) {
            VoiceAuthSetupContent(
                mode = mode,
                onDismiss = onDismiss,
                onEnrollmentCompleted = onEnrollmentCompleted
            )
        }
    }
}

@Composable
fun VoiceAuthSetupContent(
    mode: VoiceAuthDialogMode = VoiceAuthDialogMode.ENROLL,
    onDismiss: (() -> Unit)? = null,
    onEnrollmentCompleted: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isMaxPlan = SubscriptionManager.activePlan.collectAsState().value == PlanTier.MAX

    val prompts = remember(isMaxPlan) {
        if (isMaxPlan) {
            listOf(
                VoiceEnrollPrompt("Max", "NORMAL VOICE", "max", "Normal aawaaz mein 'Max' bolein"),
                VoiceEnrollPrompt("Max", "HIGH VOICE", "max", "Tez / high aawaaz mein 'Max' bolein"),
                VoiceEnrollPrompt("Hello Max", "NORMAL VOICE", "max", "Normal aawaaz mein 'Hello Max' bolein"),
                VoiceEnrollPrompt("Hello Max", "HIGH VOICE", "max", "Tez / high aawaaz mein 'Hello Max' bolein"),
                VoiceEnrollPrompt("Nova", "NORMAL VOICE", "nova", "Normal aawaaz mein 'Nova' bolein"),
                VoiceEnrollPrompt("Nova", "HIGH VOICE", "nova", "Tez / high aawaaz mein 'Nova' bolein"),
                VoiceEnrollPrompt("Hello Nova", "NORMAL VOICE", "nova", "Normal aawaaz mein 'Hello Nova' bolein"),
                VoiceEnrollPrompt("Hello Nova", "HIGH VOICE", "nova", "Tez / high aawaaz mein 'Hello Nova' bolein")
            )
        } else {
            listOf(
                VoiceEnrollPrompt("Max", "NORMAL VOICE", "max", "Normal aawaaz mein 'Max' bolein"),
                VoiceEnrollPrompt("Max", "HIGH VOICE", "max", "Tez / high aawaaz mein 'Max' bolein"),
                VoiceEnrollPrompt("Hello Max", "NORMAL VOICE", "max", "Normal aawaaz mein 'Hello Max' bolein"),
                VoiceEnrollPrompt("Hello Max", "HIGH VOICE", "max", "Tez / high aawaaz mein 'Hello Max' bolein")
            )
        }
    }

    var modelsLoading by remember { mutableStateOf(true) }
    var sherpaReady by remember { mutableStateOf(false) }
    var voskReady by remember { mutableStateOf(false) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
    }

    var stepIndex by remember { mutableIntStateOf(0) }
    val collectedEmbeddings = remember { mutableStateListOf<DualVoiceEmbedding>() }
    val maxEmbeddings = remember { mutableStateListOf<DualVoiceEmbedding>() }
    val novaEmbeddings = remember { mutableStateListOf<DualVoiceEmbedding>() }
    var isRecording by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var audioLevel by remember { mutableFloatStateOf(0f) }
    var recordProgress by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("Initializing Voice Lock…") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var testResult by remember { mutableStateOf<VoiceAuthResult?>(null) }
    var isDone by remember { mutableStateOf(false) }

    var recordingJob by remember { mutableStateOf<Job?>(null) }
    val stopRequested = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    LaunchedEffect(Unit) {
        modelsLoading = true
        VoiceAuthManager.ensureInitialized(context)
        sherpaReady = VoiceAuthManager.isSherpaLoaded()
        voskReady = VoiceAuthManager.isVoskSpkLoaded()
        modelsLoading = false
        statusText = when {
            sherpaReady && voskReady -> "Voice Lock is ready — speak clearly"
            sherpaReady || voskReady -> "Voice Lock is ready — speak clearly"
            else -> "Could not initialize Voice Lock on this device."
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopRequested.set(true)
            recordingJob?.cancel()
        }
    }

    @SuppressLint("MissingPermission")
    fun startRecordingSample() {
        if (!hasMicPermission) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (modelsLoading || isRecording || isProcessing) return
        if (!sherpaReady && !voskReady) {
            errorText = "Voice Lock is unavailable right now."
            return
        }

        errorText = null
        testResult = null
        isRecording = true
        recordProgress = 0f
        stopRequested.set(false)
        statusText = if (mode == VoiceAuthDialogMode.ENROLL) {
            "Listening… speak the sentence clearly"
        } else {
            "Say: \"Hello Max, testing my voice\""
        }

        recordingJob = scope.launch {
            val pcmBytes = withContext(Dispatchers.IO) {
                val sampleRate = VoiceAuthManager.SAMPLE_RATE
                val minBuf = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(sampleRate / 5)

                val recorder = try {
                    AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                } catch (_: Exception) {
                    null
                } ?: try {
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )
                } catch (_: Exception) {
                    null
                }

                if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder?.release()
                    return@withContext ByteArray(0)
                }

                val agc = try {
                    if (AutomaticGainControl.isAvailable()) {
                        AutomaticGainControl.create(recorder.audioSessionId)?.apply { enabled = true }
                    } else null
                } catch (_: Exception) {
                    null
                }

                val out = ByteArrayOutputStream()
                val buf = ByteArray(1600) // 50ms chunks
                val maxDurationMs = 3400L
                val startMs = System.currentTimeMillis()
                try {
                    recorder.startRecording()
                    while (isActive && !stopRequested.get()) {
                        val elapsed = System.currentTimeMillis() - startMs
                        if (elapsed >= maxDurationMs) break
                        val read = recorder.read(buf, 0, buf.size)
                        if (read > 0) {
                            out.write(buf, 0, read)
                            var sumSq = 0.0
                            val count = read / 2
                            for (i in 0 until read - 1 step 2) {
                                val lo = buf[i].toInt() and 0xFF
                                val hi = buf[i + 1].toInt()
                                val s = (hi shl 8) or lo
                                sumSq += (s * s).toDouble()
                            }
                            val rms = if (count > 0) sqrt(sumSq / count).toFloat() else 0f
                            val norm = (rms / 1600f).coerceIn(0f, 1f)
                            withContext(Dispatchers.Main) {
                                audioLevel = norm
                                recordProgress = (elapsed.toFloat() / maxDurationMs.toFloat()).coerceIn(0f, 1f)
                            }
                        }
                    }
                } finally {
                    try { agc?.release() } catch (_: Exception) {}
                    try { recorder.stop() } catch (_: Exception) {}
                    try { recorder.release() } catch (_: Exception) {}
                }
                out.toByteArray()
            }

            isRecording = false
            audioLevel = 0f
            recordProgress = 1f

            if (pcmBytes.isEmpty()) {
                errorText = "Microphone recording failed. Please close other mic apps and retry."
                return@launch
            }

            isProcessing = true
            statusText = "Analyzing your voiceprint…"

            if (mode == VoiceAuthDialogMode.VERIFY_TEST) {
                val res = VoiceAuthManager.verifyAudio(context, pcmBytes, isolateLastUtterance = true)
                testResult = res
                statusText = if (res.verified) "Voice Authenticated! (${(res.fusedScore * 100).toInt()}%)" else "Voice did not match. Please try again."
            } else {
                val emb = VoiceAuthManager.extractEmbedding(context, pcmBytes, isolateLastUtterance = false)
                if (emb.voicedSeconds < 0.20f || (emb.sherpa == null && emb.vosk == null)) {
                    errorText = "Aawaaz bahut halki ya chhoti thi (${"%.1f".format(emb.voicedSeconds)}s). Kripya '${prompts[stepIndex].phrase}' thoda saaf bolein."
                    statusText = "Retry sample ${stepIndex + 1}"
                } else {
                    collectedEmbeddings.add(emb)
                    if (prompts[stepIndex].persona == "nova") {
                        novaEmbeddings.add(emb)
                    } else {
                        maxEmbeddings.add(emb)
                    }
                    if (stepIndex + 1 >= prompts.size) {
                        statusText = "Saving your separate Max${if (isMaxPlan) " & Nova" else ""} voice profiles…"
                        val saved = VoiceAuthManager.saveEnrollmentProfile(
                            context = context,
                            samples = collectedEmbeddings.toList(),
                            maxSamples = maxEmbeddings.toList(),
                            novaSamples = novaEmbeddings.toList()
                        )
                        if (saved) {
                            WakeWordService.activeInstance?.reloadWakeWordVocabulary()
                            isDone = true
                            statusText = "Voice Authentication Activated!"
                            onEnrollmentCompleted()
                        } else {
                            errorText = "Failed to save profile. Please try again."
                        }
                    } else {
                        stepIndex++
                        statusText = "Sample captured ✓ — ab bolein: ${prompts[stepIndex].hint}"
                    }
                }
            }
            isProcessing = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .background(VaGold.copy(alpha = 0.14f), CircleShape)
                        .border(1.dp, VaGold.copy(alpha = 0.4f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Security,
                        contentDescription = null,
                        tint = VaGold,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = if (mode == VoiceAuthDialogMode.ENROLL) "Voice Authentication" else "Test Voice Match",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = VaText
                    )
                    Text(
                        text = "On-device encrypted voiceprint",
                        fontSize = 11.5.sp,
                        color = VaGoldSoft
                    )
                }
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = VaMuted
                    )
                }
            }
        }

        // Status pill (clean, without exposing internal model names)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EngineBadge(
                name = "Private On-Device Lock",
                ready = sherpaReady || voskReady,
                loading = modelsLoading
            )
            EngineBadge(
                name = "Multi-Layer Match",
                ready = sherpaReady && voskReady,
                loading = modelsLoading
            )
        }

        if (isDone) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VaGreen.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                    .border(1.dp, VaGreen.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = VaGreen,
                        modifier = Modifier.size(38.dp)
                    )
                    Text(
                        text = "Voice Lock Enabled!",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = VaGreen
                    )
                    Text(
                        text = if (isMaxPlan) {
                            "Ab \"Max\", \"Hello Max\" aur \"Nova\", \"Hello Nova\" dono normal aur high voice mein aapki alag-alag voiceprint se unlock honge."
                        } else {
                            "Ab \"Max\" aur \"Hello Max\" normal aur high voice mein sirf aapki voice match hone par hi active honge."
                        },
                        fontSize = 12.5.sp,
                        color = VaText.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )
                }
            }
            if (onDismiss != null) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VaGold, contentColor = VaBg)
                ) {
                    Text("Done", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
            return@Column
        }

        // Progress dots for enroll mode
        if (mode == VoiceAuthDialogMode.ENROLL) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                prompts.indices.forEach { idx ->
                    val col = when {
                        idx < collectedEmbeddings.size -> VaGreen
                        idx == stepIndex -> VaGold
                        else -> Color.White.copy(alpha = 0.16f)
                    }
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (idx == stepIndex) 28.dp else 14.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(col)
                    )
                }
            }
        }

        // Prompt Card
        val currentPrompt = prompts.getOrNull(stepIndex)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(VaCard, RoundedCornerShape(18.dp))
                .border(1.dp, VaGold.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (mode == VoiceAuthDialogMode.ENROLL) {
                    "SAMPLE ${stepIndex + 1} OF ${prompts.size} • READ ALOUD"
                } else {
                    "LIVE VERIFICATION CHECK • READ ALOUD"
                },
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = VaGoldSoft
            )
            if (mode == VoiceAuthDialogMode.ENROLL && currentPrompt != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val personaColor = if (currentPrompt.persona == "nova") VaCyan else VaGold
                    Box(
                        modifier = Modifier
                            .background(personaColor.copy(alpha = 0.16f), RoundedCornerShape(99.dp))
                            .border(0.8.dp, personaColor.copy(alpha = 0.45f), RoundedCornerShape(99.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = currentPrompt.persona.uppercase(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = personaColor,
                            letterSpacing = 1.sp
                        )
                    }
                    val volColor = if (currentPrompt.volumeLabel.contains("HIGH")) VaRed else VaGreen
                    Box(
                        modifier = Modifier
                            .background(volColor.copy(alpha = 0.14f), RoundedCornerShape(99.dp))
                            .border(0.8.dp, volColor.copy(alpha = 0.40f), RoundedCornerShape(99.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = currentPrompt.volumeLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = volColor,
                            letterSpacing = 0.8.sp
                        )
                    }
                }
            }
            Text(
                text = if (mode == VoiceAuthDialogMode.ENROLL && currentPrompt != null) {
                    "\"${currentPrompt.phrase}\""
                } else {
                    "\"Hello Max, testing my voice\""
                },
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = VaText,
                textAlign = TextAlign.Center,
                lineHeight = 30.sp
            )
            if (mode == VoiceAuthDialogMode.ENROLL && currentPrompt != null) {
                Text(
                    text = currentPrompt.hint,
                    fontSize = 12.5.sp,
                    color = VaMuted,
                    textAlign = TextAlign.Center
                )
            }

            // Live EQ bars
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(38.dp)
            ) {
                val weights = listOf(0.45f, 0.7f, 0.9f, 1.0f, 0.9f, 0.7f, 0.45f)
                weights.forEachIndexed { idx, w ->
                    val target = if (isRecording) (8.dp + (28f * audioLevel * w).dp).coerceIn(8.dp, 36.dp) else 8.dp
                    val h by animateDpAsState(targetValue = target, animationSpec = tween(55), label = "va_bar_$idx")
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(h)
                            .background(if (isRecording) VaGold else VaMuted.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
                    )
                }
            }

            if (isRecording) {
                LinearProgressIndicator(
                    progress = { recordProgress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(99.dp)),
                    color = VaGold,
                    trackColor = Color.White.copy(alpha = 0.1f)
                )
            }
        }

        // Diagnostic result card for VERIFY_TEST mode
        testResult?.let { res ->
            val accent = if (res.verified) VaGreen else VaRed
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(accent.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (res.verified) "VERIFIED ✓" else "REJECTED ✗",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = accent
                    )
                    Text(
                        text = "Match: ${(res.fusedScore * 100).toInt()}% (need ${(res.threshold * 100).toInt()}%)",
                        fontSize = 12.sp,
                        color = VaText
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (res.verified) "Voiceprint verified securely" else "Voiceprint did not match",
                        fontSize = 12.sp,
                        color = VaMuted
                    )
                    Text("Audio: ${"%.1f".format(res.voicedSeconds)}s", fontSize = 12.sp, color = VaMuted)
                }
            }
        }

        if (errorText != null) {
            Text(
                text = errorText!!,
                fontSize = 12.sp,
                color = VaRed,
                textAlign = TextAlign.Center
            )
        } else {
            Text(
                text = statusText,
                fontSize = 12.sp,
                color = VaMuted,
                textAlign = TextAlign.Center
            )
        }

        // Primary Record / Stop Button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    when {
                        isProcessing || modelsLoading -> Color.White.copy(alpha = 0.08f)
                        isRecording -> VaRed.copy(alpha = 0.85f)
                        else -> Brush.horizontalGradient(listOf(VaGold, VaGoldSoft))
                            .let { VaGold }
                    }
                )
                .clickable(enabled = !modelsLoading && !isProcessing) {
                    if (isRecording) {
                        stopRequested.set(true)
                    } else {
                        startRecordingSample()
                    }
                }
        ) {
            when {
                modelsLoading || isProcessing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = VaGold,
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = if (modelsLoading) "Preparing…" else "Analyzing…",
                            color = VaText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                }
                isRecording -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.StopCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Text("Tap When Done Speaking", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Mic, contentDescription = null, tint = VaBg, modifier = Modifier.size(20.dp))
                        Text(
                            text = if (mode == VoiceAuthDialogMode.ENROLL) {
                                "Record Sample ${stepIndex + 1}"
                            } else {
                                "Tap & Speak to Test"
                            },
                            color = VaBg,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineBadge(name: String, ready: Boolean, loading: Boolean) {
    val color by animateColorAsState(
        targetValue = when {
            loading -> VaCyan
            ready -> VaGreen
            else -> VaRed
        },
        label = "eng_col"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .background(color.copy(alpha = 0.10f), RoundedCornerShape(99.dp))
            .border(0.7.dp, color.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Box(modifier = Modifier.size(6.dp).background(color, CircleShape))
        Text(
            text = when {
                loading -> "$name…"
                ready -> "$name ✓"
                else -> "$name ✗"
            },
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}
