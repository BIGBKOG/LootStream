package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ExpressiveMotion

fun Modifier.desktopPointerHand(enabled: Boolean = true): Modifier =
    if (enabled) pointerHoverIcon(PointerIcon.Hand) else this

fun Modifier.desktopHoverSurface(
    interactionSource: MutableInteractionSource,
    shape: Shape = RoundedCornerShape(14.dp),
    hoverBorderColor: Color? = null,
    hoverTintColor: Color? = null,
    borderWidth: Dp = 1.dp,
    enabled: Boolean = true
): Modifier = composed {
    val isHovered by interactionSource.collectIsHoveredAsState()
    val effectiveHover = enabled && isHovered
    val resolvedBorder = hoverBorderColor ?: MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    val resolvedTint = hoverTintColor ?: MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)

    val animatedBorder by animateColorAsState(
        targetValue = if (effectiveHover) resolvedBorder else Color.Transparent,
        animationSpec = ExpressiveMotion.effectsFast(),
        label = "desktop_hover_border"
    )
    val animatedTint by animateColorAsState(
        targetValue = if (effectiveHover) resolvedTint else Color.Transparent,
        animationSpec = ExpressiveMotion.effectsFast(),
        label = "desktop_hover_tint"
    )

    this
        .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
        .hoverable(interactionSource = interactionSource, enabled = enabled)
        .background(color = animatedTint, shape = shape)
        .border(width = if (effectiveHover) borderWidth else 0.dp, color = animatedBorder, shape = shape)
}

@Composable
fun rememberDesktopHoverColor(
    isHovered: Boolean,
    defaultColor: Color,
    hoverColor: Color
): Color {
    val animated by animateColorAsState(
        targetValue = if (isHovered) hoverColor else defaultColor,
        animationSpec = ExpressiveMotion.effectsFast(),
        label = "desktop_hover_color"
    )
    return animated
}
