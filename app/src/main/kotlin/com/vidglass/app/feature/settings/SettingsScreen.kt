package com.vidglass.app.feature.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import com.vidglass.app.BuildConfig
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.components.AmbientGlowPlacement
import com.vidglass.app.core.designsystem.components.GlassBackground
import com.vidglass.app.core.designsystem.components.GlassBottomBar
import com.vidglass.app.core.designsystem.components.GlassCard
import com.vidglass.app.core.designsystem.components.GlassConfirmDialog
import com.vidglass.app.core.designsystem.components.GlassFilterChip
import com.vidglass.app.core.designsystem.components.GlassSearchBar
import com.vidglass.app.core.designsystem.components.GlassSettingRow
import com.vidglass.app.core.designsystem.components.GlassSwitch
import com.vidglass.app.core.designsystem.components.VidGlassIconButton
import com.vidglass.app.core.designsystem.components.VidGlassTab
import com.vidglass.app.core.util.Formatters
import com.vidglass.app.domain.model.AppSettingsState
import com.vidglass.app.domain.model.AudioDspState
import com.vidglass.app.domain.model.NetworkBufferProfile
import com.vidglass.app.domain.model.PermissionState
import com.vidglass.app.domain.model.ScanState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settingsState: AppSettingsState,
    audioDspState: AudioDspState,
    permissionState: PermissionState,
    scanState: ScanState,
    onToggleAutoScan: (Boolean) -> Unit,
    onToggleIncludeHidden: (Boolean) -> Unit,
    onToggleSkipRemote: (Boolean) -> Unit,
    onToggleSkipUnder5Mb: (Boolean) -> Unit,
    onScanStorageNow: () -> Unit,
    onRequestVideoPermission: () -> Unit,
    onChooseFolderSaf: () -> Unit,
    onRemoveSafFolder: (String) -> Unit,
    onToggleAllowBoost400: (Boolean) -> Unit,
    onToggleHearingWarning: (Boolean) -> Unit,
    onResetAudioTo100: () -> Unit,
    onSelectBufferProfile: (NetworkBufferProfile) -> Unit,
    onClearCache: () -> Unit,
    onToggleGestures: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onSelectTab: (VidGlassTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing
    val context = LocalContext.current

    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showResetAudioConfirm by remember { mutableStateOf(false) }
    var pendingRemoveSafUri by remember { mutableStateOf<String?>(null) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    val q = searchQuery.trim()
    fun matches(vararg terms: String): Boolean =
        q.isEmpty() || terms.any { it.contains(q, ignoreCase = true) }

    val permissionSummary = when (permissionState) {
        PermissionState.FullAccess -> "Full local video access granted"
        PermissionState.PartialAccess -> "Selected videos access (partial) \u2022 Tap to manage"
        is PermissionState.Denied -> if (permissionState.isPermanentlyDenied) {
            "Permission denied \u2022 Open Android App Settings to allow"
        } else {
            "Video permission not granted \u2022 Tap to grant"
        }
        PermissionState.Unknown -> "Checking permission status..."
    }

    val lastScanTimeText = remember(settingsState.lastScanEpochMs) {
        settingsState.lastScanEpochMs?.let { epoch ->
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epoch))
        }
    }

    val scanSummary = when (scanState) {
        is ScanState.Complete -> {
            val base = "${scanState.totalCount} videos indexed (${Formatters.formatBytes(scanState.totalBytes)})"
            if (lastScanTimeText != null) "$base \u2022 Last scan $lastScanTimeText" else base
        }
        is ScanState.PartialAccess -> {
            val base = "${scanState.totalCount} selected videos indexed (${Formatters.formatBytes(scanState.totalBytes)})"
            if (lastScanTimeText != null) "$base \u2022 Last scan $lastScanTimeText" else base
        }
        is ScanState.Scanning -> "Scanning (${scanState.scannedCount} found)..."
        ScanState.WaitingForPermission -> "Requires video permission first"
        is ScanState.Failed -> "Last scan failed: ${scanState.message}"
        ScanState.Cancelled -> "Last scan cancelled"
        ScanState.Idle -> if (lastScanTimeText != null) {
            "Last scan $lastScanTimeText \u2022 Tap to rescan"
        } else {
            "Run an explicit manual library scan"
        }
    }

    fun openAndroidAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
        runCatching { context.startActivity(intent) }
    }

    GlassBackground(
        glowPlacement = AmbientGlowPlacement.Subtle,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(spacing.md),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "settings_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "App Settings",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.textPrimary,
                        )
                        VidGlassIconButton(
                            icon = Icons.Rounded.Search,
                            contentDescription = "Search settings",
                            onClick = {
                                showSearch = !showSearch
                                if (!showSearch) searchQuery = ""
                            },
                            highlighted = showSearch,
                            size = 44.dp,
                            iconSize = 20.dp,
                        )
                    }
                }

                if (showSearch) {
                    item(key = "settings_search_bar") {
                        GlassSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            placeholder = "Search settings...",
                        )
                    }
                }

                // MEDIA SCANNER SECTION
                if (matches("scanner", "scan", "hidden", "permission", "storage", "remote", "5mb", "folder")) {
                    item(key = "section_scanner") {
                        GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                            Text(
                                text = "Media Scanner",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            if (matches("permission", "access", "scanner")) {
                                GlassSettingRow(
                                    title = "Video Permission Status",
                                    subtitle = permissionSummary,
                                    leadingIcon = Icons.Rounded.Security,
                                    onClick = {
                                        when (permissionState) {
                                            PermissionState.FullAccess -> openAndroidAppSettings()
                                            PermissionState.PartialAccess -> onRequestVideoPermission()
                                            is PermissionState.Denied -> if (permissionState.isPermanentlyDenied) {
                                                openAndroidAppSettings()
                                            } else {
                                                onRequestVideoPermission()
                                            }
                                            PermissionState.Unknown -> onRequestVideoPermission()
                                        }
                                    },
                                    trailing = {
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = "Manage video permission",
                                            tint = colors.textSecondary,
                                        )
                                    },
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                            }

                            if (matches("folder", "saf", "extra", "scanner")) {
                                GlassSettingRow(
                                    title = "Add Extra Folder (SAF)",
                                    subtitle = if (settingsState.safFolders.isEmpty()) {
                                        "Grant read access to an additional directory via Android folder picker"
                                    } else {
                                        "${settingsState.safFolders.size} user-selected folder(s) granted"
                                    },
                                    leadingIcon = Icons.Rounded.FolderOpen,
                                    onClick = onChooseFolderSaf,
                                    trailing = {
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = "Add SAF folder",
                                            tint = colors.textSecondary,
                                        )
                                    },
                                )
                                if (settingsState.safFolders.isNotEmpty()) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 8.dp),
                                    ) {
                                        settingsState.safFolders.forEach { uriString ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(colors.surfaceGlass)
                                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                            ) {
                                                Text(
                                                    text = formatSafFolderLabel(uriString),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .clip(CircleShape)
                                                        .clickable(role = Role.Button) {
                                                            pendingRemoveSafUri = uriString
                                                        },
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Remove SAF folder access",
                                                        tint = colors.textSecondary,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = colors.borderSubtle)
                            }

                            if (matches("auto", "scan", "cold", "launch", "scanner")) {
                                GlassSettingRow(
                                    title = "Auto-Scan on Cold Launch",
                                    subtitle = "Runs once per cold app process launch after access is granted",
                                    leadingIcon = Icons.Rounded.Radar,
                                    trailing = {
                                        GlassSwitch(
                                            checked = settingsState.autoScanOnColdLaunch,
                                            onCheckedChange = onToggleAutoScan,
                                        )
                                    },
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                            }

                            if (matches("hidden", "folder", "scanner")) {
                                GlassSettingRow(
                                    title = "Include Hidden Folders",
                                    subtitle = "Only where MediaStore or granted SAF folders expose them",
                                    leadingIcon = Icons.Rounded.VisibilityOff,
                                    trailing = {
                                        GlassSwitch(
                                            checked = settingsState.includeHiddenMedia,
                                            onCheckedChange = onToggleIncludeHidden,
                                        )
                                    },
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                            }

                            if (matches("remote", "network", "volume", "scanner")) {
                                GlassSettingRow(
                                    title = "Skip Remote Volumes",
                                    subtitle = "Prefer local shared storage and mounted SD cards",
                                    leadingIcon = Icons.Rounded.FolderOpen,
                                    trailing = {
                                        GlassSwitch(
                                            checked = settingsState.skipRemoteVolumes,
                                            onCheckedChange = onToggleSkipRemote,
                                        )
                                    },
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                            }

                            if (matches("5mb", "small", "skip", "scanner")) {
                                GlassSettingRow(
                                    title = "Skip Clips Under 5 MB",
                                    subtitle = "Hide tiny thumbnails or short status clips from library",
                                    leadingIcon = Icons.Rounded.FolderOpen,
                                    trailing = {
                                        GlassSwitch(
                                            checked = settingsState.skipFilesUnder5Mb,
                                            onCheckedChange = onToggleSkipUnder5Mb,
                                        )
                                    },
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                            }

                            if (matches("scan", "now", "storage", "scanner")) {
                                GlassSettingRow(
                                    title = "Scan Storage Now",
                                    subtitle = scanSummary,
                                    leadingIcon = Icons.Rounded.Radar,
                                    onClick = onScanStorageNow,
                                    trailing = {
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = "Run manual scan",
                                            tint = colors.accentAmberBright,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                // AUDIO & AMPLIFIER SECTION
                if (matches("audio", "volume", "boost", "400", "amplifier", "hearing", "warning", "reset")) {
                    item(key = "section_audio") {
                        GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                            Text(
                                text = "Audio & Amplifier",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            GlassSettingRow(
                                title = "Allow Volume Boost to 400%",
                                subtitle = "App-level digital gain up to 4.0\u00D7 (+12 dB) with soft limiting",
                                leadingIcon = Icons.AutoMirrored.Rounded.VolumeUp,
                                trailing = {
                                    GlassSwitch(
                                        checked = audioDspState.allowBoostTo400,
                                        onCheckedChange = onToggleAllowBoost400,
                                    )
                                },
                            )
                            HorizontalDivider(color = colors.borderSubtle)

                            GlassSettingRow(
                                title = "Hearing Protection Warning",
                                subtitle = "Display safety reminder when amplification exceeds 100%",
                                leadingIcon = Icons.Rounded.WarningAmber,
                                trailing = {
                                    GlassSwitch(
                                        checked = audioDspState.hearingWarningEnabled,
                                        onCheckedChange = onToggleHearingWarning,
                                    )
                                },
                            )
                            HorizontalDivider(color = colors.borderSubtle)

                            GlassSettingRow(
                                title = "Device Audio Effect Status",
                                subtitle = if (audioDspState.audioEffectAvailable) {
                                    "Android LoudnessEnhancer supported \u2022 PCM DSP limiter active"
                                } else {
                                    "LoudnessEnhancer unavailable on this device \u2022 PCM DSP active"
                                },
                                leadingIcon = Icons.Rounded.GraphicEq,
                                trailing = {
                                    Text(
                                        text = if (audioDspState.audioEffectAvailable) "Available" else "PCM Only",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (audioDspState.audioEffectAvailable) colors.successGreen else colors.textSecondary,
                                    )
                                },
                            )
                            HorizontalDivider(color = colors.borderSubtle)

                            GlassSettingRow(
                                title = "Reset Audio to 100%",
                                subtitle = "Current gain: ${audioDspState.volumePercent}% \u2022 ${audioDspState.eqPreset.label} EQ",
                                leadingIcon = Icons.Rounded.Refresh,
                                onClick = {
                                    val isDefault = audioDspState.volumePercent == 100 &&
                                        audioDspState.eqPreset.name == "Flat" &&
                                        !audioDspState.superBassEnabled &&
                                        !audioDspState.loudnessEnhancerEnabled &&
                                        !audioDspState.speechBoosterEnabled
                                    if (isDefault) {
                                        onResetAudioTo100()
                                    } else {
                                        showResetAudioConfirm = true
                                    }
                                },
                                trailing = {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = "Reset audio",
                                        tint = colors.textSecondary,
                                    )
                                },
                            )
                        }
                    }
                }

                // NETWORK & CACHE SECTION
                if (matches("network", "buffer", "cache", "thumbnail", "clear")) {
                    item(key = "section_network") {
                        GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                            Text(
                                text = "Network & Cache",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Stream Buffer Profile",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                NetworkBufferProfile.entries.forEach { profile ->
                                    GlassFilterChip(
                                        label = profile.label,
                                        selected = settingsState.networkBufferProfile == profile,
                                        onClick = { onSelectBufferProfile(profile) },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Configures Media3 ExoPlayer LoadControl for network streams (applies on next playback service session).",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textTertiary,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = colors.borderSubtle)
                            GlassSettingRow(
                                title = "Clear Thumbnail & Preview Cache",
                                subtitle = "Cached previews: ${Formatters.formatBytes(settingsState.thumbnailCacheBytes)} (never deletes your videos)",
                                leadingIcon = Icons.Rounded.DeleteSweep,
                                onClick = { showClearCacheConfirm = true },
                                trailing = {
                                    Icon(
                                        imageVector = Icons.Rounded.Cached,
                                        contentDescription = "Clear thumbnail cache",
                                        tint = colors.textSecondary,
                                    )
                                },
                            )
                        }
                    }
                }

                // GENERAL SECTION
                if (matches("general", "theme", "gesture", "haptic", "vibrate", "touch", "feel", "privacy", "about", "version")) {
                    item(key = "section_general") {
                        GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                            Text(
                                text = "General",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            GlassSettingRow(
                                title = "Theme",
                                subtitle = "Dark Glassmorphism (Obsidian & Warm Amber)",
                                leadingIcon = Icons.Rounded.Palette,
                                trailing = {
                                    Text(
                                        text = "Active",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.accentAmberBright,
                                    )
                                },
                            )
                            HorizontalDivider(color = colors.borderSubtle)

                            GlassSettingRow(
                                title = "Player Gesture Controls",
                                subtitle = "Swipe for brightness/volume & double-tap 10s seek",
                                leadingIcon = Icons.Rounded.Gesture,
                                trailing = {
                                    GlassSwitch(
                                        checked = settingsState.gestureControlsEnabled,
                                        onCheckedChange = onToggleGestures,
                                    )
                                },
                            )
                            HorizontalDivider(color = colors.borderSubtle)

                            GlassSettingRow(
                                title = "Haptic Feedback",
                                subtitle = "Tactile clicks, dial notches & gesture confirmation",
                                leadingIcon = Icons.Rounded.Vibration,
                                trailing = {
                                    GlassSwitch(
                                        checked = settingsState.hapticsEnabled,
                                        onCheckedChange = onToggleHaptics,
                                    )
                                },
                            )
                            HorizontalDivider(color = colors.borderSubtle)

                            GlassSettingRow(
                                title = "Privacy & Scoped Storage",
                                subtitle = "On-device indexing, no background telemetry, open system permissions",
                                leadingIcon = Icons.Rounded.PrivacyTip,
                                onClick = { showPrivacyDialog = true },
                                trailing = {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = "Privacy details",
                                        tint = colors.textSecondary,
                                    )
                                },
                            )
                            HorizontalDivider(color = colors.borderSubtle)

                            GlassSettingRow(
                                title = "About VidGlass",
                                subtitle = "Native Kotlin \u2022 Jetpack Compose \u2022 AndroidX Media3",
                                leadingIcon = Icons.Rounded.Info,
                                trailing = {
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textSecondary,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            GlassBottomBar(
                selectedTab = VidGlassTab.Settings,
                onSelectTab = onSelectTab,
            )
        }
    }

    if (showClearCacheConfirm) {
        GlassConfirmDialog(
            title = "Clear Thumbnail Cache?",
            body = "This removes cached video thumbnails and scrub previews to free app cache space. Your original video files are never modified or deleted.",
            confirmLabel = "Clear Cache",
            onConfirm = {
                onClearCache()
                showClearCacheConfirm = false
            },
            onDismiss = { showClearCacheConfirm = false },
        )
    }

    if (showResetAudioConfirm) {
        GlassConfirmDialog(
            title = "Reset Audio to 100%?",
            body = "This resets in-app amplifier gain to 100%, selects Flat EQ, and turns off Super Bass, Loudness Enhancer, and Speech Booster.",
            confirmLabel = "Reset Audio",
            onConfirm = {
                onResetAudioTo100()
                showResetAudioConfirm = false
            },
            onDismiss = { showResetAudioConfirm = false },
        )
    }

    pendingRemoveSafUri?.let { uriToRemove ->
        GlassConfirmDialog(
            title = "Remove SAF Folder Access?",
            body = "VidGlass will release persisted read access for '${formatSafFolderLabel(uriToRemove)}' and remove its indexed entries from your library. Original files on storage are untouched.",
            confirmLabel = "Remove Access",
            isDestructive = true,
            onConfirm = {
                onRemoveSafFolder(uriToRemove)
                pendingRemoveSafUri = null
            },
            onDismiss = { pendingRemoveSafUri = null },
        )
    }

    if (showPrivacyDialog) {
        GlassConfirmDialog(
            title = "Privacy & Permissions",
            body = "VidGlass uses Android's Scoped Storage (MediaStore and user-selected SAF folders) without requesting All Files Access. Video metadata stays on your device, and stream URLs strip sensitive query parameters from history.",
            confirmLabel = "App Settings",
            onConfirm = {
                showPrivacyDialog = false
                openAndroidAppSettings()
            },
            onDismiss = { showPrivacyDialog = false },
            dismissLabel = "Close",
        )
    }
}

private fun formatSafFolderLabel(treeUriString: String): String {
    val decoded = Uri.decode(treeUriString)
    val treeSegment = decoded.substringAfter("/tree/", missingDelimiterValue = decoded)
    return treeSegment
        .removePrefix("primary:")
        .ifBlank { decoded.substringAfterLast('/') }
}
