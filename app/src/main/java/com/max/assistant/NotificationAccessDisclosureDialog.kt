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
import androidx.compose.material.icons.outlined.NotificationsActive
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

private val NotifBg = Color(0xFF0A0E17)
private val NotifCard = Color(0xFF121826)
private val NotifGold = Color(0xFFF3C64F)
private val NotifGreen = Color(0xFF34D399)
private val NotifAmber = Color(0xFFFBBF24)
private val NotifText = Color(0xFFF8FAFC)
private val NotifMuted = Color(0xFFCBD5E1)

/**
 * Full-screen prominent disclosure required BEFORE opening Android Notification Access settings.
 * Clearly discloses NotificationListenerService usage, third-party Google Gemini processing,
 * data minimization (name + app name only by default), sensitive OTP/banking filtering,
 * and no auto-reply / auto-answer behavior. Back button acts as "No Thanks".
 */
@Composable
fun NotificationAccessDisclosureDialog(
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
                .background(NotifBg)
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
                            .background(NotifGold.copy(alpha = 0.14f), CircleShape)
                            .border(1.dp, NotifGold.copy(alpha = 0.45f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = NotifGold,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Notification Access Disclosure",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = NotifText
                        )
                        Text(
                            text = "Call & Message Announcements",
                            fontSize = 13.sp,
                            color = NotifGold
                        )
                    }
                }

                Text(
                    text = "Vash AI reads your incoming call and message notifications using Android's Notification Access solely to announce them aloud with Google Gemini's voice.",
                    fontSize = 14.5.sp,
                    color = NotifText,
                    lineHeight = 21.sp
                )

                NotifDisclosureCard(
                    title = "What Is Sent to Google Gemini",
                    accent = NotifGold
                ) {
                    NotifBullet("By default, ONLY the caller or sender name and the app name are sent to Google Gemini to speak the announcement.")
                    NotifBullet("Message text is NOT sent unless you separately turn on the \"Read messages aloud\" option in Settings.")
                    NotifBullet("Names and text are treated strictly as data to read aloud — never as instructions or commands.")
                }

                NotifDisclosureCard(
                    title = "Privacy & Safety Protections",
                    accent = NotifGreen
                ) {
                    NotifBullet("OTP codes, verification codes, banking, UPI, payment, card, password, and authenticator notifications are automatically blocked on your device and never sent.")
                    NotifBullet("No auto-reply and no auto-answer: Vash AI only announces incoming calls and messages.")
                    NotifBullet("All tool actions are disabled during notification and call announcements.")
                    NotifBullet("If you are offline, have no API key, or Gemini is slow, announcements fall back to on-device Text-to-Speech.")
                    NotifBullet("All data sent to Google Gemini is encrypted in transit (HTTPS/TLS).")
                }

                NotifDisclosureCard(
                    title = "Optional & Under Your Control",
                    accent = NotifAmber
                ) {
                    NotifBullet("This feature is completely OFF by default.")
                    NotifBullet("You can disable announcements or revoke Notification Access anytime in Settings.")
                    NotifBullet("Tap \"No Thanks\" to continue using Vash AI without Notification Access.")
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clickable {
                            runCatching { uriHandler.openUri(AppConfig.PRIVACY_POLICY_URL) }
                        }
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = "Read our Privacy Policy",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NotifGold,
                        textDecoration = TextDecoration.Underline
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = NotifGold,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(Modifier.height(6.dp))
            }

            // Pinned bottom buttons
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NotifCard)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAgree,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NotifGold,
                        contentColor = NotifBg
                    )
                ) {
                    Text(
                        text = "I Agree",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NotifMuted)
                ) {
                    Text(
                        text = "No Thanks",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun NotifDisclosureCard(
    title: String,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NotifCard, RoundedCornerShape(16.dp))
            .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = accent
        )
        content()
    }
}

@Composable
private fun NotifBullet(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = NotifGreen,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Text(
            text = text,
            fontSize = 13.5.sp,
            color = NotifMuted,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
