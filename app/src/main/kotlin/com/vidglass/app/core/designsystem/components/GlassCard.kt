package com.vidglass.app.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = VidGlassTheme.radii.lg,
    warmHighlight: Boolean = false,
    strongSurface: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(VidGlassTheme.spacing.md),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = VidGlassTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val surfaceTop = if (strongSurface) colors.surfaceGlassStrong else colors.surfaceGlass
    val surfaceBottom = if (strongSurface) colors.surfaceGlass else colors.surfaceGlassSubtle

    val backgroundBrush = if (warmHighlight) {
        Brush.linearGradient(
            colors = listOf(
                colors.accentCopper.copy(alpha = 0.20f),
                surfaceTop,
                surfaceBottom,
            ),
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(surfaceTop, surfaceBottom),
        )
    }

    val borderBrush = if (warmHighlight) {
        Brush.linearGradient(
            colors = listOf(
                colors.borderWarm,
                colors.borderSubtle,
                colors.accentAmber.copy(alpha = 0.22f),
            ),
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.05f),
            ),
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}
