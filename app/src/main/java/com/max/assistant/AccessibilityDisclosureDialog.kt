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
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenInNew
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

private val AdBg = Color(0xFF0A0E17)
private val AdCard = Color(0xFF121826)
private val AdGold = Color(0xFFF3C64F)
private val AdGreen = Color(0xFF34D399)
private val AdAmber = Color(0xFFFBBF24)
private val AdText = Color(0xFFF8FAFC)
private val AdMuted = Color(0xFFCBD5E1)

/**
 * Full-screen scrollable Prominent Disclosure for Google Play AccessibilityService API policy.
 * - Cannot be dismissed by tapping outside or auto-dismissed.
 * - Pressing Back triggers onDecline (Back is NEVER consent).
 * - Must explicitly tap "I Agree" before AccessibilityService is allowed to read/act
 *   or before opening Android Accessibility Settings.
 */
@Composable
fun AccessibilityProminentDisclosureDialog(
    onAgree: () -> Unit,
    onDecline: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val scrollState = rememberScrollState()

    Dialog(
        onDismissRequest = { /* Back is handled via BackHandler as decline; outside taps do nothing */ },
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
                .background(AdBg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Scrollable disclosure content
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
                            .background(AdGold.copy(alpha = 0.14f), CircleShape)
                            .border(1.dp, AdGold.copy(alpha = 0.45f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccessibilityNew,
                            contentDescription = null,
                            tint = AdGold,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Accessibility Service Disclosure",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = AdText
                        )
                        Text(
                            text = "Optional feature — Off by default",
                            fontSize = 13.sp,
                            color = AdGold
                        )
                    }
                }

                Text(
                    text = "Vash AI is a voice assistant app (it is NOT a disability accessibility tool). To run hands-free UI actions when you explicitly ask, Vash AI requests permission to use the Android AccessibilityService API.",
                    fontSize = 14.5.sp,
                    color = AdText,
                    lineHeight = 21.sp
                )

                DisclosureSectionCard(
                    title = "Features That Use AccessibilityService",
                    bullets = listOf(
                        "Reading visible screen text aloud or summarizing what is on screen",
                        "Tapping buttons, scrolling lists, swiping screens, and typing text in apps you ask to control (such as WhatsApp, YouTube, Spotify, or Chrome)",
                        "Clicking in-call answer, decline, or speaker controls when you command it",
                        "Triggering system buttons: Back, Home, Recents, Notifications, Quick Settings, and Screenshot"
                    )
                )

                DisclosureSectionCard(
                    title = "Data Accessed When You Run a Command",
                    iconTint = AdAmber,
                    bullets = listOf(
                        "Visible on-screen text and UI control labels/bounds",
                        "Active foreground app name (package name)",
                        "On-screen screenshots when you ask to analyze the screen",
                        "Because this reads what is currently displayed, accessed content may incidentally include messages, contacts, notifications, or visible payment details"
                    )
                )

                DisclosureSectionCard(
                    title = "How Data Is Shared & Stored",
                    iconTint = AdAmber,
                    bullets = listOf(
                        "Shared with Google Gemini APIs: When you ask Vash AI to read or analyze your screen, visible screen text and/or screenshots are sent to Google Gemini APIs solely to generate your response.",
                        "Saved locally on your device: Your conversation chat history (which may include summarized screen content) is stored locally on your device until you clear history or delete your account.",
                        "Vash AI does NOT sell your screen data, does NOT record call audio, does NOT prevent uninstalling or disabling the service, and does NOT execute background actions without your consent."
                    )
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AdCard, RoundedCornerShape(14.dp))
                        .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = AdGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "If You Decline (or Turn It Off)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AdText
                        )
                    }
                    Text(
                        text = "Without your saved consent, the AccessibilityService reads and does nothing. You can still use voice & text chat, flashlight, web search, alarms, reminders, weather, and phone dialer features. You can withdraw consent or disable the service anytime in Android Settings.",
                        fontSize = 13.5.sp,
                        color = AdMuted,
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
                        color = AdGold,
                        textDecoration = TextDecoration.Underline
                    )
                    Icon(
                        imageVector = Icons.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = AdGold,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Pinned bottom consent action bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AdCard)
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "By tapping \"I Agree\", you consent to Vash AI accessing and processing the data described above via Android's AccessibilityService API. Pressing Back does NOT grant consent.",
                    fontSize = 12.5.sp,
                    color = AdMuted,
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
                        Text(
                            text = "No Thanks",
                            color = AdText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp
                        )
                    }
                    Button(
                        onClick = onAgree,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AdGold,
                            contentColor = AdBg
                        )
                    ) {
                        Text(
                            text = "I Agree",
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
private fun DisclosureSectionCard(
    title: String,
    bullets: List<String>,
    iconTint: Color = AdGreen
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AdCard, RoundedCornerShape(14.dp))
            .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = AdText
        )
        bullets.forEach { bullet ->
            DisclosureBullet(text = bullet, iconTint = iconTint)
        }
    }
}

@Composable
private fun DisclosureBullet(text: String, iconTint: Color = AdGreen) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier
                .size(16.dp)
                .padding(top = 2.dp)
        )
        Text(
            text = text,
            fontSize = 13.5.sp,
            color = AdText.copy(alpha = 0.94f),
            lineHeight = 19.sp
        )
    }
}

