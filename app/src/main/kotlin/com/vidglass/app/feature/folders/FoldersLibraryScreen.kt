package com.vidglass.app.feature.folders

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.components.AmbientGlowPlacement
import com.vidglass.app.core.designsystem.components.GlassBackground
import com.vidglass.app.core.designsystem.components.GlassBadge
import com.vidglass.app.core.designsystem.components.GlassBottomBar
import com.vidglass.app.core.designsystem.components.GlassCard
import com.vidglass.app.core.designsystem.components.GlassConfirmDialog
import com.vidglass.app.core.designsystem.components.GlassEmptyState
import com.vidglass.app.core.designsystem.components.GlassSearchBar
import com.vidglass.app.core.designsystem.components.VidGlassIconButton
import com.vidglass.app.core.designsystem.components.VidGlassTab
import com.vidglass.app.core.util.Formatters
import com.vidglass.app.domain.model.ActivePlaybackState
import com.vidglass.app.domain.model.FolderSortOption
import com.vidglass.app.domain.model.FolderSummary
import com.vidglass.app.domain.model.PermissionState
import com.vidglass.app.domain.model.PlaylistSummary
import com.vidglass.app.domain.model.StorageSummary
import com.vidglass.app.domain.model.VaultUiState
import com.vidglass.app.feature.home.AddToPlaylistBottomSheet
import com.vidglass.app.feature.home.MiniPlayerBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersLibraryScreen(
    folders: List<FolderSummary>,
    playlists: List<PlaylistSummary>,
    storageSummary: StorageSummary,
    permissionState: PermissionState,
    folderSortOption: FolderSortOption,
    isGridLayout: Boolean,
    vaultState: VaultUiState,
    playbackState: ActivePlaybackState,
    onFolderClick: (String) -> Unit,
    onPlaylistClick: (PlaylistSummary) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (PlaylistSummary) -> Unit,
    onFolderSortSelected: (FolderSortOption) -> Unit,
    onToggleGridLayout: () -> Unit,
    onOpenPrivateVault: () -> Unit,
    onRequestVideoPermission: () -> Unit,
    onChooseFolderSaf: () -> Unit,
    onMiniPlayerClick: () -> Unit,
    onMiniPlayerPlayPause: () -> Unit,
    onSelectTab: (VidGlassTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSortSheet by remember { mutableStateOf(false) }
    var showNewPlaylistSheet by remember { mutableStateOf(false) }
    var playlistToDelete by remember { mutableStateOf<PlaylistSummary?>(null) }

    val filteredFolders = remember(folders, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) folders else folders.filter { it.name.contains(q, ignoreCase = true) }
    }

    val usedFraction = if (storageSummary.deviceTotalBytes > 0L) {
        (storageSummary.deviceUsedBytes.toFloat() / storageSummary.deviceTotalBytes.toFloat()).coerceIn(0.02f, 1f)
    } else {
        0.1f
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
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                item(key = "folders_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Folders & Library",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.textPrimary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VidGlassIconButton(
                                icon = Icons.Rounded.Tune,
                                contentDescription = "Sort folders",
                                onClick = { showSortSheet = true },
                                size = 44.dp,
                                iconSize = 20.dp,
                            )
                            VidGlassIconButton(
                                icon = if (isGridLayout) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                contentDescription = if (isGridLayout) "Switch to list view" else "Switch to grid view",
                                onClick = onToggleGridLayout,
                                size = 44.dp,
                                iconSize = 20.dp,
                            )
                        }
                    }
                }

                item(key = "folders_search") {
                    GlassSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Search video folders...",
                    )
                }

                item(key = "storage_summary") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        warmHighlight = true,
                        strongSurface = true,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column {
                                Text(
                                    text = "Storage Usage",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${Formatters.formatBytes(storageSummary.deviceUsedBytes)} of ${Formatters.formatBytes(storageSummary.deviceTotalBytes)}",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                )
                            }
                            Text(
                                text = "(${Formatters.formatBytes(storageSummary.indexedVideoBytes)} Videos)",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.accentAmberBright,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.10f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(usedFraction)
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(colors.accentCopper, colors.accentAmberBright),
                                        ),
                                    ),
                            )
                        }
                    }
                }

                // Playlists strip (real Room playlists + New Playlist button)
                item(key = "playlists_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Playlists",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textSecondary,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.surfaceGlassStrong)
                                    .border(1.dp, colors.borderWarm, RoundedCornerShape(999.dp))
                                    .clickable(role = Role.Button) { showNewPlaylistSheet = true }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "New playlist",
                                    tint = colors.accentAmberBright,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "New Playlist",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accentAmberBright,
                                )
                            }
                        }

                        if (playlists.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(playlists, key = { it.id }) { pl ->
                                    GlassCard(
                                        cornerRadius = VidGlassTheme.radii.md,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        onClick = { onPlaylistClick(pl) },
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                                contentDescription = null,
                                                tint = colors.accentAmberBright,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Column {
                                                Text(
                                                    text = pl.name,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = colors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "${pl.videoCount} ${if (pl.videoCount == 1) "video" else "videos"}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.textSecondary,
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete playlist",
                                                tint = colors.textTertiary,
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clickable(role = Role.Button) { playlistToDelete = pl },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (filteredFolders.isEmpty()) {
                    item(key = "empty_folders") {
                        val noPermission = !permissionState.hasAnyVideoAccess
                        GlassEmptyState(
                            icon = Icons.Rounded.FolderOff,
                            title = when {
                                searchQuery.isNotBlank() -> "No Matching Folders"
                                noPermission -> "Video Access Needed"
                                else -> "No Indexed Folders Yet"
                            },
                            description = when {
                                searchQuery.isNotBlank() ->
                                    "No indexed folders match your search."
                                noPermission ->
                                    "Grant read-only video access to index shared folders, or pick an individual folder using Android's folder picker."
                                else ->
                                    "Accessible shared video folders and user-selected SAF folders will appear here after scanning."
                            },
                            actionLabel = when {
                                searchQuery.isNotBlank() -> "Clear Search"
                                noPermission -> "Grant Video Access"
                                else -> "Pick Folder"
                            },
                            onAction = {
                                when {
                                    searchQuery.isNotBlank() -> searchQuery = ""
                                    noPermission -> onRequestVideoPermission()
                                    else -> onChooseFolderSaf()
                                }
                            },
                        )
                    }
                    item(key = "vault_empty_row") {
                        PrivateVaultCard(
                            vaultState = vaultState,
                            onClick = onOpenPrivateVault,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else if (isGridLayout) {
                    val cards: List<FolderGridEntry> = filteredFolders.map { FolderGridEntry.RealFolder(it) } +
                        FolderGridEntry.PrivateVaultEntry
                    val rows = cards.chunked(2)
                    items(rows, key = { row -> row.joinToString("-") { it.key } }) { rowEntries ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowEntries.forEach { entry ->
                                when (entry) {
                                    is FolderGridEntry.RealFolder -> FolderGridCard(
                                        folder = entry.folder,
                                        onClick = { onFolderClick(entry.folder.name) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    FolderGridEntry.PrivateVaultEntry -> PrivateVaultCard(
                                        vaultState = vaultState,
                                        onClick = onOpenPrivateVault,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (rowEntries.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(filteredFolders, key = { it.id }) { folder ->
                        FolderListRow(
                            folder = folder,
                            onClick = { onFolderClick(folder.name) },
                        )
                    }
                    item(key = "vault_list_row") {
                        PrivateVaultCard(
                            vaultState = vaultState,
                            onClick = onOpenPrivateVault,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (playbackState.hasActiveSession) {
                MiniPlayerBar(
                    playbackState = playbackState,
                    onClick = onMiniPlayerClick,
                    onPlayPause = onMiniPlayerPlayPause,
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = 6.dp),
                )
            }

            GlassBottomBar(
                selectedTab = VidGlassTab.Library,
                onSelectTab = onSelectTab,
            )
        }
    }

    if (showSortSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSortSheet = false },
            containerColor = Color(0xFF15161B),
            contentColor = colors.textPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Sort Folders",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                FolderSortOption.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.RadioButton) {
                                onFolderSortSelected(option)
                                showSortSheet = false
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = option == folderSortOption,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = colors.accentAmberBright,
                                unselectedColor = colors.textSecondary,
                            ),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textPrimary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showNewPlaylistSheet) {
        AddToPlaylistBottomSheet(
            playlists = emptyList(),
            videoCount = 0,
            onDismiss = { showNewPlaylistSheet = false },
            onSelectPlaylist = {},
            onCreatePlaylist = { name ->
                onCreatePlaylist(name)
                showNewPlaylistSheet = false
            },
        )
    }

    playlistToDelete?.let { pl ->
        GlassConfirmDialog(
            title = "Delete Playlist?",
            body = "Delete playlist \"${pl.name}\"? Your original video files are never deleted.",
            confirmLabel = "Delete",
            onConfirm = {
                onDeletePlaylist(pl)
                playlistToDelete = null
            },
            onDismiss = { playlistToDelete = null },
            isDestructive = true,
        )
    }
}

private sealed interface FolderGridEntry {
    val key: String
    data class RealFolder(val folder: FolderSummary) : FolderGridEntry {
        override val key: String = folder.id
    }
    data object PrivateVaultEntry : FolderGridEntry {
        override val key: String = "private_vault"
    }
}

@Composable
private fun FolderGridCard(
    folder: FolderSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    GlassCard(
        modifier = modifier,
        cornerRadius = VidGlassTheme.radii.md,
        contentPadding = PaddingValues(14.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = colors.accentAmberBright,
                modifier = Modifier.size(34.dp),
            )
            if (folder.isSafFolder) {
                GlassBadge(text = "SAF", highlighted = true)
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = folder.name,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "${folder.videoCount} ${if (folder.videoCount == 1) "Video" else "Videos"} \u2022 ${Formatters.formatBytes(folder.totalBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FolderListRow(
    folder: FolderSummary,
    onClick: () -> Unit,
) {
    val colors = VidGlassTheme.colors
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = VidGlassTheme.radii.md,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = colors.accentAmberBright,
                modifier = Modifier.size(28.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${folder.videoCount} ${if (folder.videoCount == 1) "Video" else "Videos"} \u2022 ${Formatters.formatBytes(folder.totalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            if (folder.isSafFolder) {
                GlassBadge(text = "SAF", highlighted = true)
            }
        }
    }
}

@Composable
private fun PrivateVaultCard(
    vaultState: VaultUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    GlassCard(
        modifier = modifier,
        cornerRadius = VidGlassTheme.radii.md,
        warmHighlight = true,
        contentPadding = PaddingValues(14.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accentAmber.copy(alpha = 0.16f))
                    .border(1.dp, colors.borderWarm, RoundedCornerShape(10.dp)),
            ) {
                Icon(
                    imageVector = if (vaultState.isUnlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                    contentDescription = if (vaultState.isUnlocked) "Unlocked Private Vault" else "Locked Private Vault",
                    tint = colors.accentAmberBright,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (vaultState.isConfigured) {
                GlassBadge(
                    text = if (vaultState.isUnlocked) "OPEN" else "AES-GCM",
                    highlighted = vaultState.isUnlocked,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Private Vault",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = vaultState.cardSubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = if (vaultState.isUnlocked) colors.accentAmberBright else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
