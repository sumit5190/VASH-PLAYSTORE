package com.max.assistant

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.max.assistant.theme.LightGoldNeon
import com.max.assistant.theme.LocalAppColors

/**
 * Pure black (#000000) background with three soft low-opacity radial glows:
 * gold top-left, blue right, violet bottom-left. Adapts cleanly for light theme.
 */
@Composable
fun LiquidGlassBackgroundGlows(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark

    // Transparent base so the app's shared LiquidGlassBackground wallpaper image shines through
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Top-left gold glow
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFF3C64F).copy(alpha = if (isDark) 0.11f else 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.08f, h * 0.10f),
                    radius = w * 0.78f
                )
            )

            // Right blue glow
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0A7CFF).copy(alpha = if (isDark) 0.11f else 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.96f, h * 0.44f),
                    radius = w * 0.72f
                )
            )

            // Bottom-left violet glow
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF8B5CF6).copy(alpha = if (isDark) 0.10f else 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.14f, h * 0.86f),
                    radius = w * 0.75f
                )
            )
        }
        content()
    }
}

/**
 * Reusable iOS-style liquid glass capsule/card surface.
 * Dark mode: vertical white gradient 14% -> 4% -> 9%, 1dp border white 36% -> 10%, soft shadow.
 * Light mode: frosted white surface with subtle border and shadow.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    pressed: Boolean = false,
    shadowElevation: Dp = 8.dp,
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalAppColors.current.isDark
    val shape = RoundedCornerShape(cornerRadius)
    val brighten = if (pressed) 0.05f else 0f

    val fillBrush = if (isDark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = (0.14f + brighten).coerceAtMost(0.26f)),
            0.52f to Color.White.copy(alpha = (0.04f + brighten * 0.6f).coerceAtMost(0.16f)),
            1f to Color.White.copy(alpha = (0.09f + brighten * 0.8f).coerceAtMost(0.22f))
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (pressed) 0.98f else 0.92f),
            0.55f to Color(0xFFF6F7FB).copy(alpha = if (pressed) 0.94f else 0.86f),
            1f to Color(0xFFEFF1F7).copy(alpha = if (pressed) 0.96f else 0.88f)
        )
    }

    val borderBrush = if (isDark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (pressed) 0.46f else 0.36f),
            0.6f to Color.White.copy(alpha = if (pressed) 0.22f else 0.16f),
            1f to Color.White.copy(alpha = if (pressed) 0.16f else 0.10f)
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White,
            1f to Color(0xFF000000).copy(alpha = 0.08f)
        )
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.08f),
                spotColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.12f)
            )
            .clip(shape)
            .background(brush = fillBrush, shape = shape)
            .border(width = 1.dp, brush = borderBrush, shape = shape),
        contentAlignment = contentAlignment,
        content = content
    )
}

/**
 * 44dp high fully rounded glass search bar.
 */
