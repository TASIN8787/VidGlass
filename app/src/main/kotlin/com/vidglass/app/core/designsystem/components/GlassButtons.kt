package com.vidglass.app.core.designsystem.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.rememberVidGlassHaptics
import com.vidglass.app.core.designsystem.vidGlassPressScale

@Composable
fun VidGlassIvoryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val radiiMd = VidGlassTheme.radii.md
    val shape = remember(radiiMd) { RoundedCornerShape(radiiMd) }
    val brush = remember(colors.ctaIvory) {
        Brush.verticalGradient(colors = listOf(colors.ctaIvory, Color(0xFFE7DDD2)))
    }
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .vidGlassPressScale(interactionSource, pressedScale = 0.965f, enabled = enabled)
            .defaultMinSize(minHeight = 52.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(brush)
            .border(1.dp, Color.White.copy(alpha = 0.65f), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptics.confirm()
                onClick()
            }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = colors.ctaIvoryInk,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.ctaIvoryInk,
        )
    }
}

@Composable
fun VidGlassAmberButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 13.dp),
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val radiiMd = VidGlassTheme.radii.md
    val shape = remember(radiiMd) { RoundedCornerShape(radiiMd) }
    val brush = remember(colors.accentAmberBright, colors.accentAmber, colors.accentCopper) {
        Brush.horizontalGradient(
            colors = listOf(colors.accentAmberBright, colors.accentAmber, colors.accentCopper),
        )
    }
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .vidGlassPressScale(interactionSource, pressedScale = 0.965f, enabled = enabled)
            .defaultMinSize(minHeight = 48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(brush)
            .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptics.confirm()
                onClick()
            }
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
        )
    }
}

@Composable
fun VidGlassSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val radiiMd = VidGlassTheme.radii.md
    val shape = remember(radiiMd) { RoundedCornerShape(radiiMd) }
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .vidGlassPressScale(interactionSource, pressedScale = 0.965f, enabled = enabled)
            .defaultMinSize(minHeight = 48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(colors.surfaceGlassStrong)
            .border(1.dp, colors.borderSubtle, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
        )
    }
}

@Composable
fun VidGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    tint: Color = if (highlighted) Color.White else VidGlassTheme.colors.textPrimary,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val brush = remember(colors, highlighted) {
        if (highlighted) {
            Brush.linearGradient(colors = listOf(colors.accentAmberBright, colors.accentCopper))
        } else {
            Brush.verticalGradient(colors = listOf(colors.surfaceGlassStrong, colors.surfaceGlassSubtle))
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .vidGlassPressScale(interactionSource, pressedScale = 0.90f, enabled = enabled)
            .size(size)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(brush)
            .border(
                width = 1.dp,
                color = if (highlighted) colors.borderWarm else colors.borderSubtle,
                shape = CircleShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
            ) {
                if (highlighted) haptics.confirm() else haptics.tap()
                onClick()
            },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}
