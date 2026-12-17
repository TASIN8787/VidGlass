package com.vidglass.app.core.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme
import kotlin.math.roundToInt

@Composable
fun VerticalEqBandSlider(
    frequencyLabel: String,
    gainDb: Float,
    onGainDbChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    rangeDb: ClosedFloatingPointRange<Float> = -12f..12f,
) {
    val colors = VidGlassTheme.colors
    val currentOnChange by rememberUpdatedState(onGainDbChange)
    val clamped = gainDb.coerceIn(rangeDb.start, rangeDb.endInclusive)
    val fraction = ((clamped - rangeDb.start) / (rangeDb.endInclusive - rangeDb.start)).coerceIn(0f, 1f)
    val formattedDb = if (clamped >= 0f) "+${clamped.roundToInt()}" else "${clamped.roundToInt()}"

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        Text(
            text = "${formattedDb}dB",
            style = MaterialTheme.typography.labelSmall,
            color = if (clamped == 0f) colors.textTertiary else colors.accentAmberBright,
        )

        Canvas(
            modifier = Modifier
                .width(44.dp)
                .height(118.dp)
                .semantics {
                    contentDescription = "$frequencyLabel equalizer band, $formattedDb decibels"
                    progressBarRangeInfo = ProgressBarRangeInfo(clamped, rangeDb)
                    setProgress { value ->
                        currentOnChange(value.coerceIn(rangeDb.start, rangeDb.endInclusive))
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val frac = 1f - (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val db = rangeDb.start + frac * (rangeDb.endInclusive - rangeDb.start)
                        currentOnChange(db.roundToInt().toFloat())
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val frac = 1f - (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val db = rangeDb.start + frac * (rangeDb.endInclusive - rangeDb.start)
                        currentOnChange(db.roundToInt().toFloat())
                    }
                },
        ) {
            val centerX = size.width / 2f
            val padY = 10.dp.toPx()
            val topY = padY
            val bottomY = size.height - padY
            val activeY = bottomY - (bottomY - topY) * fraction

            // Track background
            drawLine(
                color = Color.White.copy(alpha = 0.14f),
                start = Offset(centerX, topY),
                end = Offset(centerX, bottomY),
                strokeWidth = 5.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Center 0dB marker tick
            val midY = (topY + bottomY) / 2f
            drawLine(
                color = Color.White.copy(alpha = 0.25f),
                start = Offset(centerX - 8.dp.toPx(), midY),
                end = Offset(centerX + 8.dp.toPx(), midY),
                strokeWidth = 1.dp.toPx(),
            )

            // Active fill from bottom to thumb
            drawLine(
                brush = Brush.verticalGradient(
                    colors = listOf(colors.accentAmberBright, colors.accentCopper),
                    startY = activeY,
                    endY = bottomY,
                ),
                start = Offset(centerX, activeY),
                end = Offset(centerX, bottomY),
                strokeWidth = 5.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Glowing knob
            drawCircle(
                color = colors.accentAmber.copy(alpha = 0.35f),
                radius = 11.dp.toPx(),
                center = Offset(centerX, activeY),
            )
            drawCircle(
                color = Color.White,
                radius = 6.5.dp.toPx(),
                center = Offset(centerX, activeY),
            )
        }

        Text(
            text = frequencyLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
        )
    }
}
