package com.vidglass.app.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class VidGlassColors(
    val canvas: Color = Color(0xFF09090B),
    val canvasElevated: Color = Color(0xFF101114),
    val surfaceGlass: Color = Color(0xCC18191E),
    val surfaceGlassStrong: Color = Color(0xE01F2026),
    val surfaceGlassSubtle: Color = Color(0x99141519),
    val borderSubtle: Color = Color(0x1FFFFFFF),
    val borderWarm: Color = Color(0x47FF943D),
    val accentAmber: Color = Color(0xFFF9882B),
    val accentAmberBright: Color = Color(0xFFFFA94D),
    val accentCopper: Color = Color(0xFFD95E16),
    val accentGlow: Color = Color(0x38FF8A2B),
    val boostCaution: Color = Color(0xFFF59E0B),
    val boostDanger: Color = Color(0xFFEF4444),
    val successGreen: Color = Color(0xFF34D399),
    val textPrimary: Color = Color(0xFFF7F7F9),
    val textSecondary: Color = Color(0xFFA1A1AA),
    val textTertiary: Color = Color(0xFF71717A),
    val ctaIvory: Color = Color(0xFFF8F6F2),
    val ctaIvoryInk: Color = Color(0xFF111114),
)

val DefaultVidGlassColors = VidGlassColors()