@Composable
fun LiquidSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search"
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp),
        cornerRadius = 22.dp,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search",
                tint = if (isDark) Color(0xFFC4C4CC).copy(alpha = 0.72f) else colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 15.sp,
                        color = if (isDark) Color(0xFFC4C4CC).copy(alpha = 0.62f) else colors.textMuted
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 15.sp,
                        color = if (isDark) Color.White else colors.textDark
                    ),
                    cursorBrush = SolidColor(Color(0xFFEEBD45)),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.10f))
                        .clickable { onQueryChange("") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Clear",
                        tint = if (isDark) Color.White else colors.textDark,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

/**
 * 40dp high segmented switch (Max | Nova) with spring-sliding pill.
 * Max = gold (#FFE7A0 -> #EEBD45, dark text)
 * Nova = violet (#8B5CF6 -> #6D35E0, white text)
 */
@Composable
fun LiquidSegmented(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    leftLabel: String = "Max",
    rightLabel: String = "Nova",
    rightLocked: Boolean = false
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(20.dp)
    val slideFraction by animateFloatAsState(
        targetValue = selectedIndex.coerceIn(0, 1).toFloat(),
        animationSpec = spring(
            dampingRatio = 0.68f,
            stiffness = 460f
        ),
        label = "segmented_slide"
    )

    val pillBrush = if (slideFraction < 0.5f) {
        Brush.horizontalGradient(listOf(Color(0xFFFFE7A0), Color(0xFFEEBD45)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFF8B5CF6), Color(0xFF6D35E0)))
    }

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
        cornerRadius = 20.dp,
        shadowElevation = 6.dp
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
        ) {
            val halfWidth = maxWidth / 2f
            val density = LocalDensity.current
            val offsetPx = with(density) { (halfWidth * slideFraction).toPx() }

            // Sliding active pill
            Box(
                modifier = Modifier
                    .width(halfWidth)
                    .fillMaxHeight()
                    .graphicsLayer { translationX = offsetPx }
                    .shadow(
                        elevation = 4.dp,
                        shape = RoundedCornerShape(17.dp),
                        ambientColor = if (slideFraction < 0.5f) Color(0xFFEEBD45).copy(alpha = 0.35f) else Color(0xFF8B5CF6).copy(alpha = 0.45f),
                        spotColor = if (slideFraction < 0.5f) Color(0xFFEEBD45).copy(alpha = 0.40f) else Color(0xFF8B5CF6).copy(alpha = 0.50f)
                    )
                    .clip(RoundedCornerShape(17.dp))
                    .background(pillBrush, RoundedCornerShape(17.dp))
                    .border(
                        width = 0.6.dp,
                        color = Color.White.copy(alpha = if (slideFraction < 0.5f) 0.55f else 0.32f),
                        shape = RoundedCornerShape(17.dp)
                    )
            )

            Row(modifier = Modifier.fillMaxSize()) {
                val leftActive = selectedIndex == 0
                val rightActive = selectedIndex == 1
                val leftTextColor by animateColorAsState(
                    targetValue = if (leftActive) Color(0xFF0A0B10) else if (isDark) Color.White.copy(alpha = 0.85f) else colors.textDark,
                    animationSpec = tween(200),
                    label = "seg_left_text"
                )
                val rightTextColor by animateColorAsState(
                    targetValue = if (rightActive) Color.White else if (isDark) Color.White.copy(alpha = 0.85f) else colors.textDark,
                    animationSpec = tween(200),
                    label = "seg_right_text"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(shape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(0)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = leftLabel,
                        fontSize = 14.5.sp,
                        fontWeight = if (leftActive) FontWeight.Bold else FontWeight.Medium,
                        color = leftTextColor
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(shape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(1)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = rightLabel,
                            fontSize = 14.5.sp,
                            fontWeight = if (rightActive) FontWeight.Bold else FontWeight.Medium,
                            color = rightTextColor
                        )
                        if (rightLocked && !rightActive) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = "Locked",
                                tint = Color(0xFFF3C64F).copy(alpha = 0.9f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 56dp high liquid glass capsule row with 34dp round glossy icon,
 * 16sp medium title, 15sp #C4C4CC value, chevron, and jelly spring press animation.
 */
@Composable
fun LiquidRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    value: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scaleX by animateFloatAsState(
        targetValue = if (pressed) 1.035f else 1f,
        animationSpec = spring(
            dampingRatio = if (pressed) 0.7f else 0.42f,
            stiffness = if (pressed) 680f else 340f
        ),
        label = "row_scale_x"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (pressed) 1.045f else 1f,
        animationSpec = spring(
            dampingRatio = if (pressed) 0.7f else 0.42f,
            stiffness = if (pressed) 680f else 340f
        ),
        label = "row_scale_y"
    )

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .liquidGlassElastic(
                shape = RoundedCornerShape(28.dp),
                intensity = LiquidGlassElasticIntensity.LARGE,
                glowColor = iconColor
            )
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                SoftSwitchSound.playTap(context)
                onClick()
            },
        cornerRadius = 28.dp,
        pressed = pressed,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 34dp round glossy icon badge
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .shadow(
                        elevation = 4.dp,
                        shape = CircleShape,
                        ambientColor = iconColor.copy(alpha = 0.45f),
                        spotColor = iconColor.copy(alpha = 0.50f)
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                lerp(iconColor, Color.White, 0.16f),
                                iconColor,
                                lerp(iconColor, Color.Black, 0.18f)
                            )
                        )
                    )
                    .border(0.6.dp, Color.White.copy(alpha = 0.38f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDark) Color.White else colors.textDark,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!value.isNullOrBlank()) {
                    Text(
                        text = value,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        color = if (isDark) Color(0xFFC4C4CC) else colors.textMuted,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = if (isDark) Color(0xFFC4C4CC).copy(alpha = 0.72f) else colors.textMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

/**
 * Unique Liquid Glass toggle switch with:
 * - Glowing glass track + sliding droplet thumb
 * - Elastic thumb stretch while pressed & spring bounce across
 * - Inner status dot (gold when ON, muted slate when OFF)
 * - Soft synthesized glass-tick sound (ON slightly brighter, OFF softer)
 */
@Composable
fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = LightGoldNeon
) {
    val context = LocalContext.current
    val isDark = LocalAppColors.current.isDark
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val thumbWidth by animateDpAsState(
        targetValue = if (pressed) 31.dp else 24.dp,
        animationSpec = spring(dampingRatio = 0.50f, stiffness = 520f),
        label = "switch_thumb_w"
    )
    val trackWidth = 54.dp
    val trackPadding = 3.dp
    val maxOffset = trackWidth - trackPadding * 2 - thumbWidth
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) maxOffset else 0.dp,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 460f),
        label = "switch_thumb_offset"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            activeColor.copy(alpha = if (isDark) 0.92f else 0.96f)
        } else {
            if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f)
        },
        animationSpec = tween(220),
        label = "switch_track_color"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(220),
        label = "switch_glow_alpha"
    )
    val dotColor by animateColorAsState(
        targetValue = if (checked) activeColor else if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
        animationSpec = tween(200),
        label = "switch_dot_color"
    )
    val dotScale by animateFloatAsState(
        targetValue = if (pressed) 1.25f else if (checked) 1.0f else 0.72f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 480f),
        label = "switch_dot_scale"
    )

    Box(
        modifier = modifier
            .size(width = trackWidth, height = 30.dp)
            .shadow(
                elevation = if (checked) 8.dp else 2.dp,
                shape = CircleShape,
                ambientColor = if (checked) activeColor.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.25f),
                spotColor = if (checked) activeColor.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.30f)
            )
            .clip(CircleShape)
            .background(
                brush = Brush.verticalGradient(
                    if (checked) {
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.10f)
                        )
                    } else {
                        listOf(
                            Color.Black.copy(alpha = if (isDark) 0.18f else 0.05f),
                            Color.White.copy(alpha = if (isDark) 0.06f else 0.22f)
                        )
                    }
                ),
                shape = CircleShape
            )
            .background(trackColor, CircleShape)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (checked) 0.58f else if (isDark) 0.28f else 0.45f),
                        Color.White.copy(alpha = if (checked) 0.22f else if (isDark) 0.10f else 0.12f)
                    )
                ),
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                val next = !checked
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                SoftSwitchSound.play(context, turnedOn = next)
                onCheckedChange(next)
            }
            .padding(trackPadding),
        contentAlignment = Alignment.CenterStart
    ) {
        // Subtle glowing trail dot on the opposite side of the track
        Box(
            modifier = Modifier
                .align(if (checked) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 6.dp)
                .size(if (checked) 5.dp else 4.dp)
                .graphicsLayer { alpha = if (checked) 0.55f * glowAlpha else 0.28f }
                .background(if (checked) Color.White else Color(0xFF94A3B8), CircleShape)
        )

        // Sliding Liquid Glass droplet thumb with inner indicator dot
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(width = thumbWidth, height = 24.dp)
                .shadow(
                    elevation = 5.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.30f),
                    spotColor = Color.Black.copy(alpha = 0.38f)
                )
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White, Color(0xFFF3F4F8), Color(0xFFE6E9F2))
                    ),
                    CircleShape
                )
                .border(
                    width = 0.7.dp,
                    color = Color.White.copy(alpha = 0.9f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(CircleShape)
                    .background(dotColor, CircleShape)
            )
        }
    }
}

