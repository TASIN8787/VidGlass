package com.vidglass.app.feature.amplifier

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.components.AmbientGlowPlacement
import com.vidglass.app.core.designsystem.components.GlassBackground
import com.vidglass.app.core.designsystem.components.GlassCard
import com.vidglass.app.core.designsystem.components.GlassFilterChip
import com.vidglass.app.core.designsystem.components.GlassSwitch
import com.vidglass.app.core.designsystem.components.RadialAmplifierDial
import com.vidglass.app.core.designsystem.components.VerticalEqBandSlider
import com.vidglass.app.core.designsystem.components.VidGlassIconButton
import com.vidglass.app.domain.model.AudioDspState
import com.vidglass.app.domain.model.EqPreset
import com.vidglass.app.playback.audio.AudioDspMath

@Composable
fun VolumeAmplifierScreen(
    audioDspState: AudioDspState,
    onBack: () -> Unit,
    onVolumePercentChange: (Int) -> Unit,
    onEqPresetSelected: (EqPreset) -> Unit,
    onEqBandChange: (Int, Float) -> Unit,
    onToggleSuperBass: (Boolean) -> Unit,
    onToggleLoudnessEnhancer: (Boolean) -> Unit,
    onToggleAllowBoost400: (Boolean) -> Unit,
    onToggleSpeechBooster: (Boolean) -> Unit,
    onResetToNormal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing

    GlassBackground(
        glowPlacement = AmbientGlowPlacement.Center,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.md, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VidGlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 44.dp,
                    iconSize = 20.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Volume Amplifier",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "${audioDspState.eqPreset.label} Preset \u2022 ${AudioDspMath.formatGainDb(audioDspState.volumePercent)} \u2022 Soft Limiter",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                VidGlassIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Reset audio to 100%",
                    onClick = onResetToNormal,
                    size = 44.dp,
                    iconSize = 20.dp,
                )
            }

            // Radial 0-400% Dial
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RadialAmplifierDial(
                    percent = audioDspState.volumePercent,
                    maxPercent = audioDspState.maxAllowedPercent,
                    onPercentChange = onVolumePercentChange,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassFilterChip(
                        label = "Normal 100%",
                        selected = audioDspState.volumePercent == 100,
                        onClick = { onVolumePercentChange(100) },
                    )
                    GlassFilterChip(
                        label = "Boost 200%",
                        selected = audioDspState.volumePercent == 200,
                        onClick = { onVolumePercentChange(200) },
                    )
                    if (audioDspState.allowBoostTo400) {
                        GlassFilterChip(
                            label = "Max 400%",
                            selected = audioDspState.volumePercent == 400,
                            onClick = { onVolumePercentChange(400) },
                        )
                    }
                }
            }

            // Clipping & Hearing Safety Notice when boosted >100%
            if (audioDspState.isBoostActive && audioDspState.hearingWarningEnabled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.boostCaution.copy(alpha = 0.14f))
                        .border(1.dp, colors.boostCaution.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = colors.boostCaution,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Super Amplifier Active (${audioDspState.volumePercent}%) \u2022 High digital gain can distort sound or strain speakers. Hardware volume remains under system control.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                    )
                }
            }

            // 5-Band Equalizer Card
            GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Equalizer",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "5-Band DSP",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accentAmberBright,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EqPreset.entries.forEach { preset ->
                        GlassFilterChip(
                            label = preset.label,
                            selected = audioDspState.eqPreset == preset,
                            onClick = { onEqPresetSelected(preset) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    AudioDspState.EQ_BAND_LABELS.forEachIndexed { index, label ->
                        VerticalEqBandSlider(
                            frequencyLabel = label,
                            gainDb = audioDspState.eqBandsDb.getOrElse(index) { 0f },
                            onGainDbChange = { onEqBandChange(index, it) },
                        )
                    }
                }
            }

            // 2x2 Enhancement Toggle Grid
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EnhancementToggleCard(
                        icon = Icons.Rounded.Speaker,
                        title = "Super Bass",
                        subtitle = if (audioDspState.superBassEnabled) "85 Hz +4.5 dB" else "Off",
                        checked = audioDspState.superBassEnabled,
                        onCheckedChange = onToggleSuperBass,
                        modifier = Modifier.weight(1f),
                    )
                    EnhancementToggleCard(
                        icon = Icons.Rounded.GraphicEq,
                        title = "Loudness Enhancer",
                        subtitle = when {
                            !audioDspState.audioEffectAvailable -> "Not supported"
                            audioDspState.loudnessEnhancerEnabled -> "Session +3.5 dB"
                            else -> "Off"
                        },
                        checked = audioDspState.loudnessEnhancerEnabled,
                        enabled = audioDspState.audioEffectAvailable,
                        onCheckedChange = onToggleLoudnessEnhancer,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EnhancementToggleCard(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        title = "Audio Boost +400%",
                        subtitle = if (audioDspState.allowBoostTo400) "Up to +12.0 dB" else "Capped at 100%",
                        checked = audioDspState.allowBoostTo400,
                        onCheckedChange = onToggleAllowBoost400,
                        modifier = Modifier.weight(1f),
                    )
                    EnhancementToggleCard(
                        icon = Icons.Rounded.RecordVoiceOver,
                        title = "Speech Booster",
                        subtitle = if (audioDspState.speechBoosterEnabled) "2.2 kHz +4.0 dB" else "Off",
                        checked = audioDspState.speechBoosterEnabled,
                        onCheckedChange = onToggleSpeechBooster,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Honest Audio Sync status (no fake non-functional slider)
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Audio Sync",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "Not Supported",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Real-time audio-clock offset is disabled to preserve lip-sync stability across devices. Use Subtitle Delay in Playback Tools for caption timing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun EnhancementToggleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = VidGlassTheme.colors
    GlassCard(
        modifier = modifier,
        cornerRadius = VidGlassTheme.radii.md,
        warmHighlight = checked && enabled,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked && enabled) colors.accentAmberBright else colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
            GlassSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) colors.textPrimary else colors.textTertiary,
            maxLines = 2,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = if (checked && enabled) colors.accentAmberBright else colors.textTertiary,
            maxLines = 1,
        )
    }
}
