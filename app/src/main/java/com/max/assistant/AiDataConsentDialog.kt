package com.max.assistant

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val AiBg = Color(0xFF0A0E17)
private val AiCard = Color(0xFF121826)
private val AiGold = Color(0xFFF3C64F)
private val AiGreen = Color(0xFF34D399)
private val AiAmber = Color(0xFFFBBF24)
private val AiText = Color(0xFFF8FAFC)
private val AiMuted = Color(0xFFCBD5E1)

/**
 * Full-screen scrollable AI Data Processing Consent screen.
 * Must be explicitly accepted before voice audio, camera photos, or screen text/screenshots
 * are sent to Google Gemini APIs. Back button declines (never grants consent).
 */
@Composable
fun AiDataConsentDialog(
    onAgree: () -> Unit,
    onDecline: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val scrollState = rememberScrollState()

    Dialog(
        onDismissRequest = { /* Back is handled via BackHandler as decline */ },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(enabled = true) {
            onDecline()
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AiBg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .background(AiGold.copy(alpha = 0.14f), CircleShape)
                            .border(1.dp, AiGold.copy(alpha = 0.45f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = AiGold,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Data Processing Consent",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = AiText
                        )
                        Text(
                            text = "Required before using Google Gemini AI",
                            fontSize = 13.sp,
                            color = AiGold
                        )
                    }
                }

                Text(
                    text = "Vash AI uses Google Gemini APIs to answer questions, process voice commands, and analyze images or screen content when you request it.",
                    fontSize = 14.5.sp,
                    color = AiText,
                    lineHeight = 21.sp
                )

                AiConsentCard(
                    title = "Data Sent to Google Gemini APIs",
                    iconTint = AiAmber,
                    bullets = listOf(
                        "Voice audio streamed during active voice conversations",
                        "Text messages & chat history context included with your prompt",
                        "Camera photos / images only when you ask to analyze a photo or scene",
                        "Visible screen text, foreground app name & screenshots only when you accept Accessibility disclosure and ask to read/analyze your screen",
                        "User-saved local memory facts & spoken contact names needed to answer your command",
                        "Approximate/precise location coordinates are sent to OpenWeatherMap for weather and Maps intents when requested (not bulk-uploaded to Gemini)"
                    )
                )

                AiConsentCard(
                    title = "Data Stored on Device & Server",
                    iconTint = AiGreen,
                    bullets = listOf(
                        "On your device (SQLite): Conversation chat history (including summarized screen/image replies), reminders, and saved memories until you clear them or uninstall",
                        "On Vash AI servers: Google Sign-In account ID/email/name, device ID/model, app version, preferences, subscription status, credit counters, help requests, and AI response reports",
                        "We do NOT sell your personal data. Every AI reply includes a \"Report response\" option."
                    )
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AiCard, RoundedCornerShape(14.dp))
                        .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "If You Decline",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AiText
                    )
                    Text(
                        text = "Vash AI will NOT send voice audio, camera photos, screen text, or chat prompts to Google Gemini. You can still manage your account, view plans, or accept later when you want to use AI features.",
                        fontSize = 13.5.sp,
                        color = AiMuted,
                        lineHeight = 19.5.sp
                    )
                }

                Row(
                    modifier = Modifier
                        .clickable {
                            runCatching { uriHandler.openUri(AppConfig.PRIVACY_POLICY_URL) }
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Read our Privacy Policy",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AiGold,
                        textDecoration = TextDecoration.Underline
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = AiGold,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AiCard)
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "By tapping \"I Agree\", you consent to Vash AI sending the requested voice, text, camera, or screen data to Google Gemini APIs. Pressing Back does NOT grant consent.",
                    fontSize = 12.5.sp,
                    color = AiMuted,
                    lineHeight = 17.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDecline,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
                    ) {
                        Text("No Thanks", color = AiText, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                    }
                    Button(
                        onClick = onAgree,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AiGold, contentColor = AiBg)
                    ) {
                        Text("I Agree", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiConsentCard(
    title: String,
    iconTint: Color,
    bullets: List<String>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AiCard, RoundedCornerShape(14.dp))
            .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = AiText)
        bullets.forEach { bullet ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp).padding(top = 2.dp)
                )
                Text(text = bullet, fontSize = 13.5.sp, color = AiText.copy(alpha = 0.94f), lineHeight = 19.sp)
            }
        }
    }
}
