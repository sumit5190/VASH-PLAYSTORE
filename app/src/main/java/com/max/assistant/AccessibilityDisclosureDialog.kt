package com.max.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val AdBg = Color(0xFF0A0E17)
private val AdCard = Color(0xFF121826)
private val AdGold = Color(0xFFF3C64F)
private val AdGreen = Color(0xFF34D399)
private val AdText = Color(0xFFF8FAFC)
private val AdMuted = Color(0xFF94A3B8)

/**
 * Google Play User Data & Accessibility API Policy Compliant Prominent Disclosure.
 * Must be displayed and explicitly accepted before opening Android Accessibility Settings.
 */
@Composable
fun AccessibilityProminentDisclosureDialog(
    onAgree: () -> Unit,
    onDecline: () -> Unit
) {
    Dialog(
        onDismissRequest = onDecline,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .background(AdBg, RoundedCornerShape(24.dp))
                .border(1.dp, AdGold.copy(alpha = 0.40f), RoundedCornerShape(24.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .background(AdGold.copy(alpha = 0.14f), CircleShape)
                        .border(1.dp, AdGold.copy(alpha = 0.40f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccessibilityNew,
                        contentDescription = null,
                        tint = AdGold,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = "Accessibility Service Disclosure",
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AdText
                    )
                    Text(
                        text = "Required before enabling Vash AI Voice Control",
                        fontSize = 11.5.sp,
                        color = AdGold
                    )
                }
            }

            Text(
                text = "Vash AI requests the Android AccessibilityService API only to perform hands-free voice commands that you explicitly ask for.",
                fontSize = 12.5.sp,
                color = AdText.copy(alpha = 0.92f),
                lineHeight = 18.sp
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AdCard, RoundedCornerShape(14.dp))
                    .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DisclosureBullet("What data is accessed: Visible on-screen text and UI elements only while executing your active voice command.")
                DisclosureBullet("Why it is needed: To tap buttons, scroll screens, navigate apps, and type messages hands-free when requested by you.")
                DisclosureBullet("What we never do: We do NOT record call audio, do NOT change device settings without your permission, do NOT prevent uninstall/disable, and do NOT collect, store, or sell personal screen data.")
            }

            Text(
                text = "By tapping \"Agree & Continue\", you consent to Vash AI using the AccessibilityService API as described above. You can disable it anytime in Android Settings.",
                fontSize = 11.sp,
                color = AdMuted,
                lineHeight = 16.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                ) {
                    Text("Decline", color = AdText, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                }
                Button(
                    onClick = onAgree,
                    modifier = Modifier.weight(1.3f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AdGold, contentColor = AdBg)
                ) {
                    Text("Agree & Continue", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
            }
        }
    }
}

@Composable
private fun DisclosureBullet(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = AdGreen,
            modifier = Modifier.size(15.dp).padding(top = 2.dp)
        )
        Text(
            text = text,
            fontSize = 12.sp,
            color = AdText.copy(alpha = 0.88f),
            lineHeight = 16.5.sp
        )
    }
}
