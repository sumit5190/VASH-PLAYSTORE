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
import androidx.compose.material.icons.outlined.PhotoLibrary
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

private val GalBg = Color(0xFF0A0E17)
private val GalCard = Color(0xFF121826)
private val GalGold = Color(0xFFF3C64F)
private val GalGreen = Color(0xFF34D399)
private val GalAmber = Color(0xFFFBBF24)
private val GalText = Color(0xFFF8FAFC)
private val GalMuted = Color(0xFFCBD5E1)

/**
 * Full-screen prominent disclosure shown BEFORE requesting Android READ_MEDIA_IMAGES /
 * READ_EXTERNAL_STORAGE permission for Smart Gallery AI photo search and album creation.
 * Back button acts as "No Thanks".
 */
@Composable
fun GalleryDisclosureDialog(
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
                .background(GalBg)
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
                            .background(GalGold.copy(alpha = 0.14f), CircleShape)
                            .border(1.dp, GalGold.copy(alpha = 0.45f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            tint = GalGold,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Photos / Gallery Disclosure",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = GalText
                        )
                        Text(
                            text = "Smart Gallery AI Search & Album Creation",
                            fontSize = 13.sp,
                            color = GalGold
                        )
                    }
                }

                Text(
                    text = "Vash AI requests Photos & Media permission (READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE) ONLY when you ask it to search your gallery by description (e.g., \"black shirt photos\") and group matching photos into an album.",
                    fontSize = 14.5.sp,
                    color = GalText,
                    lineHeight = 21.sp
                )

                GalleryCard(
                    title = "What Happens When You Search",
                    accent = GalGold
                ) {
                    GalleryBullet("Only when you trigger a photo search, Vash AI creates small resized thumbnails of your recent photos (up to 120 newest).")
                    GalleryBullet("Those thumbnails are sent to Google Gemini Vision (encrypted over HTTPS/TLS) solely to identify which photos match your description.")
                    GalleryBullet("Matching photos are copied locally into a new Gallery folder: Pictures/Vash - <your search>.")
                }

                GalleryCard(
                    title = "Privacy & Safety Protections",
                    accent = GalGreen
                ) {
                    GalleryBullet("Vash AI never scans your gallery in the background without your command.")
                    GalleryBullet("Your original photos are never deleted, modified, or sold.")
                    GalleryBullet("Thumbnails are sent ephemerally to match your query and are not used for ads or tracking.")
                }

                GalleryCard(
                    title = "Optional & Under Your Control",
                    accent = GalAmber
                ) {
                    GalleryBullet("This feature is optional and only activates after you tap \"I Agree\" and grant Photos permission.")
                    GalleryBullet("You can revoke Photos permission anytime in Android App Settings.")
                    GalleryBullet("Tap \"No Thanks\" to continue using Vash AI without Gallery AI search.")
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
                        color = GalGold,
                        textDecoration = TextDecoration.Underline
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = GalGold,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(Modifier.height(6.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GalCard)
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
                        containerColor = GalGold,
                        contentColor = GalBg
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
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GalMuted)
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
private fun GalleryCard(
    title: String,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(GalCard, RoundedCornerShape(16.dp))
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
private fun GalleryBullet(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = GalGreen,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Text(
            text = text,
            fontSize = 13.5.sp,
            color = GalMuted,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
