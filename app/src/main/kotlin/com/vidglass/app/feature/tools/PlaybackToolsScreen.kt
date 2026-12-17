package com.vidglass.app.feature.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.components.AmbientGlowPlacement
import com.vidglass.app.core.designsystem.components.GlassBackground
import com.vidglass.app.core.designsystem.components.GlassCard
import com.vidglass.app.core.designsystem.components.GlassFilterChip
import com.vidglass.app.core.designsystem.components.GlassSettingRow
import com.vidglass.app.core.designsystem.components.GlassSlider
import com.vidglass.app.core.designsystem.components.GlassSwitch
import com.vidglass.app.core.designsystem.components.VidGlassIconButton
import com.vidglass.app.core.designsystem.components.VidGlassSecondaryButton
import com.vidglass.app.domain.model.AspectRatioMode
import com.vidglass.app.domain.model.PlaybackToolsState
import com.vidglass.app.domain.model.SubtitleColorOption
import com.vidglass.app.domain.model.SubtitleSizeOption
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaybackToolsScreen(
    toolsState: PlaybackToolsState,
    onBack: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onToggleResetSpeedPerVideo: (Boolean) -> Unit,
    onAspectRatioSelected: (AspectRatioMode) -> Unit,
    onSelectAudioTrack: (String) -> Unit,
    onSelectSubtitleTrack: (String) -> Unit,
    onLoadExternalSubtitle: () -> Unit,
    onClearExternalSubtitle: () -> Unit,
    onTogglePip: (Boolean) -> Unit,
    onToggleBackgroundAudio: (Boolean) -> Unit,
    onToggleResumeLastPlayed: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onSubtitleDelayChange: (Float) -> Unit,
    onSubtitleSizeSelected: (SubtitleSizeOption) -> Unit,
    onSubtitleColorSelected: (SubtitleColorOption) -> Unit,
    onToggleDecoderFallback: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing

    GlassBackground(
        glowPlacement = AmbientGlowPlacement.Subtle,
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
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                VidGlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 44.dp,
                    iconSize = 20.dp,
                )
                Text(
                    text = "Playback Tools",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                )
                VidGlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close Playback Tools",
                    onClick = onBack,
                    size = 44.dp,
                    iconSize = 20.dp,
                )
            }

            // Playback Speed Card
            GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Playback Speed",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = String.format(Locale.US, "%.2fx", toolsState.playbackSpeed),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.accentAmberBright,
                    )
                }
                GlassSlider(
                    value = toolsState.playbackSpeed,
                    onValueChange = { raw ->
                        val snapped = (raw * 20f).roundToInt() / 20f
                        onSpeedChange(snapped)
                    },
                    valueRange = 0.25f..4.0f,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                        val label = when (speed) {
                            1.25f -> "1.25x"
                            else -> String.format(Locale.US, "%.1fx", speed)
                        }
                        GlassFilterChip(
                            label = label,
                            selected = abs(toolsState.playbackSpeed - speed) < 0.03f,
                            onClick = { onSpeedChange(speed) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = colors.borderSubtle)
                GlassSettingRow(
                    title = "Reset Speed per Video",
                    subtitle = "Automatically return to 1.0x when starting another video",
                    leadingIcon = Icons.Rounded.Speed,
                    trailing = {
                        GlassSwitch(
                            checked = toolsState.resetSpeedPerVideo,
                            onCheckedChange = onToggleResetSpeedPerVideo,
                        )
                    },
                )
            }

            // Aspect Ratio Card
            GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Video Aspect Ratio",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    if (toolsState.aspectRatio != AspectRatioMode.Fit) {
                        Text(
                            text = "Reset to Fit",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accentAmberBright,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { onAspectRatioSelected(AspectRatioMode.Fit) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AspectRatioMode.entries.forEach { mode ->
                        GlassFilterChip(
                            label = mode.label,
                            selected = toolsState.aspectRatio == mode,
                            onClick = { onAspectRatioSelected(mode) },
                        )
                    }
                }
            }

            // Audio Tracks Card (Real Media3 TrackSelectionParameters)
            GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Audio Tracks",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = if (toolsState.availableAudioTracks.size <= 1) {
                            "Single Track"
                        } else {
                            "${toolsState.availableAudioTracks.size} Tracks"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    toolsState.availableAudioTracks.forEach { track ->
                        GlassFilterChip(
                            label = track,
                            selected = toolsState.selectedAudioTrack == track,
                            onClick = { onSelectAudioTrack(track) },
                        )
                    }
                }
            }

            // Playback Controls Card (PiP, Background Audio, Resume, Keep Screen On)
            GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                GlassSettingRow(
                    title = "Picture-in-Picture (PiP)",
                    subtitle = if (toolsState.pipSupported) {
                        "Continue watching in a floating window (disabled for Private Vault)"
                    } else {
                        "Not supported on this device"
                    },
                    leadingIcon = Icons.Rounded.PictureInPictureAlt,
                    enabled = toolsState.pipSupported,
                    trailing = {
                        GlassSwitch(
                            checked = toolsState.pipEnabled && toolsState.pipSupported,
                            onCheckedChange = onTogglePip,
                            enabled = toolsState.pipSupported,
                        )
                    },
                )
                HorizontalDivider(color = colors.borderSubtle)
                GlassSettingRow(
                    title = "Background Play (Audio Only)",
                    subtitle = "Continue audio via MediaSessionService; Private Vault always pauses",
                    leadingIcon = Icons.Rounded.Headphones,
                    trailing = {
                        GlassSwitch(
                            checked = toolsState.backgroundAudioEnabled,
                            onCheckedChange = onToggleBackgroundAudio,
                        )
                    },
                )
                HorizontalDivider(color = colors.borderSubtle)
                GlassSettingRow(
                    title = "Resume from Last Played",
                    subtitle = "Restore saved playback position when reopening videos",
                    leadingIcon = Icons.Rounded.History,
                    trailing = {
                        GlassSwitch(
                            checked = toolsState.resumeFromLastPlayed,
                            onCheckedChange = onToggleResumeLastPlayed,
                        )
                    },
                )
                HorizontalDivider(color = colors.borderSubtle)
                GlassSettingRow(
                    title = "Keep Screen On",
                    subtitle = "Prevent display sleep during active playback",
                    leadingIcon = Icons.Rounded.BrightnessHigh,
                    trailing = {
                        GlassSwitch(
                            checked = toolsState.keepScreenOn,
                            onCheckedChange = onToggleKeepScreenOn,
                        )
                    },
                )
            }

            // Subtitles Card (Real embedded tracks + external .srt/.vtt picker + live styling)
            GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Subtitles",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = toolsState.selectedSubtitleTrack,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accentAmberBright,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    toolsState.availableSubtitleTracks.forEach { track ->
                        GlassFilterChip(
                            label = track,
                            selected = toolsState.selectedSubtitleTrack == track,
                            onClick = { onSelectSubtitleTrack(track) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VidGlassSecondaryButton(
                        text = "Load .SRT / .VTT",
                        leadingIcon = Icons.Rounded.FileOpen,
                        onClick = onLoadExternalSubtitle,
                        modifier = Modifier.weight(1f),
                    )
                    if (toolsState.externalSubtitleName != null) {
                        VidGlassSecondaryButton(
                            text = "Remove",
                            leadingIcon = Icons.Rounded.Close,
                            onClick = onClearExternalSubtitle,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Subtitle Delay (-1.5s to +1.5s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    val signedDelay = if (toolsState.subtitleDelaySec >= 0f) {
                        String.format(Locale.US, "+%.1fs", toolsState.subtitleDelaySec)
                    } else {
                        String.format(Locale.US, "%.1fs", toolsState.subtitleDelaySec)
                    }
                    Text(
                        text = signedDelay,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accentAmberBright,
                    )
                }
                GlassSlider(
                    value = toolsState.subtitleDelaySec,
                    onValueChange = { raw ->
                        val snapped = (raw * 10f).roundToInt() / 10f
                        onSubtitleDelayChange(snapped)
                    },
                    valueRange = -1.5f..1.5f,
                    hapticStep = 0.1f,
                    detentValues = listOf(0f),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Text Size",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubtitleSizeOption.entries.forEach { size ->
                        GlassFilterChip(
                            label = size.label,
                            selected = toolsState.subtitleSize == size,
                            onClick = { onSubtitleSizeSelected(size) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Font Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubtitleColorOption.entries.forEach { colorOption ->
                        GlassFilterChip(
                            label = colorOption.label,
                            selected = toolsState.subtitleColor == colorOption,
                            onClick = { onSubtitleColorSelected(colorOption) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "Subtitle style preview",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = TextUnit(13.5f * toolsState.subtitleSize.scaleFactor, TextUnitType.Sp),
                            fontWeight = FontWeight.Medium,
                        ),
                        color = Color(toolsState.subtitleColor.argb),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Honest Video Decoding Status Card (real Media3 AnalyticsListener decoder telemetry)
            GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                Text(
                    text = "Video Decoding",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                GlassSettingRow(
                    title = "Allow Decoder Fallback",
                    subtitle = "Active engine: ${toolsState.activeDecoderStatus}",
                    leadingIcon = Icons.Rounded.Memory,
                    trailing = {
                        GlassSwitch(
                            checked = toolsState.allowDecoderFallback,
                            onCheckedChange = onToggleDecoderFallback,
                        )
                    },
                )
            }
        }
    }
}
