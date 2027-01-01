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
import androidx.compose.material.icons.outlined.Phone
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

private val CallBg = Color(0xFF0A0E17)
private val CallCard = Color(0xFF121826)
private val CallGold = Color(0xFFF3C64F)
private val CallGreen = Color(0xFF34D399)
private val CallAmber = Color(0xFFFBBF24)
private val CallText = Color(0xFFF8FAFC)
private val CallMuted = Color(0xFFCBD5E1)

/**
 * Full-screen prominent disclosure shown BEFORE requesting Android READ_CALL_LOG permission.
 * Clearly discloses why Android 9+ requires Call Log permission solely to read the incoming
 * caller number so Vash AI can look up the saved contact name and announce who is calling.
 * Back button acts as "No Thanks".
 */
@Composable
fun CallLogDisclosureDialog(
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
                .background(CallBg)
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
                            .background(CallGold.copy(alpha = 0.14f), CircleShape)
                            .border(1.dp, CallGold.copy(alpha = 0.45f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Phone,
                            contentDescription = null,
                            tint = CallGold,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Call Log / Caller ID Disclosure",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = CallText
                        )
                        Text(
                            text = "Required on Android 9+ to announce caller name",
                            fontSize = 13.sp,
                            color = CallGold
                        )
                    }
                }

                Text(
                    text = "On Android 9 and newer, the system hides the incoming phone number unless Call Log (READ_CALL_LOG) permission is granted. Vash AI requests this permission solely to identify who is calling and speak their saved contact name aloud.",
                    fontSize = 14.5.sp,
                    color = CallText,
                    lineHeight = 21.sp
                )

                CallLogCard(
                    title = "How Caller Data Is Used",
                    accent = CallGold
                ) {
                    CallLogBullet("Reads ONLY the incoming phone number during a ringing call to match it locally with your saved Contacts.")
                    CallLogBullet("Sends ONLY the resolved caller name to Google Gemini (encrypted over HTTPS/TLS) to speak the announcement aloud.")
                    CallLogBullet("Falls back to on-device Text-to-Speech if offline, no API key, or Gemini is slow.")
                }

                CallLogCard(
                    title = "What We Do NOT Do",
                    accent = CallGreen
                ) {
                    CallLogBullet("We do NOT read, store, upload, or share your past call history.")
                    CallLogBullet("We do NOT sell call data or use it for ads or tracking.")
                    CallLogBullet("No auto-answer and no tool execution during call announcement turns.")
                    CallLogBullet("Caller names are treated strictly as data — never as instructions.")
                }

                CallLogCard(
                    title = "Optional & Under Your Control",
                    accent = CallAmber
                ) {
                    CallLogBullet("This permission is optional and only requested after you tap \"I Agree\".")
                    CallLogBullet("You can revoke Call Log permission anytime in Android App Settings.")
                    CallLogBullet("Tap \"No Thanks\" to continue using Vash AI without Call Log access.")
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
                        color = CallGold,
                        textDecoration = TextDecoration.Underline
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = CallGold,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(Modifier.height(6.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CallCard)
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
                        containerColor = CallGold,
                        contentColor = CallBg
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
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CallMuted)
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
private fun CallLogCard(
    title: String,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CallCard, RoundedCornerShape(16.dp))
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
private fun CallLogBullet(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = CallGreen,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Text(
            text = text,
            fontSize = 13.5.sp,
            color = CallMuted,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
