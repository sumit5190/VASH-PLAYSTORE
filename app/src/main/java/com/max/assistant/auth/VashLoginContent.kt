package com.max.assistant.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.AppFontFamily

@Composable
fun VashLoginContent(
    isLoading: Boolean,
    errorMsg: String?,
    infoMsg: String?,
    onGoogleClick: () -> Unit,
    onTermsClick: () -> Unit,
    onPrivacyClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Eyebrow badge + editorial sheet heading
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(VashAuthColors.Champagne.copy(alpha = 0.12f))
                    .border(0.7.dp, VashAuthColors.Champagne.copy(alpha = 0.35f), RoundedCornerShape(100.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "GOOGLE ACCOUNT ACCESS",
                    fontFamily = AppFontFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = VashAuthColors.Champagne,
                    letterSpacing = 1.3.sp
                )
            }

            Text(
                text = "Sign in to continue",
                fontFamily = AppFontFamily,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = VashAuthColors.Ivory,
                letterSpacing = (-0.4).sp
            )

            Text(
                text = "Use your Google account for instant, password-free access across your assistant.",
                fontFamily = AppFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 17.5.sp,
                color = VashAuthColors.SoftGrey
            )
        }

        VashFeatureHighlightList()

        VashStatusMessage(errorMsg = errorMsg, infoMsg = infoMsg)

        VashGoogleHeroButton(
            isLoading = isLoading,
            onClick = onGoogleClick
        )

        VashTrustFooter(
            onTermsClick = onTermsClick,
            onPrivacyClick = onPrivacyClick
        )
    }
}
