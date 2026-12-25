package com.max.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.max.assistant.theme.LocalAppColors
import kotlin.math.abs

/**
 * Live angle testing screen for Look-Away Privacy Shield.
 * NOTE: The black privacy overlay is intentionally NOT attached here yet
 * so the user can test head angles, calibration, eye probabilities, and sensitivity first.
 */
@Composable
fun PrivacyShieldTestScreen(
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = LocalAppColors.current
    val isDark = colors.isDark

    var sensitivity by remember {
        mutableStateOf(PrivacySensitivity.fromKey(prefs.privacyShieldSensitivity))
    }
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
        )
    }
    var showDisclosure by remember { mutableStateOf(false) }

    val detector = remember {
        PrivacyShieldDetector(
            context = context,
            initialSensitivity = sensitivity
        )
    }
    val telemetry by detector.telemetry.collectAsState()

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
        if (granted) {
            detector.start(lifecycleOwner)
        }
    }

    LaunchedEffect(sensitivity) {
        detector.sensitivity = sensitivity
    }

    DisposableEffect(Unit) {
        val wasServiceActive =
            PrivacyShieldService.status.value == PrivacyShieldRunStatus.ACTIVE
        if (wasServiceActive) {
            PrivacyShieldService.sendAction(context, PrivacyShieldService.ACTION_PAUSE_FOR_TEST)
        }
        if (hasCameraPerm) {
            detector.start(lifecycleOwner)
        }
        onDispose {
            detector.stop()
            if (wasServiceActive && prefs.privacyShieldEnabled) {
                PrivacyShieldService.sendAction(context, PrivacyShieldService.ACTION_RESUME_FROM_TEST)
            }
        }
    }

    BackHandler { onBack() }

    val statusColor by animateColorAsState(
        targetValue = when (telemetry.state) {
            ShieldState.LOOKING -> Color(0xFF30D158)
            ShieldState.AWAY -> Color(0xFFFF3B30)
            ShieldState.CALIBRATING -> Color(0xFFF3C64F)
            ShieldState.STALLED, ShieldState.ERROR -> Color(0xFFFF9F0A)
            ShieldState.IDLE -> Color(0xFF8E8E93)
        },
        animationSpec = tween(220),
        label = "shield_status_color"
    )

    LiquidGlassBackgroundGlows {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 136.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidSubPageHeader(
                title = "Privacy Shield Test",
                icon = Icons.Outlined.Security,
                iconColor = Color(0xFF0E8AA8),
                onBack = onBack,
                horizontalPadding = 0.dp
            )

            // Status Hero Card
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 24.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(statusColor.copy(alpha = 0.18f))
                                .border(1.dp, statusColor.copy(alpha = 0.55f), CircleShape)
                                .padding(horizontal = 16.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = telemetry.state.name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = statusColor,
                                letterSpacing = 1.sp
                            )
                        }
                        Text(
                            text = telemetry.reason,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isDark) Color.White else colors.textDark
                        )
                        Text(
                            text = "Test mode • Black overlay is NOT connected yet • ${"%.1f".format(telemetry.fps)} FPS",
                            fontSize = 11.5.sp,
                            color = if (isDark) Color(0xFFC4C4CC) else colors.textMuted
                        )
                    }
                }

                if (!hasCameraPerm) {
                    LiquidButton(
                        onClick = { showDisclosure = true },
                        isPrimaryGold = true,
                        modifier = Modifier.fillMaxWidth(),
                        height = 48.dp,
                        cornerRadius = 24.dp
                    ) {
                        Text(
                            text = "Allow Camera & Start Test",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0A0B10)
                        )
                    }
                }

                // Live Angles Card
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 24.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CenterFocusStrong,
                                contentDescription = null,
                                tint = Color(0xFF0A7CFF),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Live Head Angles",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color.White else colors.textDark
                            )
                        }

                        AngleGaugeRow(
                            label = "Yaw (Left / Right • Y)",
                            delta = telemetry.deltaYaw,
                            raw = telemetry.rawYaw,
                            limit = sensitivity.awayYaw,
                            isDark = isDark
                        )

                        AngleGaugeRow(
                            label = "Pitch (Up / Down • X)",
                            delta = telemetry.deltaPitch,
                            raw = telemetry.rawPitch,
                            limit = sensitivity.awayPitch,
                            isDark = isDark
                        )

                        val calibText = if (telemetry.calibrated) {
                            val src = if (telemetry.usedZeroFallback) "zero fallback" else "calibrated"
                            "Baseline ($src): Y=${"%.1f".format(telemetry.baseYaw)}°, X=${"%.1f".format(telemetry.basePitch)}°"
                        } else {
                            "Baseline: waiting for straight, stable face..."
                        }
                        Text(
                            text = calibText,
                            fontSize = 12.sp,
                            color = if (isDark) Color(0xFFC4C4CC) else colors.textMuted
                        )
                    }
                }

                // Eye Open Classification Card
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 24.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = Color(0xFF1F9D48),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Eye Open Probability",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color.White else colors.textDark
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            EyeProbPill(
                                label = "Left Eye",
                                prob = telemetry.leftEyeOpenProb,
                                isDark = isDark,
                                modifier = Modifier.weight(1f)
                            )
                            EyeProbPill(
                                label = "Right Eye",
                                prob = telemetry.rightEyeOpenProb,
                                isDark = isDark,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (telemetry.eyesClosedMs > 0L) {
                            Text(
                                text = "Both eyes closed: ${"%.2f".format(telemetry.eyesClosedMs / 1000f)}s / 1.40s",
                                fontSize = 12.sp,
                                color = if (telemetry.eyesClosedMs >= 1400L) Color(0xFFFF3B30) else Color(0xFFF3C64F)
                            )
                        }
                    }
                }

                // Sensitivity Selector Card
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 24.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Sensitivity (${sensitivity.label}: ±${sensitivity.awayYaw.toInt()}° / ±${sensitivity.awayPitch.toInt()}°)",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color.White else colors.textDark
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PrivacySensitivity.entries.forEach { preset ->
                                val active = sensitivity == preset
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(19.dp))
                                        .background(
                                            if (active) {
                                                Brush.horizontalGradient(listOf(Color(0xFFFFE7A0), Color(0xFFEEBD45)))
                                            } else {
                                                Brush.horizontalGradient(
                                                    listOf(
                                                        if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f),
                                                        if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f)
                                                    )
                                                )
                                            }
                                        )
                                        .border(
                                            0.8.dp,
                                            if (active) Color.White.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.14f),
                                            RoundedCornerShape(19.dp)
                                        )
                                        .clickable {
                                            sensitivity = preset
                                            prefs.privacyShieldSensitivity = preset.name
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = preset.label,
                                        fontSize = 13.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) Color(0xFF0A0B10) else if (isDark) Color.White else colors.textDark
                                    )
                                }
                            }
                        }
                    }
                }

                // Controls Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidButton(
                        onClick = { detector.recalibrate() },
                        enabled = telemetry.isRunning,
                        modifier = Modifier.weight(1f),
                        height = 46.dp,
                        cornerRadius = 23.dp
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = if (isDark) Color.White else colors.textDark,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Recalibrate",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color.White else colors.textDark
                        )
                    }

                    LiquidButton(
                        onClick = {
                            if (telemetry.isRunning) {
                                detector.stop()
                            } else if (hasCameraPerm) {
                                detector.start(lifecycleOwner)
                            } else {
                                showDisclosure = true
                            }
                        },
                        isPrimaryGold = !telemetry.isRunning,
                        modifier = Modifier.weight(1f),
                        height = 46.dp,
                        cornerRadius = 23.dp
                    ) {
                        Text(
                            text = if (telemetry.isRunning) "Stop Test" else "Start Test",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (!telemetry.isRunning) Color(0xFF0A0B10) else if (isDark) Color.White else colors.textDark
                        )
                    }
                }
        }
    }

    if (showDisclosure) {
        AlertDialog(
            onDismissRequest = { showDisclosure = false },
            containerColor = if (isDark) Color(0xFF14161D) else Color.White,
            title = {
                Text(
                    "Camera Privacy Notice",
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color.White else colors.textDark
                )
            },
            text = {
                Text(
                    "Privacy Shield uses your front camera strictly on-device to check head angle and eye state. No photos, videos, or frames are ever saved or sent over the internet.",
                    fontSize = 13.5.sp,
                    color = if (isDark) Color(0xFFC4C4CC) else colors.textMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDisclosure = false
                        permLauncher.launch(Manifest.permission.CAMERA)
                    }
                ) {
                    Text("Continue", color = Color(0xFFEEBD45), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisclosure = false }) {
                    Text("Not Now", color = if (isDark) Color(0xFFC4C4CC) else colors.textMuted)
                }
            }
        )
    }
}

@Composable
private fun AngleGaugeRow(
    label: String,
    delta: Float,
    raw: Float,
    limit: Float,
    isDark: Boolean
) {
    val over = abs(delta) >= limit
    val accent = if (over) Color(0xFFFF3B30) else Color(0xFF30D158)
    val fraction = (abs(delta) / (limit * 1.6f)).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                color = if (isDark) Color(0xFFC4C4CC) else Color(0xFF4B5563)
            )
            Text(
                text = "Δ ${"%.1f".format(delta)}° (raw ${"%.1f".format(raw)}°)",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(CircleShape)
                .background(if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(accent)
            )
        }
    }
}

@Composable
private fun EyeProbPill(
    label: String,
    prob: Float,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val known = prob >= 0f
    val pct = if (known) "${(prob * 100).toInt()}%" else "—"
    val color = when {
        !known -> Color(0xFF8E8E93)
        prob < 0.25f -> Color(0xFFFF3B30)
        else -> Color(0xFF30D158)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = 0.12f))
            .border(0.7.dp, color.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(vertical = 10.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = if (isDark) Color(0xFFC4C4CC) else Color(0xFF4B5563)
        )
        Text(
            text = pct,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}
