package com.vidglass.app.core.designsystem.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.rememberVidGlassHaptics
import com.vidglass.app.domain.model.AudioGainLimits
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DIAL_START_ANGLE = 135f
private const val DIAL_SWEEP_ANGLE = 270f
private val DIAL_DETENTS = setOf(0, 100, 200, 300, 400)

@Composable
fun RadialAmplifierDial(
    percent: Int,
    maxPercent: Int,
    onPercentChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 246.dp,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val currentMax by rememberUpdatedState(maxPercent.coerceIn(AudioGainLimits.NORMAL_PERCENT, AudioGainLimits.MAX_PERCENT))
    val currentOnChange by rememberUpdatedState(onPercentChange)
    val clampedPercent = percent.coerceIn(AudioGainLimits.MIN_PERCENT, currentMax)
    val normalized = clampedPercent / AudioGainLimits.MAX_PERCENT.toFloat()

    var isActivelyDragging by remember { mutableStateOf(false) }
    var lastHapticPercent by remember { mutableIntStateOf(clampedPercent) }
    val thumbGlowScale by animateFloatAsState(
        targetValue = if (isActivelyDragging) 1.35f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "dialThumbGlow",
    )

    val tierLabel = when {
        clampedPercent == 0 -> "MUTED"
        clampedPercent <= 100 -> "NORMAL"
        clampedPercent <= 200 -> "BOOST"
        clampedPercent < 360 -> "SUPER BOOST"
        else -> "MAX BOOST"
    }

    val tierColor = when {
        clampedPercent == 0 -> colors.textTertiary
        clampedPercent <= 100 -> colors.textSecondary
        clampedPercent <= 200 -> colors.accentAmberBright
        else -> Color(0xFFFF6B35)
    }

    fun emitDialHaptics(targetPercent: Int, isTap: Boolean) {
        if (targetPercent == lastHapticPercent && !isTap) return
        val crossedDetent = DIAL_DETENTS.firstOrNull { d ->
            targetPercent == d ||
                (lastHapticPercent < d && targetPercent > d) ||
                (lastHapticPercent > d && targetPercent < d)
        }
        when {
            isTap -> if (targetPercent in DIAL_DETENTS) haptics.detent() else haptics.tap()
            crossedDetent != null -> haptics.detent()
            targetPercent / 10 != lastHapticPercent / 10 -> haptics.tick()
        }
        lastHapticPercent = targetPercent
    }

    fun updateFromPointer(pos: Offset, boxSize: IntSize, isTap: Boolean) {
        val centerX = boxSize.width / 2f
        val centerY = boxSize.height / 2f
        val dx = pos.x - centerX
        val dy = pos.y - centerY
        val rawDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val normalizedDeg = (rawDeg + 360f) % 360f
        // Map angle starting at 135deg clockwise through 270deg sweep to 45deg
        val relative = (normalizedDeg - DIAL_START_ANGLE + 360f) % 360f
        val clampedSweep = when {
            relative <= DIAL_SWEEP_ANGLE -> relative
            relative > DIAL_SWEEP_ANGLE + 45f -> 0f
            else -> DIAL_SWEEP_ANGLE
        }
        val targetPercent = ((clampedSweep / DIAL_SWEEP_ANGLE) * AudioGainLimits.MAX_PERCENT)
            .roundToInt()
            .coerceIn(AudioGainLimits.MIN_PERCENT, currentMax)
        emitDialHaptics(targetPercent, isTap = isTap)
        currentOnChange(targetPercent)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .semantics {
                contentDescription = "In-app volume amplifier dial, $clampedPercent percent, $tierLabel"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = clampedPercent.toFloat(),
                    range = 0f..currentMax.toFloat(),
                )
                setProgress { target ->
                    currentOnChange(target.roundToInt().coerceIn(0, currentMax))
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    updateFromPointer(offset, this.size, isTap = true)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { startOffset ->
                        isActivelyDragging = true
                        haptics.gestureStart()
                        updateFromPointer(startOffset, this.size, isTap = false)
                    },
                    onDragEnd = {
                        isActivelyDragging = false
                        haptics.gestureEnd()
                    },
                    onDragCancel = {
                        isActivelyDragging = false
                    },
                ) { change, _ ->
                    change.consume()
                    updateFromPointer(change.position, this.size, isTap = false)
                }
            }
            .drawWithCache {
                val strokePx = 18.dp.toPx()
                val inset = strokePx + 14.dp.toPx()
                val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val outerRadius = arcSize.width / 2f
                val innerDiscRadius = outerRadius - strokePx * 0.95f

                val innerCoreBrush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF22232B), Color(0xFF121318)),
                )
                val activeSweepBrush = Brush.sweepGradient(
                    0.0f to Color(0xFFE5E7EB),
                    0.04f to Color(0xFFE5E7EB),
                    0.23f to colors.accentAmberBright,
                    0.45f to colors.accentAmber,
                    0.63f to Color(0xFFFF5A1F),
                    0.79f to colors.boostDanger,
                    0.94f to colors.boostDanger,
                    1.0f to Color(0xFFE5E7EB),
                    center = center,
                )
                val haloBrush = Brush.radialGradient(
                    colors = listOf(colors.accentAmber, Color.Transparent),
                    center = center,
                    radius = (outerRadius * 1.15f).coerceAtLeast(1f),
                )
                val tickGeometry = listOf(0f, 0.25f, 0.50f, 0.75f, 1.0f).mapIndexed { index, frac ->
                    val angleRad = (DIAL_START_ANGLE + frac * DIAL_SWEEP_ANGLE) * PI / 180.0
                    val innerR = outerRadius + strokePx * 0.62f
                    val outerR = innerR + if (index == 1) 8.dp.toPx() else 5.dp.toPx()
                    Triple(
                        Offset(
                            center.x + (innerR * cos(angleRad)).toFloat(),
                            center.y + (innerR * sin(angleRad)).toFloat(),
                        ),
                        Offset(
                            center.x + (outerR * cos(angleRad)).toFloat(),
                            center.y + (outerR * sin(angleRad)).toFloat(),
                        ),
                        index == 1,
                    )
                }
                val trackStroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                val discBorderStroke = Stroke(width = 1.dp.toPx())
                val tickNormalWidth = 2.5.dp.toPx()
                val tickMinorWidth = 1.5.dp.toPx()
                val thumbHaloBasePx = 14.dp.toPx()
                val thumbCorePx = 8.dp.toPx()

                onDrawBehind {
                    if (clampedPercent > 100) {
                        drawCircle(
                            brush = haloBrush,
                            alpha = (0.20f * normalized).coerceIn(0f, 0.24f),
                            center = center,
                            radius = outerRadius * 1.15f,
                        )
                    }

                    // Inner dark glass core disc
                    drawCircle(
                        brush = innerCoreBrush,
                        radius = innerDiscRadius,
                        center = center,
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.10f),
                        radius = innerDiscRadius,
                        center = center,
                        style = discBorderStroke,
                    )

                    // Inactive base track
                    drawArc(
                        color = Color.White.copy(alpha = 0.10f),
                        startAngle = DIAL_START_ANGLE,
                        sweepAngle = DIAL_SWEEP_ANGLE,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = trackStroke,
                    )

                    // Active glowing progress sweep (offset by -12deg so StrokeCap.Round never bleeds into 1.0 red stop)
                    val activeSweep = normalized * DIAL_SWEEP_ANGLE
                    if (activeSweep > 0.5f) {
                        val capGuardDeg = 12f
                        rotate(degrees = DIAL_START_ANGLE - capGuardDeg, pivot = center) {
                            drawArc(
                                brush = activeSweepBrush,
                                startAngle = capGuardDeg,
                                sweepAngle = activeSweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = trackStroke,
                            )
                        }
                    }

                    // Reference tick markers at 0%, 100% (Normal), 200%, 300%, 400%
                    tickGeometry.forEach { (start, end, isNormalTick) ->
                        drawLine(
                            color = if (isNormalTick) colors.successGreen else Color.White.copy(alpha = 0.35f),
                            start = start,
                            end = end,
                            strokeWidth = if (isNormalTick) tickNormalWidth else tickMinorWidth,
                            cap = StrokeCap.Round,
                        )
                    }

                    // Thumb knob at active angle
                    val thumbAngleRad = (DIAL_START_ANGLE + activeSweep) * PI / 180.0
                    val thumbCenter = Offset(
                        center.x + (outerRadius * cos(thumbAngleRad)).toFloat(),
                        center.y + (outerRadius * sin(thumbAngleRad)).toFloat(),
                    )
                    drawCircle(
                        color = colors.accentAmber.copy(alpha = if (isActivelyDragging) 0.52f else 0.40f),
                        radius = thumbHaloBasePx * thumbGlowScale,
                        center = thumbCenter,
                    )
                    drawCircle(
                        color = Color.White,
                        radius = if (isActivelyDragging) thumbCorePx * 1.12f else thumbCorePx,
                        center = thumbCenter,
                    )
                }
            },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$clampedPercent%",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = tierLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                ),
                color = tierColor,
            )
            Text(
                text = "100% = Normal",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary,
            )
        }
    }
}
