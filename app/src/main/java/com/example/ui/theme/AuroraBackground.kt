package com.example.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max

/**
 * Multi-layered aurora gradient backdrop inspired by LootStream's desktop web UI.
 * Replaces flat dark/black backgrounds with soft cyan, ultraviolet purple, emerald,
 * and coral radial glows layered over a deep twilight-indigo base.
 */
@Composable
fun LootStreamAuroraBackground(
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val baseBg = colorScheme.background
    val primary = colorScheme.primary
    val secondary = colorScheme.secondary
    val isDark = baseBg.luminance() < 0.5f

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val maxDim = max(w, h).coerceAtLeast(1f)

        if (isDark) {
            val topLeftTint = lerp(baseBg, Color(0xFF10224A), 0.52f)
            val midBase = lerp(baseBg, Color(0xFF0B142B), 0.35f)
            val bottomRightTint = lerp(baseBg, Color(0xFF211442), 0.52f)

            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(topLeftTint, midBase, bottomRightTint),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )

            // Top-right Cyan / Primary Aurora Bloom
            val cyanCenter = Offset(w * 0.86f, h * 0.08f)
            val cyanGlow = lerp(NeonCyan, primary, 0.35f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        cyanGlow.copy(alpha = 0.28f),
                        cyanGlow.copy(alpha = 0.11f),
                        Color.Transparent
                    ),
                    center = cyanCenter,
                    radius = maxDim * 0.62f
                ),
                radius = maxDim * 0.62f,
                center = cyanCenter
            )

            // Bottom-left Purple Aurora Bloom
            val purpleCenter = Offset(w * 0.12f, h * 0.88f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeonPurple.copy(alpha = 0.27f),
                        NeonPurple.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = purpleCenter,
                    radius = maxDim * 0.68f
                ),
                radius = maxDim * 0.68f,
                center = purpleCenter
            )

            // Mid-canvas Emerald / Secondary Glow
            val greenCenter = Offset(w * 0.44f, h * 0.38f)
            val emeraldGlow = lerp(NeonGreen, secondary, 0.35f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        emeraldGlow.copy(alpha = 0.12f),
                        emeraldGlow.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    center = greenCenter,
                    radius = maxDim * 0.58f
                ),
                radius = maxDim * 0.58f,
                center = greenCenter
            )

            // Bottom-right Warm Coral Accent Glow
            val coralCenter = Offset(w * 0.80f, h * 0.82f)
            val coralGlow = Color(0xFFFB7185)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coralGlow.copy(alpha = 0.15f),
                        coralGlow.copy(alpha = 0.05f),
                        Color.Transparent
                    ),
                    center = coralCenter,
                    radius = maxDim * 0.54f
                ),
                radius = maxDim * 0.54f,
                center = coralCenter
            )
        } else {
            val topTint = lerp(baseBg, Color(0xFFE0F2FE), 0.45f)
            val bottomTint = lerp(baseBg, Color(0xFFF3E8FF), 0.38f)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(topTint, baseBg, bottomTint),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )

            val topRightCenter = Offset(w * 0.88f, h * 0.08f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = 0.14f), Color.Transparent),
                    center = topRightCenter,
                    radius = maxDim * 0.56f
                ),
                radius = maxDim * 0.56f,
                center = topRightCenter
            )

            val bottomLeftCenter = Offset(w * 0.12f, h * 0.88f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(NeonPurple.copy(alpha = 0.12f), Color.Transparent),
                    center = bottomLeftCenter,
                    radius = maxDim * 0.60f
                ),
                radius = maxDim * 0.60f,
                center = bottomLeftCenter
            )
        }
    }
}
