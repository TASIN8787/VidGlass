package com.vidglass.app.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.rememberVidGlassHaptics
import com.vidglass.app.core.designsystem.vidGlassPressScale

enum class VidGlassTab(
    val label: String,
    val icon: ImageVector,
) {
    Home("Home", Icons.Rounded.Home),
    Library("Library", Icons.Rounded.Folder),
    Stream("Stream", Icons.Rounded.Sensors),
    Settings("Settings", Icons.Rounded.Settings),
}

@Composable
fun GlassBottomBar(
    selectedTab: VidGlassTab,
    onSelectTab: (VidGlassTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val barBrush = remember(colors.canvasElevated, colors.canvas) {
        Brush.verticalGradient(
            colors = listOf(
                colors.canvasElevated.copy(alpha = 0.92f),
                colors.canvas.copy(alpha = 0.98f),
            ),
        )
    }
    val tabShape = remember { RoundedCornerShape(14.dp) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(barBrush)
            .border(width = 0.75.dp, color = colors.borderSubtle)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VidGlassTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val interactionSource = remember(tab) { MutableInteractionSource() }
            val pillAlpha by animateFloatAsState(
                targetValue = if (selected) 0.16f else 0f,
                animationSpec = tween(180),
                label = "tabPillAlpha",
            )
            val tint by animateColorAsState(
                targetValue = if (selected) colors.accentAmberBright else colors.textTertiary,
                animationSpec = tween(160),
                label = "tabTint",
            )
            val iconScale by animateFloatAsState(
                targetValue = if (selected) 1.08f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "tabIconScale",
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .vidGlassPressScale(interactionSource, pressedScale = 0.93f)
                    .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
                    .clip(tabShape)
                    .background(colors.accentAmber.copy(alpha = pillAlpha))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        role = Role.Tab,
                    ) {
                        if (!selected) {
                            haptics.tick()
                            onSelectTab(tab)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.label,
                    tint = tint,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        },
                )
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = tint,
                    maxLines = 1,
                )
            }
        }
    }
}
