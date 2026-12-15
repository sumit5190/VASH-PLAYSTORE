package com.max.assistant.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.AppFontFamily

@Composable
fun VashLoginContent(
    email: String,
    password: String,
    passwordVisible: Boolean,
    rememberMe: Boolean,
    isLoading: Boolean,
    errorMsg: String?,
    infoMsg: String?,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePassword: () -> Unit,
    onToggleRememberMe: () -> Unit,
    onForgotPassword: () -> Unit,
    onLoginClick: () -> Unit,
    onGoogleClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        VashCleanInputField(
            value = email,
            onValueChange = onEmailChange,
            placeholder = "Email address",
            leadingIcon = Icons.Outlined.Email,
            keyboardType = KeyboardType.Email
        )

        VashCleanInputField(
            value = password,
            onValueChange = onPasswordChange,
            placeholder = "Password",
            leadingIcon = Icons.Outlined.Lock,
            keyboardType = KeyboardType.Password,
            isPassword = true,
            passwordVisible = passwordVisible,
            onTogglePassword = onTogglePassword
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.clickable { onToggleRememberMe() }
            ) {
                Box(
                    modifier = Modifier
                        .size(17.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (rememberMe) VashAuthColors.Champagne else VashAuthColors.GlassField)
                        .border(
                            0.9.dp,
                            if (rememberMe) VashAuthColors.Champagne else VashAuthColors.Hairline,
                            RoundedCornerShape(5.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (rememberMe) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = VashAuthColors.PureBlack,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Text(
                    text = "Keep me signed in",
                    fontFamily = AppFontFamily,
                    fontSize = 12.sp,
                    color = VashAuthColors.SoftGrey
                )
            }

            Text(
                text = "Forgot password?",
                fontFamily = AppFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = VashAuthColors.Champagne,
                modifier = Modifier.clickable(enabled = !isLoading) { onForgotPassword() }
            )
        }

        VashStatusMessage(errorMsg = errorMsg, infoMsg = infoMsg)

        Spacer(Modifier.height(2.dp))

        VashPrimaryButton(
            label = "Sign in",
            isLoading = isLoading,
            onClick = onLoginClick
        )

        VashMinimalDivider()

        VashGoogleSlateButton(
            enabled = !isLoading,
            onClick = onGoogleClick
        )
    }
}
