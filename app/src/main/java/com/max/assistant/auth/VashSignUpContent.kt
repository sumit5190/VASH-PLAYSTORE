package com.max.assistant.auth

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun VashSignUpContent(
    name: String,
    email: String,
    password: String,
    passwordVisible: Boolean,
    isLoading: Boolean,
    errorMsg: String?,
    infoMsg: String?,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePassword: () -> Unit,
    onSignUpClick: () -> Unit,
    onGoogleClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        VashCleanInputField(
            value = name,
            onValueChange = onNameChange,
            placeholder = "Full name",
            leadingIcon = Icons.Outlined.PersonOutline,
            keyboardType = KeyboardType.Text
        )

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
            placeholder = "Password (min 6 characters)",
            leadingIcon = Icons.Outlined.Lock,
            keyboardType = KeyboardType.Password,
            isPassword = true,
            passwordVisible = passwordVisible,
            onTogglePassword = onTogglePassword
        )

        VashStatusMessage(errorMsg = errorMsg, infoMsg = infoMsg)

        Spacer(Modifier.height(2.dp))

        VashPrimaryButton(
            label = "Create account",
            isLoading = isLoading,
            onClick = onSignUpClick
        )

        VashMinimalDivider()

        VashGoogleSlateButton(
            enabled = !isLoading,
            onClick = onGoogleClick
        )
    }
}
