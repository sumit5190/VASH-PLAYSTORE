package com.max.assistant

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.max.assistant.theme.LocalAppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shared premium Liquid Glass popup dialog matching ProfileLogoutDialog:
 * - Real FLAG_BLUR_BEHIND on Android 12+ with 45% dim (darker fallback on older Android)
 * - 28dp translucent glass card with brighter top border & soft top sheen
 * - Spring scale entry from 0.92f + fade (respects Reduce Motion)
 * - Liquid elastic pill buttons
 */
@Composable
fun LiquidGlassDialog(
    title: String,
    icon: ImageVector? = null,
    accentColor: Color? = null,
    message: String? = null,
    confirmText: String = "OK",
    cancelText: String? = null,
    confirmGradient: List<Color>? = null,
    confirmTextColor: Color? = null,
    isLoading: Boolean = false,
    dismissOnClickOutside: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    bodyContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reduceMotion = Motion.isReduceMotion()
    val scope = rememberCoroutineScope()

    val goldAccent = if (isDark) Color(0xFFD4AF37) else Color(0xFFB5891C)
    val accent = accentColor ?: goldAccent
    val cardShape = RoundedCornerShape(28.dp)

    val resolvedConfirmBrush = confirmGradient ?: listOf(
        Color(0xFFF3D98B),
        Color(0xFFD4AF37),
        Color(0xFFB08A1E)
    )
    val resolvedConfirmTextColor = confirmTextColor ?: Color(0xFF0A0B10)

    var visible by remember { mutableStateOf(reduceMotion) }
    var exiting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!reduceMotion) visible = true
    }

    fun dismissWithExit(after: () -> Unit) {
        if (isLoading) return
        if (reduceMotion) {
            after()
            return
        }
        if (exiting) return
        exiting = true
        visible = false
        scope.launch {
            delay(130L)
            after()
        }
    }

    Dialog(
        onDismissRequest = { if (!isLoading) dismissWithExit(onDismiss) },
        properties = DialogProperties(
            dismissOnBackPress = !isLoading,
            dismissOnClickOutside = !isLoading && dismissOnClickOutside,
            usePlatformDefaultWidth = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val isBlurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        DisposableEffect(dialogWindow) {
            dialogWindow?.let { win ->
                if (isBlurSupported) {
                    runCatching {
                        win.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                        win.attributes = win.attributes.apply {
                            blurBehindRadius = 44
                        }
                    }
                    win.setDimAmount(0.45f)
                } else {
                    win.setDimAmount(0.72f)
                }
            }
            onDispose {}
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isBlurSupported) Color.Black.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.30f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { if (dismissOnClickOutside) dismissWithExit(onDismiss) }
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = if (reduceMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(180)) + scaleIn(
                        initialScale = 0.92f,
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f)
                    )
                },
                exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(120)) + scaleOut(targetScale = 0.95f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = 24.dp,
                            shape = cardShape,
                            ambientColor = accent.copy(alpha = 0.24f),
                            spotColor = Color.Black.copy(alpha = 0.40f)
                        )
                        .clip(cardShape)
                        .background(
                            Brush.verticalGradient(
                                if (isDark) listOf(Color(0xDC1B1F29), Color(0xD410131B), Color(0xDC0B0D14))
                                else listOf(Color(0xF0FFFFFF), Color(0xE8F8F6F0))
                            ),
                            cardShape
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (isDark) 0.48f else 0.92f),
                                    accent.copy(alpha = 0.42f),
                                    Color.White.copy(alpha = if (isDark) 0.10f else 0.45f)
                                )
                            ),
                            shape = cardShape
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                    // Soft top glass sheen highlight
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(28.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = if (isDark) 0.15f else 0.45f), Color.Transparent)
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 22.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (icon != null) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(accent.copy(alpha = 0.24f), accent.copy(alpha = 0.10f))
                                        ),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .border(
                                        1.dp,
                                        Brush.verticalGradient(
                                            listOf(Color.White.copy(alpha = 0.36f), accent.copy(alpha = 0.55f))
                                        ),
                                        RoundedCornerShape(16.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = title,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isDark) Color(0xFFF8F6F1) else Color(0xFF0F172A),
                                textAlign = TextAlign.Center
                            )
                            if (!message.isNullOrBlank()) {
                                Text(
                                    text = message,
                                    fontSize = 13.sp,
                                    lineHeight = 18.5.sp,
                                    textAlign = TextAlign.Center,
                                    color = if (isDark) Color(0xFFB8C0CC) else Color(0xFF475569)
                                )
                            }
                            if (bodyContent != null) {
                                bodyContent()
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (cancelText != null) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .liquidGlassElastic(
                                            shape = RoundedCornerShape(100.dp),
                                            intensity = LiquidGlassElasticIntensity.MEDIUM,
                                            glowColor = Color.White
                                        )
                                        .clip(RoundedCornerShape(100.dp))
                                        .background(
                                            Brush.verticalGradient(
                                                if (isDark) listOf(Color(0x24FFFFFF), Color(0x10FFFFFF))
                                                else listOf(Color(0xCCFFFFFF), Color(0x99ECEFF4))
                                            ),
                                            RoundedCornerShape(100.dp)
                                        )
                                        .border(
                                            1.dp,
                                            Brush.verticalGradient(
                                                listOf(
                                                    Color.White.copy(alpha = if (isDark) 0.36f else 0.90f),
                                                    Color.White.copy(alpha = if (isDark) 0.12f else 0.45f)
                                                )
                                            ),
                                            RoundedCornerShape(100.dp)
                                        )
                                        .clickable(enabled = !isLoading) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            SoftSwitchSound.playTap(context, withHaptic = false)
                                            dismissWithExit(onDismiss)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = cancelText,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isDark) Color(0xFFE5E7EB) else Color(0xFF334155)
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .liquidGlassElastic(
                                        shape = RoundedCornerShape(100.dp),
                                        intensity = LiquidGlassElasticIntensity.MEDIUM,
                                        glowColor = accent
                                    )
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(
                                        Brush.verticalGradient(resolvedConfirmBrush),
                                        RoundedCornerShape(100.dp)
                                    )
                                    .border(
                                        1.dp,
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.55f),
                                                accent.copy(alpha = 0.35f)
                                            )
                                        ),
                                        RoundedCornerShape(100.dp)
                                    )
                                    .clickable(enabled = !isLoading) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        SoftSwitchSound.playTap(context, withHaptic = false)
                                        onConfirm()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = resolvedConfirmTextColor
                                    )
                                } else {
                                    Text(
                                        text = confirmText,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = resolvedConfirmTextColor,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
