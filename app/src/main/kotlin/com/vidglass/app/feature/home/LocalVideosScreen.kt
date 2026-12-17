package com.vidglass.app.feature.home

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import coil3.video.videoFramePercent
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.rememberVidGlassHaptics
import com.vidglass.app.core.designsystem.components.AmbientGlowPlacement
import com.vidglass.app.core.designsystem.components.AnimatedScanProgressBar
import com.vidglass.app.core.designsystem.components.GlassBackground
import com.vidglass.app.core.designsystem.components.GlassBadge
import com.vidglass.app.core.designsystem.components.GlassBottomBar
import com.vidglass.app.core.designsystem.components.GlassCard
import com.vidglass.app.core.designsystem.components.GlassConfirmDialog
import com.vidglass.app.core.designsystem.components.GlassEmptyState
import com.vidglass.app.core.designsystem.components.GlassFilterChip
import com.vidglass.app.core.designsystem.components.GlassLoadingState
import com.vidglass.app.core.designsystem.components.GlassSearchBar
import com.vidglass.app.core.designsystem.components.VidGlassAmberButton
import com.vidglass.app.core.designsystem.components.VidGlassIconButton
import com.vidglass.app.core.designsystem.components.VidGlassSecondaryButton
import com.vidglass.app.core.designsystem.components.VidGlassTab
import com.vidglass.app.core.util.Formatters
import com.vidglass.app.domain.model.ActivePlaybackState
import com.vidglass.app.domain.model.PermissionState
import com.vidglass.app.domain.model.PlaylistSummary
import com.vidglass.app.domain.model.ScanState
import com.vidglass.app.domain.model.VaultUiState
import com.vidglass.app.domain.model.VideoCategory
import com.vidglass.app.domain.model.VideoItem
import com.vidglass.app.domain.model.VideoSortOption

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LocalVideosScreen(
    pagedVideos: LazyPagingItems<VideoItem>,
    permissionState: PermissionState,
    scanState: ScanState,
    isPreviewMode: Boolean,
    selectedCategory: VideoCategory,
    searchQuery: String,
    sortOption: VideoSortOption,
    isGridLayout: Boolean,
    activeFolderFilter: String?,
    activePlaylistName: String?,
    selectedVideoIds: Set<String>,
    playlists: List<PlaylistSummary>,
    vaultState: VaultUiState,
    libraryMessage: String?,
    inaccessibleVideoTitle: String?,
    playbackState: ActivePlaybackState,
    onSearchQueryChange: (String) -> Unit,
    onCategorySelected: (VideoCategory) -> Unit,
    onSortSelected: (VideoSortOption) -> Unit,
    onToggleGridLayout: () -> Unit,
    onClearFolderFilter: () -> Unit,
    onClearPlaylistFilter: () -> Unit,
    onManualScanClick: () -> Unit,
    onRequestVideoPermission: () -> Unit,
    onManageSelectedVideos: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onChooseVideosPicker: () -> Unit,
    onChooseFolderSaf: () -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onToggleVideoSelection: (String) -> Unit,
    onSelectVideoIds: (Collection<String>) -> Unit,
    onClearSelection: () -> Unit,
    onBatchSetFavourites: (Boolean) -> Unit,
    onCreatePlaylistWithVideos: (String, List<String>) -> Unit,
    onAddVideosToPlaylist: (String, String, List<String>) -> Unit,
    onRemoveFromActivePlaylist: (String) -> Unit,
    onCopyVideoToVault: (VideoItem) -> Unit,
    onOpenPrivateVault: () -> Unit,
    onDismissLibraryMessage: () -> Unit,
    onDismissInaccessibleDialog: () -> Unit,
    onMiniPlayerClick: () -> Unit,
    onMiniPlayerPlayPause: () -> Unit,
    onSelectTab: (VidGlassTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing
    var showSortSheet by remember { mutableStateOf(false) }
    var detailsVideo by remember { mutableStateOf<VideoItem?>(null) }
    var playlistTargetVideoIds by remember { mutableStateOf<List<String>?>(null) }

    val isMultiSelectActive = selectedVideoIds.isNotEmpty()
    val headerTitle = activePlaylistName ?: activeFolderFilter ?: "Local Videos"
    val headerSubtitle = when {
        activePlaylistName != null -> "Playlist"
        activeFolderFilter != null -> "Filtered by folder"
        else -> null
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
                contentPadding = PaddingValues(
                    start = spacing.md,
                    end = spacing.md,
                    top = spacing.md,
                    bottom = spacing.md,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                item(key = "header") {
                    if (isMultiSelectActive) {
                        MultiSelectActionHeader(
                            selectedCount = selectedVideoIds.size,
                            onSelectAllVisible = {
                                val visibleIds = buildList {
                                    for (i in 0 until pagedVideos.itemCount) {
                                        pagedVideos.peek(i)?.id?.let { add(it) }
                                    }
                                }
                                onSelectVideoIds(visibleIds)
                            },
                            onFavouriteSelected = { onBatchSetFavourites(true) },
                            onAddToPlaylist = { playlistTargetVideoIds = selectedVideoIds.toList() },
                            onClear = onClearSelection,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = headerTitle,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (headerSubtitle != null) {
                                    Text(
                                        text = headerSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.accentAmberBright,
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (activeFolderFilter != null || activePlaylistName != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(colors.surfaceGlassStrong)
                                            .border(1.dp, colors.borderWarm, RoundedCornerShape(999.dp))
                                            .clickable(role = Role.Button) {
                                                if (activePlaylistName != null) {
                                                    onClearPlaylistFilter()
                                                } else {
                                                    onClearFolderFilter()
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = "All",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.accentAmberBright,
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear filter",
                                            tint = colors.accentAmberBright,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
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
                }

                if (libraryMessage != null) {
                    item(key = "library_feedback") {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            warmHighlight = true,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = libraryMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss message",
                                    tint = colors.textSecondary,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clickable(role = Role.Button, onClick = onDismissLibraryMessage),
                                )
                            }
                        }
                    }
                }

                item(key = "search_bar") {
                    GlassSearchBar(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        placeholder = "Search video titles, folders...",
                        trailingActionIcon = Icons.Rounded.Tune,
                        trailingActionDescription = "Sort videos",
                        onTrailingActionClick = { showSortSheet = true },
                    )
                }

                if (activePlaylistName == null) {
                    item(key = "scan_card") {
                        StorageScanHeroCard(
                            permissionState = permissionState,
                            scanState = scanState,
                            isPreviewMode = isPreviewMode,
                            onScanNow = onManualScanClick,
                            onGrantAccess = {
                                if ((permissionState as? PermissionState.Denied)?.isPermanentlyDenied == true) {
                                    onOpenAppSettings()
                                } else {
                                    onRequestVideoPermission()
                                }
                            },
                        )
                    }
                }

                if (permissionState is PermissionState.PartialAccess) {
                    item(key = "partial_access_banner") {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            warmHighlight = true,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Selected Videos Only",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.accentAmberBright,
                                    )
                                    Text(
                                        text = "VidGlass can access only the videos you selected in Android.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                    )
                                }
                                VidGlassSecondaryButton(
                                    text = "Manage",
                                    onClick = onManageSelectedVideos,
                                )
                            }
                        }
                    }
                }

                if (activePlaylistName == null) {
                    item(key = "categories") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 2.dp),
                        ) {
                            items(VideoCategory.entries, key = { it.name }) { category ->
                                GlassFilterChip(
                                    label = category.label,
                                    selected = category == selectedCategory,
                                    onClick = { onCategorySelected(category) },
                                )
                            }
                        }
                    }
                }

                if (pagedVideos.itemCount == 0 && scanState is ScanState.Scanning) {
                    item(key = "scanning_loading_state") {
                        GlassLoadingState(label = "Indexing accessible shared videos...")
                    }
                } else if (pagedVideos.itemCount == 0 && !permissionState.hasAnyVideoAccess) {
                    item(key = "permission_denied_state") {
                        val permanentlyDenied = (permissionState as? PermissionState.Denied)?.isPermanentlyDenied == true
                        GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = colors.accentAmberBright,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = if (permanentlyDenied) "Video Access Disabled" else "Video Access Needed",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = if (permanentlyDenied) {
                                        "Allow Videos access in Android App Settings to scan shared storage automatically, or pick videos/folders manually below."
                                    } else {
                                        "Grant read-only video access to scan accessible shared storage once per launch, or use the manual pickers below."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                )
                                VidGlassAmberButton(
                                    text = if (permanentlyDenied) "Open App Settings" else "Grant Video Access",
                                    leadingIcon = if (permanentlyDenied) Icons.Rounded.Settings else Icons.Rounded.Radar,
                                    onClick = if (permanentlyDenied) onOpenAppSettings else onRequestVideoPermission,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    VidGlassSecondaryButton(
                                        text = "Choose Videos",
                                        leadingIcon = Icons.Rounded.VideoLibrary,
                                        onClick = onChooseVideosPicker,
                                        modifier = Modifier.weight(1f),
                                    )
                                    VidGlassSecondaryButton(
                                        text = "Pick Folder",
                                        leadingIcon = Icons.Rounded.FolderOpen,
                                        onClick = onChooseFolderSaf,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                } else if (pagedVideos.itemCount == 0) {
                    item(key = "empty_videos") {
                        val hasFilter = searchQuery.isNotBlank() ||
                            selectedCategory != VideoCategory.All ||
                            activeFolderFilter != null ||
                            activePlaylistName != null
                        GlassEmptyState(
                            icon = Icons.Rounded.VideoLibrary,
                            title = if (searchQuery.isNotBlank()) "No Matching Videos" else "No Videos Found",
                            description = when {
                                searchQuery.isNotBlank() ->
                                    "No titles or folders match \"$searchQuery\". Try clearing your search or category filter."
                                activePlaylistName != null ->
                                    "This playlist has no accessible videos yet. Long-press any video in Local Videos to add it."
                                selectedCategory == VideoCategory.ContinueWatching ->
                                    "Videos you pause partway through will appear here for quick resume."
                                selectedCategory == VideoCategory.Favourites ->
                                    "Tap the heart icon on any video to pin it to Favourites."
                                else ->
                                    "No accessible videos were found in this view. Add a video to shared storage, pick a folder via SAF, or clear filters."
                            },
                            actionLabel = if (hasFilter) "Reset Filters" else "Pick Folder",
                            onAction = {
                                if (hasFilter) {
                                    onSearchQueryChange("")
                                    onCategorySelected(VideoCategory.All)
                                    onClearFolderFilter()
                                    onClearPlaylistFilter()
                                } else {
                                    onChooseFolderSaf()
                                }
                            },
                        )
                    }
                } else if (isGridLayout) {
                    val rowCount = (pagedVideos.itemCount + 1) / 2
                    items(
                        count = rowCount,
                        key = { rowIndex ->
                            val first = pagedVideos.peek(rowIndex * 2)?.id ?: "grid-a-$rowIndex"
                            val second = if (rowIndex * 2 + 1 < pagedVideos.itemCount) {
                                pagedVideos.peek(rowIndex * 2 + 1)?.id ?: "grid-b-$rowIndex"
                            } else {
                                "empty"
                            }
                            "$first-$second"
                        },
                    ) { rowIndex ->
                        val firstIdx = rowIndex * 2
                        val secondIdx = firstIdx + 1
                        val firstItem = pagedVideos[firstIdx]
                        val secondItem = if (secondIdx < pagedVideos.itemCount) pagedVideos[secondIdx] else null
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (firstItem != null) {
                                VideoLibraryGridCard(
                                    video = firstItem,
                                    selected = firstItem.id in selectedVideoIds,
                                    multiSelectMode = isMultiSelectActive,
                                    onClick = {
                                        if (isMultiSelectActive) {
                                            onToggleVideoSelection(firstItem.id)
                                        } else {
                                            onVideoClick(firstItem)
                                        }
                                    },
                                    onLongClick = { onToggleVideoSelection(firstItem.id) },
                                    onToggleFavourite = { onToggleFavourite(firstItem.id) },
                                    onOpenDetails = { detailsVideo = firstItem },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                            if (secondItem != null) {
                                VideoLibraryGridCard(
                                    video = secondItem,
                                    selected = secondItem.id in selectedVideoIds,
                                    multiSelectMode = isMultiSelectActive,
                                    onClick = {
                                        if (isMultiSelectActive) {
                                            onToggleVideoSelection(secondItem.id)
                                        } else {
                                            onVideoClick(secondItem)
                                        }
                                    },
                                    onLongClick = { onToggleVideoSelection(secondItem.id) },
                                    onToggleFavourite = { onToggleFavourite(secondItem.id) },
                                    onOpenDetails = { detailsVideo = secondItem },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(
                        count = pagedVideos.itemCount,
                        key = pagedVideos.itemKey { it.id },
                    ) { index ->
                        val item = pagedVideos[index] ?: return@items
                        VideoLibraryRowCard(
                            video = item,
                            selected = item.id in selectedVideoIds,
                            multiSelectMode = isMultiSelectActive,
                            onClick = {
                                if (isMultiSelectActive) {
                                    onToggleVideoSelection(item.id)
                                } else {
                                    onVideoClick(item)
                                }
                            },
                            onLongClick = { onToggleVideoSelection(item.id) },
                            onToggleFavourite = { onToggleFavourite(item.id) },
                            onOpenDetails = { detailsVideo = item },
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
                selectedTab = VidGlassTab.Home,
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
                    text = "Sort Videos",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                VideoSortOption.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.RadioButton) {
                                onSortSelected(option)
                                showSortSheet = false
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = option == sortOption,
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

    detailsVideo?.let { video ->
        VideoDetailsBottomSheet(
            video = video,
            vaultState = vaultState,
            isInActivePlaylist = activePlaylistName != null,
            onDismiss = { detailsVideo = null },
            onPlay = {
                detailsVideo = null
                onVideoClick(video)
            },
            onToggleFavourite = {
                onToggleFavourite(video.id)
                detailsVideo = video.copy(isFavourite = !video.isFavourite)
            },
            onAddToPlaylist = {
                detailsVideo = null
                playlistTargetVideoIds = listOf(video.id)
            },
            onRemoveFromPlaylist = {
                detailsVideo = null
                onRemoveFromActivePlaylist(video.id)
            },
            onCopyToPrivateVault = {
                detailsVideo = null
                if (vaultState.isConfigured && vaultState.isUnlocked) {
                    onCopyVideoToVault(video)
                } else {
                    onOpenPrivateVault()
                }
            },
        )
    }

    playlistTargetVideoIds?.let { targetIds ->
        AddToPlaylistBottomSheet(
            playlists = playlists,
            videoCount = targetIds.size,
            onDismiss = { playlistTargetVideoIds = null },
            onSelectPlaylist = { playlist ->
                onAddVideosToPlaylist(playlist.id, playlist.name, targetIds)
                playlistTargetVideoIds = null
            },
            onCreatePlaylist = { name ->
                onCreatePlaylistWithVideos(name, targetIds)
                playlistTargetVideoIds = null
            },
        )
    }

    if (inaccessibleVideoTitle != null) {
        GlassConfirmDialog(
            title = "Video Unavailable",
            body = "\"$inaccessibleVideoTitle\" could not be opened. It may have been moved, deleted, or had its Android photo/video access revoked. Run a scan to refresh your library.",
            confirmLabel = "Scan Now",
            onConfirm = {
                onDismissInaccessibleDialog()
                onManualScanClick()
            },
            onDismiss = onDismissInaccessibleDialog,
            dismissLabel = "Close",
        )
    }
}

@Composable
private fun MultiSelectActionHeader(
    selectedCount: Int,
    onSelectAllVisible: () -> Unit,
    onFavouriteSelected: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = VidGlassTheme.colors
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        warmHighlight = true,
        strongSurface = true,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VidGlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Exit multi-select",
                    onClick = onClear,
                    size = 40.dp,
                    iconSize = 18.dp,
                )
                Text(
                    text = "$selectedCount selected",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VidGlassIconButton(
                    icon = Icons.Rounded.SelectAll,
                    contentDescription = "Select all visible videos",
                    onClick = onSelectAllVisible,
                    size = 40.dp,
                    iconSize = 19.dp,
                )
                VidGlassIconButton(
                    icon = Icons.Rounded.Favorite,
                    contentDescription = "Favourite selected videos",
                    onClick = onFavouriteSelected,
                    highlighted = true,
                    size = 40.dp,
                    iconSize = 19.dp,
                )
                VidGlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = "Add selected videos to playlist",
                    onClick = onAddToPlaylist,
                    highlighted = true,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoDetailsBottomSheet(
    video: VideoItem,
    vaultState: VaultUiState,
    isInActivePlaylist: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavourite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: () -> Unit,
    onCopyToPrivateVault: () -> Unit,
) {
    val colors = VidGlassTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15161B),
        contentColor = colors.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            HorizontalDivider(color = colors.borderSubtle)

            DetailMetadataRow("Duration", Formatters.formatDuration(video.durationMs))
            DetailMetadataRow("Resolution", Formatters.formatResolutionFull(video.width, video.height))
            DetailMetadataRow("File Size", Formatters.formatBytes(video.sizeBytes))
            DetailMetadataRow(
                "Location",
                video.relativePath.ifBlank { video.folderName },
            )
            DetailMetadataRow("MIME Type", video.mimeType.ifBlank { "video/*" })
            DetailMetadataRow("Modified", Formatters.formatModifiedDate(video.dateModifiedEpochSec))
            DetailMetadataRow("Storage Volume", video.volumeName)

            Spacer(modifier = Modifier.height(6.dp))

            VidGlassAmberButton(
                text = "Play Video",
                leadingIcon = Icons.Rounded.PlayArrow,
                onClick = onPlay,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VidGlassSecondaryButton(
                    text = if (video.isFavourite) "Unfavourite" else "Favourite",
                    leadingIcon = if (video.isFavourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    onClick = onToggleFavourite,
                    modifier = Modifier.weight(1f),
                )
                VidGlassSecondaryButton(
                    text = "Add to Playlist",
                    leadingIcon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    onClick = onAddToPlaylist,
                    modifier = Modifier.weight(1f),
                )
            }

            VidGlassSecondaryButton(
                text = when {
                    vaultState.isConfigured && vaultState.isUnlocked -> "Copy to Private Vault (Encrypted)"
                    vaultState.isConfigured -> "Unlock Private Vault to Copy"
                    else -> "Set Up Private Vault"
                },
                leadingIcon = Icons.Rounded.EnhancedEncryption,
                onClick = onCopyToPrivateVault,
                modifier = Modifier.fillMaxWidth(),
            )

            if (isInActivePlaylist) {
                VidGlassSecondaryButton(
                    text = "Remove from This Playlist",
                    leadingIcon = Icons.Rounded.Close,
                    onClick = onRemoveFromPlaylist,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DetailMetadataRow(label: String, value: String) {
    val colors = VidGlassTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
            modifier = Modifier.width(116.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistBottomSheet(
    playlists: List<PlaylistSummary>,
    videoCount: Int,
    onDismiss: () -> Unit,
    onSelectPlaylist: (PlaylistSummary) -> Unit,
    onCreatePlaylist: (String) -> Unit,
) {
    val colors = VidGlassTheme.colors
    var newName by rememberSaveable { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15161B),
        contentColor = colors.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (videoCount > 0) {
                    "Add $videoCount ${if (videoCount == 1) "Video" else "Videos"} to Playlist"
                } else {
                    "Create New Playlist"
                },
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { if (it.length <= 40) newName = it },
                    placeholder = { Text("New playlist name...") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accentAmberBright,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                    ),
                    modifier = Modifier.weight(1f),
                )
                VidGlassAmberButton(
                    text = "Create",
                    leadingIcon = Icons.Rounded.Add,
                    enabled = newName.trim().isNotEmpty(),
                    onClick = { onCreatePlaylist(newName.trim()) },
                )
            }

            if (playlists.isNotEmpty() && videoCount > 0) {
                HorizontalDivider(color = colors.borderSubtle)
                Text(
                    text = "Existing Playlists",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
                playlists.forEach { pl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceGlass)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { onSelectPlaylist(pl) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            contentDescription = null,
                            tint = colors.accentAmberBright,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pl.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${pl.videoCount} ${if (pl.videoCount == 1) "video" else "videos"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StorageScanHeroCard(
    permissionState: PermissionState,
    scanState: ScanState,
    isPreviewMode: Boolean,
    onScanNow: () -> Unit,
    onGrantAccess: () -> Unit,
) {
    val colors = VidGlassTheme.colors
    val isScanning = scanState is ScanState.Scanning
    val hasAccess = permissionState.hasAnyVideoAccess

    val countHeadline = when (scanState) {
        is ScanState.Complete -> "${scanState.totalCount} Videos"
        is ScanState.PartialAccess -> "${scanState.totalCount} Selected"
        is ScanState.Scanning -> "${scanState.scannedCount} Found..."
        ScanState.WaitingForPermission -> "Access Needed"
        is ScanState.Failed -> "Scan Failed"
        ScanState.Cancelled -> "Scan Cancelled"
        ScanState.Idle -> "Ready to Scan"
    }
    val statusDetail = when (scanState) {
        is ScanState.Complete -> {
            val modeTag = if (isPreviewMode) "Preview Index" else "Scan Complete"
            "$modeTag \u2022 ${Formatters.formatBytes(scanState.totalBytes)}"
        }
        is ScanState.PartialAccess -> "Partial Access \u2022 ${Formatters.formatBytes(scanState.totalBytes)}"
        is ScanState.Scanning -> "Scanning ${scanState.currentVolume ?: "shared storage"}..."
        ScanState.WaitingForPermission -> "Grant video access to enable auto-scan"
        is ScanState.Failed -> scanState.message
        ScanState.Cancelled -> "Manual scan cancelled"
        ScanState.Idle -> "Auto-scan runs once per cold launch"
    }
    val statusDotColor = when (scanState) {
        is ScanState.Complete -> colors.successGreen
        is ScanState.PartialAccess -> colors.boostCaution
        is ScanState.Scanning -> colors.accentAmberBright
        is ScanState.Failed -> colors.boostDanger
        else -> colors.textTertiary
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        warmHighlight = true,
        strongSurface = true,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Device Storage Scan",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
                Text(
                    text = countHeadline,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                AnimatedScanProgressBar(
                    isScanning = isScanning,
                    progress = when (scanState) {
                        is ScanState.Complete, is ScanState.PartialAccess -> 1f
                        else -> 0.12f
                    },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusDotColor),
                    )
                    Text(
                        text = statusDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .size(width = 88.dp, height = 84.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(colors.accentAmberBright, colors.accentCopper),
                        ),
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                    .clickable(enabled = !isScanning, role = Role.Button) {
                        if (hasAccess) onScanNow() else onGrantAccess()
                    }
                    .padding(8.dp),
            ) {
                if (isScanning) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp),
                    )
                } else {
                    Icon(
                        imageVector = if (hasAccess) Icons.Rounded.Radar else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        isScanning -> "Scanning"
                        hasAccess -> "Scan Now"
                        else -> "Grant"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoLibraryRowCard(
    video: VideoItem,
    selected: Boolean,
    multiSelectMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val resBadge = Formatters.resolutionBadge(video.width, video.height)
    val durationLabel = Formatters.formatDuration(video.durationMs)
    val sizeLabel = Formatters.formatBytes(video.sizeBytes)
    val progress = if (video.durationMs > 0L && video.lastPositionMs > 0L) {
        (video.lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val haptics = rememberVidGlassHaptics()
    val shape = remember { RoundedCornerShape(14.dp) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.accentAmber.copy(alpha = 0.14f) else colors.surfaceGlass)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.accentAmberBright else colors.borderSubtle,
                shape = shape,
            )
            .combinedClickable(
                onClick = {
                    haptics.tap()
                    onClick()
                },
                onLongClick = {
                    haptics.longPress()
                    onLongClick()
                },
            )
            .padding(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box {
                VideoThumbnailPlaceholder(
                    seed = video.accentSeed,
                    resolutionBadge = resBadge,
                    progressFraction = progress,
                    contentUri = video.contentUri,
                    cacheKey = video.thumbnailCacheKey,
                    modifier = Modifier.size(width = 96.dp, height = 60.dp),
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = colors.accentAmberBright,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.7f)),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$resBadge \u2022 $durationLabel \u2022 $sizeLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = video.folderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!multiSelectMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                haptics.tick()
                                onToggleFavourite()
                            },
                    ) {
                        Icon(
                            imageVector = if (video.isFavourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (video.isFavourite) "Remove favourite" else "Add favourite",
                            tint = if (video.isFavourite) colors.accentAmberBright else colors.textTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onOpenDetails),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Video details",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoLibraryGridCard(
    video: VideoItem,
    selected: Boolean,
    multiSelectMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val resBadge = Formatters.resolutionBadge(video.width, video.height)
    val durationLabel = Formatters.formatDuration(video.durationMs)
    val progress = if (video.durationMs > 0L && video.lastPositionMs > 0L) {
        (video.lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val haptics = rememberVidGlassHaptics()
    val shape = remember { RoundedCornerShape(14.dp) }
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.accentAmber.copy(alpha = 0.14f) else colors.surfaceGlass)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.accentAmberBright else colors.borderSubtle,
                shape = shape,
            )
            .combinedClickable(
                onClick = {
                    haptics.tap()
                    onClick()
                },
                onLongClick = {
                    haptics.longPress()
                    onLongClick()
                },
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            VideoThumbnailPlaceholder(
                seed = video.accentSeed,
                resolutionBadge = resBadge,
                progressFraction = progress,
                contentUri = video.contentUri,
                cacheKey = video.thumbnailCacheKey,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f),
            )
            GlassBadge(
                text = durationLabel,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = colors.accentAmberBright,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.7f)),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${video.folderName} \u2022 ${Formatters.formatBytes(video.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!multiSelectMode) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            haptics.tick()
                            onToggleFavourite()
                        },
                ) {
                    Icon(
                        imageVector = if (video.isFavourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (video.isFavourite) "Remove favourite" else "Add favourite",
                        tint = if (video.isFavourite) colors.accentAmberBright else colors.textTertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onOpenDetails),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Video details",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun VideoThumbnailPlaceholder(
    seed: Int,
    resolutionBadge: String,
    progressFraction: Float,
    modifier: Modifier = Modifier,
    contentUri: String? = null,
    cacheKey: String? = null,
) {
    val colors = VidGlassTheme.colors
    val context = LocalContext.current
    val palette = when (seed % 6) {
        1 -> listOf(Color(0xFF3E3548), Color(0xFF9C5E36), Color(0xFF1D1E26))
        2 -> listOf(Color(0xFF28364A), Color(0xFF6B4C35), Color(0xFF161820))
        3 -> listOf(Color(0xFF2D2735), Color(0xFF475569), Color(0xFF17181E))
        4 -> listOf(Color(0xFF3D2E28), Color(0xFFB4652A), Color(0xFF1B1B22))
        5 -> listOf(Color(0xFF22303C), Color(0xFF524136), Color(0xFF14151B))
        else -> listOf(Color(0xFF2C2A34), Color(0xFF7A4A28), Color(0xFF16171C))
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(palette))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
    ) {
        Icon(
            imageVector = Icons.Rounded.Movie,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.28f),
            modifier = Modifier
                .align(Alignment.Center)
                .size(24.dp),
        )
        if (!contentUri.isNullOrBlank() && contentUri.startsWith("content://")) {
            val request = remember(contentUri, cacheKey) {
                ImageRequest.Builder(context)
                    .data(Uri.parse(contentUri))
                    .size(320, 200)
                    .precision(Precision.INEXACT)
                    .apply {
                        if (!cacheKey.isNullOrBlank()) {
                            memoryCacheKey(cacheKey)
                            diskCacheKey(cacheKey)
                        }
                    }
                    .videoFramePercent(0.15)
                    .crossfade(160)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        GlassBadge(
            text = resolutionBadge,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp),
        )
        if (progressFraction > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.Black.copy(alpha = 0.55f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction)
                        .height(3.dp)
                        .background(colors.accentAmberBright),
                )
            }
        }
    }
}

@Composable
fun MiniPlayerBar(
    playbackState: ActivePlaybackState,
    onClick: () -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = VidGlassTheme.radii.md,
        warmHighlight = true,
        strongSurface = true,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.accentAmber.copy(alpha = 0.18f))
                    .border(1.dp, colors.borderWarm, RoundedCornerShape(9.dp)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = colors.accentAmberBright,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (playbackState.isPlaying) "Now Playing" else "Paused",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accentAmberBright,
                )
                Text(
                    text = playbackState.activeTitle ?: "Active Video",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceGlassStrong)
                    .border(1.dp, colors.borderSubtle, CircleShape)
                    .clickable(role = Role.Button, onClick = onPlayPause),
            ) {
                Icon(
                    imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playbackState.isPlaying) "Pause playback" else "Resume playback",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
