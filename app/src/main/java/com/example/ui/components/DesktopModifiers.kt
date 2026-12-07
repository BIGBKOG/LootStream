package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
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
    val isFocused by interactionSource.collectIsFocusedAsState()
    val effectiveHighlight = enabled && (isHovered || isFocused)
    val resolvedBorder = hoverBorderColor ?: MaterialTheme.colorScheme.primary.copy(
        alpha = if (isFocused) 0.95f else 0.65f
    )
    val resolvedTint = hoverTintColor ?: MaterialTheme.colorScheme.primary.copy(
        alpha = if (isFocused) 0.16f else 0.08f
    )

    val animatedBorder by animateColorAsState(
        targetValue = if (effectiveHighlight) resolvedBorder else Color.Transparent,
        animationSpec = ExpressiveMotion.effectsFast(),
        label = "desktop_hover_border"
    )
    val animatedTint by animateColorAsState(
        targetValue = if (effectiveHighlight) resolvedTint else Color.Transparent,
        animationSpec = ExpressiveMotion.effectsFast(),
        label = "desktop_hover_tint"
    )

    this
        .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
        .hoverable(interactionSource = interactionSource, enabled = enabled)
        .background(color = animatedTint, shape = shape)
        .border(
            width = if (effectiveHighlight) (if (isFocused) 2.dp else borderWidth) else 0.dp,
            color = animatedBorder,
            shape = shape
        )
}

fun Modifier.tvFocusRing(
    interactionSource: MutableInteractionSource,
    shape: Shape = RoundedCornerShape(14.dp),
    focusColor: Color? = null,
    focusedScale: Float = 1.04f,
    borderWidth: Dp = 2.5.dp,
    enabled: Boolean = true,
    addFocusable: Boolean = false
): Modifier = composed {
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val active = enabled && (isFocused || isHovered)
    val resolvedColor = focusColor ?: MaterialTheme.colorScheme.primary
    val animatedBorder by animateColorAsState(
        targetValue = if (isFocused && enabled) resolvedColor else if (isHovered && enabled) resolvedColor.copy(alpha = 0.6f) else Color.Transparent,
        animationSpec = ExpressiveMotion.effectsFast(),
        label = "tv_focus_border"
    )
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) focusedScale else 1f,
        animationSpec = ExpressiveMotion.effectsFast(),
        label = "tv_focus_scale"
    )

    this
        .then(if (addFocusable) Modifier.focusable(enabled = enabled, interactionSource = interactionSource) else Modifier)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .border(
            width = if (active) borderWidth else 0.dp,
            color = animatedBorder,
            shape = shape
        )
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
