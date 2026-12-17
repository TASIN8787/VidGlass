package com.vidglass.app.feature.stream

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.rememberVidGlassHaptics
import com.vidglass.app.core.designsystem.components.AmbientGlowPlacement
import com.vidglass.app.core.designsystem.components.GlassBackground
import com.vidglass.app.core.designsystem.components.GlassBadge
import com.vidglass.app.core.designsystem.components.GlassBottomBar
import com.vidglass.app.core.designsystem.components.GlassCard
import com.vidglass.app.core.designsystem.components.GlassEmptyState
import com.vidglass.app.core.designsystem.components.GlassErrorState
import com.vidglass.app.core.designsystem.components.GlassFilterChip
import com.vidglass.app.core.designsystem.components.GlassSwitch
import com.vidglass.app.core.designsystem.components.VidGlassAmberButton
import com.vidglass.app.core.designsystem.components.VidGlassTab
import com.vidglass.app.domain.model.StreamEntry
import com.vidglass.app.domain.usecase.StreamUrlValidationResult
import com.vidglass.app.domain.usecase.ValidateStreamUrlUseCase

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StreamUrlScreen(
    recentStreams: List<StreamEntry>,
    validateStreamUrl: ValidateStreamUrlUseCase,
    isResolvingStream: Boolean,
    streamResolutionError: String?,
    onClearResolutionError: () -> Unit,
    onPlayValidStream: (StreamUrlValidationResult.Valid, Boolean) -> Unit,
    onPlayRecentStream: (StreamEntry) -> Unit,
    onToggleRecentFavourite: (String) -> Unit,
    onRemoveRecentStream: (String) -> Unit,
    onSelectTab: (VidGlassTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing
    val context = LocalContext.current
    val haptics = rememberVidGlassHaptics()

    var urlInput by rememberSaveable { mutableStateOf("") }
    var saveToRecent by rememberSaveable { mutableStateOf(true) }
    var favouritesOnly by rememberSaveable { mutableStateOf(false) }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var httpsSuggestion by rememberSaveable { mutableStateOf<String?>(null) }

    val liveValidation = if (urlInput.isNotBlank()) validateStreamUrl(urlInput) else null
    val liveValid = liveValidation as? StreamUrlValidationResult.Valid
    val displayedStreams = if (favouritesOnly) {
        recentStreams.filter { it.isFavourite }
    } else {
        recentStreams
    }

    fun pasteFromClipboard(): String? {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = manager?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        return text?.takeIf { it.isNotEmpty() }
    }

    val activeError = errorMessage ?: streamResolutionError

    LaunchedEffect(streamResolutionError) {
        if (streamResolutionError != null) {
            haptics.reject()
        }
    }

    fun submitUrl(candidate: String) {
        if (isResolvingStream) return
        onClearResolutionError()
        when (val result = validateStreamUrl(candidate)) {
            is StreamUrlValidationResult.Valid -> {
                errorMessage = null
                httpsSuggestion = null
                onPlayValidStream(result, saveToRecent)
            }
            is StreamUrlValidationResult.Invalid -> {
                haptics.reject()
                errorMessage = result.reason
                httpsSuggestion = result.httpsSuggestion
            }
        }
    }

    GlassBackground(
        glowPlacement = AmbientGlowPlacement.TopRight,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                item(key = "stream_header") {
                    Text(
                        text = "Network Stream",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.textPrimary,
                    )
                }

                item(key = "stream_input_card") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        warmHighlight = true,
                        strongSurface = true,
                    ) {
                        Text(
                            text = "Stream Any Video or Web Link",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Paste a direct HTTPS/HLS/DASH/RTSP stream or a public video page (Dailymotion, Archive.org, Vimeo, Streamable, PeerTube, HTML5 video pages).",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        // Multiline Glass URL box
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.40f))
                                .border(
                                    width = 1.dp,
                                    color = if (activeError != null) colors.boostDanger else colors.borderSubtle,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 58.dp),
                            ) {
                                if (urlInput.isEmpty()) {
                                    Text(
                                        text = "https://example.com/media/stream.m3u8",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textTertiary,
                                    )
                                }
                                BasicTextField(
                                    value = urlInput,
                                    onValueChange = {
                                        urlInput = it
                                        if (errorMessage != null || streamResolutionError != null) {
                                            errorMessage = null
                                            httpsSuggestion = null
                                            onClearResolutionError()
                                        }
                                    },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                                    cursorBrush = SolidColor(colors.accentAmber),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (liveValid != null) {
                                    GlassBadge(
                                        text = "Detected: ${liveValid.detectedSourceBadge}",
                                        highlighted = true,
                                    )
                                } else {
                                    Spacer(modifier = Modifier.size(1.dp))
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (urlInput.isNotEmpty()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(role = Role.Button) {
                                                    urlInput = ""
                                                    errorMessage = null
                                                    httpsSuggestion = null
                                                    onClearResolutionError()
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Clear URL",
                                                tint = colors.textSecondary,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Text(
                                                text = "Clear",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textSecondary,
                                            )
                                        }
                                        Spacer(modifier = Modifier.size(6.dp))
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colors.surfaceGlassStrong)
                                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                                            .clickable(role = Role.Button) {
                                                val pasted = pasteFromClipboard()
                                                if (pasted != null) {
                                                    urlInput = pasted
                                                    errorMessage = null
                                                    httpsSuggestion = null
                                                } else {
                                                    errorMessage = "Clipboard does not contain a text URL."
                                                    httpsSuggestion = null
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = null,
                                            tint = colors.accentAmberBright,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = "Paste URL",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textPrimary,
                                        )
                                    }
                                }
                            }
                        }

                        if (liveValid?.containsRedactedSecrets == true && activeError == null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Sensitive URL query tokens will be used for playback only and stripped from Recent Streams history.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accentAmberBright,
                            )
                        }

                        if (activeError != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            GlassErrorState(
                                title = when {
                                    httpsSuggestion != null -> "Cleartext HTTP Blocked"
                                    streamResolutionError != null -> "Unable to Resolve Video"
                                    else -> "Invalid Stream Link"
                                },
                                message = activeError,
                                retryLabel = if (httpsSuggestion != null) "Switch to HTTPS" else null,
                                onRetry = httpsSuggestion?.let { suggested ->
                                    {
                                        urlInput = suggested
                                        errorMessage = null
                                        httpsSuggestion = null
                                        onClearResolutionError()
                                    }
                                },
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Save to Recent Streams",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                            GlassSwitch(
                                checked = saveToRecent,
                                onCheckedChange = { saveToRecent = it },
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        VidGlassAmberButton(
                            text = if (isResolvingStream) "Resolving Video Stream..." else "Paste & Play Video",
                            leadingIcon = Icons.Rounded.PlayArrow,
                            enabled = !isResolvingStream,
                            onClick = {
                                val target = urlInput.trim().ifEmpty { pasteFromClipboard().orEmpty() }
                                if (urlInput.isBlank() && target.isNotEmpty()) {
                                    urlInput = target
                                }
                                submitUrl(target)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Supported direct protocols + public web video resolvers
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("HTTPS", "HLS (.m3u8)", "DASH (.mpd)", "RTSP", "Dailymotion", "Web Video").forEach { proto ->
                                GlassBadge(text = proto)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = colors.textTertiary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Resolves public, DRM-free video streams. DRM, paywalls, and anti-bot gates are not bypassed.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textTertiary,
                            )
                        }
                    }
                }

                item(key = "recent_streams_title") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Recent Streams",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        if (recentStreams.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                GlassFilterChip(
                                    label = "All",
                                    selected = !favouritesOnly,
                                    onClick = { favouritesOnly = false },
                                )
                                GlassFilterChip(
                                    label = "Favourites",
                                    selected = favouritesOnly,
                                    onClick = { favouritesOnly = true },
                                )
                            }
                        }
                    }
                }

                if (displayedStreams.isEmpty()) {
                    item(key = "empty_recent_streams") {
                        GlassEmptyState(
                            icon = Icons.Rounded.Sensors,
                            title = if (favouritesOnly) "No Favourite Streams" else "No Recent Streams Yet",
                            description = if (favouritesOnly) {
                                "Tap the heart icon on any recent stream to pin it to Favourites."
                            } else {
                                "Validated direct stream URLs you play will appear here with sensitive query parameters hidden."
                            },
                        )
                    }
                } else {
                    items(displayedStreams, key = { it.id }) { stream ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = VidGlassTheme.radii.md,
                            contentPadding = PaddingValues(12.dp),
                            onClick = { onPlayRecentStream(stream) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                GlassBadge(text = stream.protocol.badge, highlighted = true)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stream.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stream.displayUrl,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) { onToggleRecentFavourite(stream.id) },
                                ) {
                                    Icon(
                                        imageVector = if (stream.isFavourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "Favourite stream",
                                        tint = if (stream.isFavourite) colors.accentAmberBright else colors.textTertiary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) { onRemoveRecentStream(stream.id) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove stream",
                                        tint = colors.textTertiary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            GlassBottomBar(
                selectedTab = VidGlassTab.Stream,
                onSelectTab = onSelectTab,
            )
        }
    }
}
