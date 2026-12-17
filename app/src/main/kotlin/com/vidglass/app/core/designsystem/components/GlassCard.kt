package com.vidglass.app.core.designsystem.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.rememberVidGlassHaptics
import com.vidglass.app.core.designsystem.vidGlassPressScale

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
    val haptics = rememberVidGlassHaptics()
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    val backgroundBrush = remember(colors, warmHighlight, strongSurface) {
        val surfaceTop = if (strongSurface) colors.surfaceGlassStrong else colors.surfaceGlass
        val surfaceBottom = if (strongSurface) colors.surfaceGlass else colors.surfaceGlassSubtle
        if (warmHighlight) {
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
    }

    val borderBrush = remember(colors, warmHighlight) {
        if (warmHighlight) {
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
    }

    val interactionSource = if (onClick != null) remember { MutableInteractionSource() } else null

    Box(
        modifier = modifier
            .then(
                if (interactionSource != null) {
                    Modifier.vidGlassPressScale(interactionSource, pressedScale = 0.982f)
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(backgroundBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(
                if (onClick != null && interactionSource != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        role = Role.Button,
                    ) {
                        haptics.tap()
                        onClick()
                    }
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
