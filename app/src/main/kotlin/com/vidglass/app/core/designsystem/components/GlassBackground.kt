package com.vidglass.app.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.vidglass.app.core.designsystem.VidGlassTheme

enum class AmbientGlowPlacement {
    TopCenter,
    TopRight,
    Center,
    Subtle,
}

@Composable
fun GlassBackground(
    modifier: Modifier = Modifier,
    glowPlacement: AmbientGlowPlacement = AmbientGlowPlacement.TopRight,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = VidGlassTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .drawWithCache {
                val glowCenter = when (glowPlacement) {
                    AmbientGlowPlacement.TopCenter -> Offset(size.width * 0.5f, size.height * 0.20f)
                    AmbientGlowPlacement.TopRight -> Offset(size.width * 0.85f, size.height * 0.14f)
                    AmbientGlowPlacement.Center -> Offset(size.width * 0.5f, size.height * 0.32f)
                    AmbientGlowPlacement.Subtle -> Offset(size.width * 0.25f, size.height * 0.08f)
                }
                val glowRadius = when (glowPlacement) {
                    AmbientGlowPlacement.TopCenter -> size.minDimension * 0.95f
                    AmbientGlowPlacement.Center -> size.minDimension * 0.92f
                    AmbientGlowPlacement.TopRight -> size.minDimension * 0.85f
                    AmbientGlowPlacement.Subtle -> size.minDimension * 0.72f
                }.coerceAtLeast(1f)
                val primaryAlpha = when (glowPlacement) {
                    AmbientGlowPlacement.TopCenter -> 0.24f
                    AmbientGlowPlacement.Center -> 0.22f
                    AmbientGlowPlacement.TopRight -> 0.18f
                    AmbientGlowPlacement.Subtle -> 0.11f
                }
                val glowBrush = Brush.radialGradient(
                    colors = listOf(
                        colors.accentAmber.copy(alpha = primaryAlpha),
                        colors.accentCopper.copy(alpha = primaryAlpha * 0.42f),
                        Color.Transparent,
                    ),
                    center = glowCenter,
                    radius = glowRadius,
                )
                onDrawBehind {
                    drawCircle(
                        brush = glowBrush,
                        center = glowCenter,
                        radius = glowRadius,
                    )
                }
            },
        content = content,
    )
}
