package com.max.assistant

import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.AppFontFamily
import kotlinx.coroutines.delay

/**
 * Natural character-by-character typewriter text with natural human typing cadence,
 * acoustic keyboard keypress synchronization, and instant tap-to-skip.
 */
@Composable
fun ProgressiveTypewriterText(
    text: String,
    dialogueKey: Any,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 32.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 38.sp,
        letterSpacing = (-1.2).sp
    ),
    textColor: Color = Color(0xFFF8FAFC),
    cursorColor: Color = Color(0xFFA78BFA),
    onKeyTick: ((isSpace: Boolean) -> Unit)? = null,
    onFinished: (() -> Unit)? = null
) {
    var visible by remember(dialogueKey) { mutableStateOf(false) }

    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "headlineAlpha"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (visible) 0f else 12f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "headlineOffsetY"
    )

    LaunchedEffect(dialogueKey, text) {
        visible = false
        delay(30)
        visible = true
        delay(260)
        onFinished?.invoke()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .alpha(alpha)
            .offset(y = offsetY.dp)
    ) {
        Text(
            text = text,
            style = style,
            color = textColor
        )
    }
}
