package com.max.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.GoogleGIcon
import com.max.assistant.theme.LocalAppColors
import com.max.assistant.theme.YouTubeIcon

/**
 * Bottom sheet for configuring the Google Gemini API Key.
 * Contains masked input, visibility toggle, gold "Save key" button,
 * and "YouTube guide" / "Get API key" LiquidButtons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiApiKeyBottomSheet(
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    showKey: Boolean,
    onToggleShowKey: () -> Unit,
    apiSaved: Boolean,
    hasSavedKey: Boolean,
    onWatchYouTube: () -> Unit,
    onOpenAiStudio: () -> Unit,
    onSaveKey: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val iconBlue = Color(0xFF0A7CFF)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isDark) Color(0xFF101218) else Color(0xFFF6F7FB),
        contentColor = if (isDark) Color.White else colors.textDark,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    lerp(iconBlue, Color.White, 0.16f),
                                    iconBlue,
                                    lerp(iconBlue, Color.Black, 0.18f)
                                )
                            )
                        )
                        .border(0.6.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gemini API Key",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color.White else colors.textDark
                    )
                    Text(
                        text = if (hasSavedKey) "Connected • Powers voice, screen & vision" else "Required to power Vash AI",
                        fontSize = 12.5.sp,
                        color = if (hasSavedKey) Color(0xFF30D158) else if (isDark) Color(0xFFC4C4CC) else colors.textMuted
                    )
                }
            }

            // Masked API key glass input
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                cornerRadius = 18.dp,
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (apiKey.isEmpty()) {
                            Text(
                                text = "Paste your AIza... key",
                                fontSize = 14.5.sp,
                                color = if (isDark) Color(0xFFC4C4CC).copy(alpha = 0.55f) else colors.textMuted
                            )
                        }
                        BasicTextField(
                            value = apiKey,
                            onValueChange = onApiKeyChange,
                            singleLine = true,
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            textStyle = TextStyle(
                                fontSize = 14.5.sp,
                                color = if (isDark) Color.White else colors.textDark
                            ),
                            cursorBrush = SolidColor(Color(0xFFEEBD45)),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleShowKey),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showKey) "Hide key" else "Show key",
                            tint = if (isDark) Color(0xFFC4C4CC) else colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (apiKey.trim().startsWith("sk-")) {
                Text(
                    text = "Yeh OpenRouter/OpenAI key (sk-...) lag rahi hai. Yahan Google Gemini API key dalein (AI Studio se).",
                    fontSize = 12.sp,
                    color = Color(0xFFFF5252),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // Gold Save key button
            LiquidButton(
                onClick = onSaveKey,
                isPrimaryGold = true,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
                cornerRadius = 24.dp
            ) {
                Text(
                    text = if (apiSaved) "Saved" else "Save key",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0A0B10)
                )
            }

            // Secondary action row: YouTube guide & Get API key
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LiquidButton(
                    onClick = onWatchYouTube,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                    cornerRadius = 22.dp
                ) {
                    YouTubeIcon(modifier = Modifier.size(width = 18.dp, height = 13.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "YouTube guide",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color.White else colors.textDark,
                        maxLines = 1
                    )
                }

                LiquidButton(
                    onClick = onOpenAiStudio,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                    cornerRadius = 22.dp
                ) {
                    GoogleGIcon(modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Get API key",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color.White else colors.textDark,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