/**
 * Reusable liquid glass button with press scale (0.965 x 0.94), jelly bounce,
 * and light haptic feedback.
 */
@Composable
fun LiquidButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPrimaryGold: Boolean = false,
    height: Dp = 46.dp,
    cornerRadius: Dp = 23.dp,
    content: @Composable RowScope.() -> Unit
) {
    val isDark = LocalAppColors.current.isDark
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scaleX by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.035f else 1f,
        animationSpec = spring(
            dampingRatio = if (pressed) 0.7f else 0.42f,
            stiffness = if (pressed) 680f else 340f
        ),
        label = "btn_scale_x"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.045f else 1f,
        animationSpec = spring(
            dampingRatio = if (pressed) 0.7f else 0.42f,
            stiffness = if (pressed) 680f else 340f
        ),
        label = "btn_scale_y"
    )
    val shape = RoundedCornerShape(cornerRadius)

    val containerModifier = if (isPrimaryGold) {
        Modifier
            .shadow(
                elevation = 8.dp,
                shape = shape,
                ambientColor = Color(0xFFEEBD45).copy(alpha = 0.35f),
                spotColor = Color(0xFFEEBD45).copy(alpha = 0.45f)
            )
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        if (pressed) Color(0xFFFFF0BC) else Color(0xFFFFE7A0),
                        if (pressed) Color(0xFFF3C64F) else Color(0xFFEEBD45)
                    )
                ),
                shape
            )
            .border(0.8.dp, Color.White.copy(alpha = 0.55f), shape)
    } else {
        Modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    if (isDark) {
                        listOf(
                            Color.White.copy(alpha = if (pressed) 0.20f else 0.14f),
                            Color.White.copy(alpha = if (pressed) 0.08f else 0.04f),
                            Color.White.copy(alpha = if (pressed) 0.14f else 0.09f)
                        )
                    } else {
                        listOf(Color.White.copy(alpha = 0.94f), Color(0xFFECEEF4).copy(alpha = 0.90f))
                    }
                ),
                shape
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        if (isDark) Color.White.copy(alpha = 0.36f) else Color.White,
                        if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
                    )
                ),
                shape = shape
            )
    }

    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
                alpha = if (enabled) 1f else 0.55f
            }
            .then(containerModifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                SoftSwitchSound.playTap(context)
                onClick()
            }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = content
    )
}

/**
 * Reusable sub-page header with glass back circle button, glossy icon badge, and bold title.
 */
@Composable
fun LiquidSubPageHeader(
    title: String,
    icon: ImageVector,
    iconColor: Color,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = horizontalPadding, end = horizontalPadding, top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LiquidGlassSurface(
            modifier = Modifier
                .size(40.dp)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    SoftSwitchSound.playTap(context)
                    onBack()
                },
            cornerRadius = 20.dp,
            shadowElevation = 4.dp,
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.ChevronLeft,
                contentDescription = "Back",
                tint = if (isDark) Color.White else colors.textDark,
                modifier = Modifier.size(24.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            lerp(iconColor, Color.White, 0.16f),
                            iconColor,
                            lerp(iconColor, Color.Black, 0.18f)
                        )
                    )
                )
                .border(0.6.dp, Color.White.copy(alpha = 0.36f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }

        Text(
            text = title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = if (isDark) Color.White else colors.textDark,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
    }
}
