package com.vidglass.app.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

val LocalVidGlassColors = staticCompositionLocalOf { DefaultVidGlassColors }
val LocalVidGlassSpacing = staticCompositionLocalOf { DefaultVidGlassSpacing }
val LocalVidGlassRadii = staticCompositionLocalOf { DefaultVidGlassRadii }

private fun vidGlassMaterialColorScheme(colors: VidGlassColors) = darkColorScheme(
    primary = colors.accentAmber,
    onPrimary = colors.ctaIvoryInk,
    primaryContainer = colors.accentCopper,
    onPrimaryContainer = colors.textPrimary,
    secondary = colors.accentAmberBright,
    onSecondary = colors.ctaIvoryInk,
    background = colors.canvas,
    onBackground = colors.textPrimary,
    surface = colors.canvasElevated,
    onSurface = colors.textPrimary,
    surfaceVariant = colors.surfaceGlassStrong,
    onSurfaceVariant = colors.textSecondary,
    outline = colors.borderSubtle,
    error = colors.boostDanger,
    onError = colors.textPrimary,
)

object VidGlassTheme {
    val colors: VidGlassColors
        @Composable
        @ReadOnlyComposable
        get() = LocalVidGlassColors.current

    val spacing: VidGlassSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalVidGlassSpacing.current

    val radii: VidGlassRadii
        @Composable
        @ReadOnlyComposable
        get() = LocalVidGlassRadii.current
}

@Composable
fun VidGlassTheme(
    colors: VidGlassColors = DefaultVidGlassColors,
    spacing: VidGlassSpacing = DefaultVidGlassSpacing,
    radii: VidGlassRadii = DefaultVidGlassRadii,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalVidGlassColors provides colors,
        LocalVidGlassSpacing provides spacing,
        LocalVidGlassRadii provides radii,
    ) {
        MaterialTheme(
            colorScheme = vidGlassMaterialColorScheme(colors),
            typography = VidGlassTypography,
            content = content,
        )
    }
}
