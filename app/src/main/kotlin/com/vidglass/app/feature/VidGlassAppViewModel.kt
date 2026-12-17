package com.vidglass.app.feature

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.vidglass.app.data.local.prefs.FoundationPreferences
import com.vidglass.app.di.AppContainer
import com.vidglass.app.domain.model.ActivePlaybackState
import com.vidglass.app.domain.model.AppSettingsState
import com.vidglass.app.domain.model.AspectRatioMode
import com.vidglass.app.domain.model.AudioDspState
import com.vidglass.app.domain.model.EqPreset
import com.vidglass.app.domain.model.FolderSortOption
import com.vidglass.app.domain.model.FolderSummary
import com.vidglass.app.domain.model.NetworkBufferProfile
import com.vidglass.app.domain.model.PermissionState
import com.vidglass.app.domain.model.PlaybackProgressState
import com.vidglass.app.domain.model.PlaybackToolsState
import com.vidglass.app.domain.model.PlaylistSummary
import com.vidglass.app.domain.model.ScanState
import com.vidglass.app.domain.model.StorageSummary
import com.vidglass.app.domain.model.StreamEntry
import com.vidglass.app.domain.model.SubtitleColorOption
import com.vidglass.app.domain.model.SubtitleSizeOption
import com.vidglass.app.domain.model.VaultLockPolicy
import com.vidglass.app.domain.model.VaultUiState
import com.vidglass.app.domain.model.VaultVideoItem
import com.vidglass.app.domain.model.VideoCategory
import com.vidglass.app.domain.model.VideoItem
import com.vidglass.app.domain.model.VideoSortOption
import com.vidglass.app.domain.usecase.StreamUrlValidationResult
import com.vidglass.app.domain.usecase.ValidateStreamUrlUseCase
import com.vidglass.app.playback.scrub.ScrubPreviewUiState
import com.vidglass.app.playback.stream.StreamResolutionResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

@Immutable
data class LibraryFilterState(
    val selectedCategory: VideoCategory = VideoCategory.All,
    val searchQuery: String = "",
    val sortOption: VideoSortOption = VideoSortOption.DateNewest,
    val activeFolderFilter: String? = null,
    val activePlaylistId: String? = null,
    val activePlaylistName: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class VidGlassAppViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val mediaRepo = container.mediaLibraryRepository
    private val vaultRepo = container.privateVaultRepository
    private val scanCoordinator = container.mediaScanCoordinator
    private val prefsStore = container.settingsDataStore
    private val thumbCache = container.thumbnailCacheManager
    private val scrubPreviewEngine = container.scrubPreviewEngine
    private val scrubPreviewCache = container.scrubPreviewCache
    private val streamRepo = container.streamHistoryRepository
    private val streamResolver = container.publicStreamResolver
    private val playback = container.playbackSessionGateway
    private val settings = container.settingsGateway

    val validateStreamUrlUseCase: ValidateStreamUrlUseCase = container.validateStreamUrlUseCase
    val isPreviewDataMode: Boolean = mediaRepo.isPreviewDataMode

    val foundationPreferences: StateFlow<FoundationPreferences> = prefsStore.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = FoundationPreferences(),
    )

    private val _filterState = MutableStateFlow(LibraryFilterState())
    val filterState: StateFlow<LibraryFilterState> = _filterState.asStateFlow()

    private val _selectedVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedVideoIds: StateFlow<Set<String>> = _selectedVideoIds.asStateFlow()

    private val _libraryMessage = MutableStateFlow<String?>(null)
    val libraryMessage: StateFlow<String?> = _libraryMessage.asStateFlow()

    private val _inaccessibleVideoTitle = MutableStateFlow<String?>(null)
    val inaccessibleVideoTitle: StateFlow<String?> = _inaccessibleVideoTitle.asStateFlow()

    private val _isResolvingStream = MutableStateFlow(false)
    val isResolvingStream: StateFlow<Boolean> = _isResolvingStream.asStateFlow()

    private val _streamResolutionError = MutableStateFlow<String?>(null)
    val streamResolutionError: StateFlow<String?> = _streamResolutionError.asStateFlow()

    val pagedVideos: Flow<PagingData<VideoItem>> = _filterState
        .flatMapLatest { filter ->
            mediaRepo.pagedVideos(
                category = filter.selectedCategory,
                query = filter.searchQuery,
                sortOption = filter.sortOption,
                folderFilter = filter.activeFolderFilter,
                playlistId = filter.activePlaylistId,
            )
        }
        .cachedIn(viewModelScope)

    private val _measuredCacheBytes = MutableStateFlow(0L)

    init {
        refreshThumbnailCacheSize()
        viewModelScope.launch {
            prefsStore.preferencesFlow.collect { prefs ->
                _filterState.update { current ->
                    if (current.sortOption != prefs.videoSortOption) {
                        current.copy(sortOption = prefs.videoSortOption)
                    } else {
                        current
                    }
                }
            }
        }
    }

    val folders: StateFlow<List<FolderSummary>> = combine(
        mediaRepo.folders,
        foundationPreferences,
    ) { rawFolders, prefs ->
        when (prefs.folderSortOption) {
            FolderSortOption.SizeLargest -> rawFolders.sortedByDescending { it.totalBytes }
            FolderSortOption.CountHighest -> rawFolders.sortedByDescending { it.videoCount }
            FolderSortOption.NameAsc -> rawFolders.sortedBy { it.name.lowercase(Locale.US) }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList(),
    )

    val playlists: StateFlow<List<PlaylistSummary>> = mediaRepo.playlists
    val storageSummary: StateFlow<StorageSummary> = mediaRepo.storageSummary
    val scanState: StateFlow<ScanState> = scanCoordinator.scanState
    val permissionState: StateFlow<PermissionState> = scanCoordinator.permissionState
    val recentStreams: StateFlow<List<StreamEntry>> = streamRepo.recentStreams
    val activePlayer: StateFlow<Player?> = playback.player
    val playbackState: StateFlow<ActivePlaybackState> = playback.playbackState
    val playbackProgress: StateFlow<PlaybackProgressState> = playback.playbackProgress
    val scrubPreviewState: StateFlow<ScrubPreviewUiState> = scrubPreviewEngine.state
    val audioDspState: StateFlow<AudioDspState> = playback.audioDspState
    val playbackToolsState: StateFlow<PlaybackToolsState> = playback.playbackToolsState
    val vaultState: StateFlow<VaultUiState> = vaultRepo.vaultState

    val settingsState: StateFlow<AppSettingsState> = combine(
        settings.settingsState,
        foundationPreferences,
        _measuredCacheBytes,
    ) { current, prefs, cacheBytes ->
        current.copy(
            autoScanOnColdLaunch = prefs.autoScanOnColdLaunch,
            safFolders = prefs.safFolderUris.sorted(),
            thumbnailCacheBytes = cacheBytes,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = settings.settingsState.value,
    )

    fun clearLibraryMessage() {
        _libraryMessage.value = null
    }

    fun dismissInaccessibleVideoDialog() {
        _inaccessibleVideoTitle.value = null
    }

    /**
     * Called on cold start and ON_RESUME to reflect live OS permissions.
     * Enforces single automatic scan per cold process launch via [MediaScanCoordinator].
     */
    fun onSystemPermissionSynced(state: PermissionState) {
        if (!state.hasAnyVideoAccess) {
            mediaRepo.clearScannedVideosOnRevocation()
        }
        scanCoordinator.onPermissionStateChanged(
            state = state,
            autoScanEnabled = foundationPreferences.value.autoScanOnColdLaunch,
        )
    }

    /**
     * Called right after the user completes the OS video-permission prompt (first launch, retry,
     * or Android 14+ "Manage Selection").
     */
    fun onUserCompletedPermissionPrompt(state: PermissionState) {
        viewModelScope.launch {
            prefsStore.markVideoPermissionRequested()
            if (state.hasAnyVideoAccess) {
                prefsStore.setOnboardingCompleted(true)
            }
        }
        if (!state.hasAnyVideoAccess) {
            mediaRepo.clearScannedVideosOnRevocation()
        }
        scanCoordinator.onUserCompletedPermissionPrompt(
            newState = state,
            autoScanEnabled = foundationPreferences.value.autoScanOnColdLaunch,
        )
    }

    fun markOnboardingCompleted() {
        viewModelScope.launch {
            prefsStore.setOnboardingCompleted(true)
        }
    }

    fun triggerManualScan() {
        scanCoordinator.triggerManualScan()
    }

    fun addManuallyPickedVideos(uris: List<Uri>, contentResolver: ContentResolver) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val resolved = withContext(container.dispatchers.io) {
                uris.mapIndexed { idx, uri ->
                    var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected Video"
                    var sizeBytes = 0L
                    runCatching {
                        contentResolver.query(
                            uri,
                            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                            null,
                            null,
                            null,
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                val sizeCol = cursor.getColumnIndex(OpenableColumns.SIZE)
                                if (nameCol >= 0 && !cursor.isNull(nameCol)) {
                                    displayName = cursor.getString(nameCol)
                                }
                                if (sizeCol >= 0 && !cursor.isNull(sizeCol)) {
                                    sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
                                }
                            }
                        }
                    }
                    VideoItem(
                        id = "picked-${uri.toString().hashCode()}",
                        contentUri = uri.toString(),
                        title = displayName,
                        folderName = "Picked Videos",
                        relativePath = "Selected via System Picker",
                        durationMs = 0L,
                        sizeBytes = sizeBytes,
                        width = 0,
                        height = 0,
                        mimeType = contentResolver.getType(uri) ?: "video/*",
                        dateModifiedEpochSec = System.currentTimeMillis() / 1000L,
                        volumeName = "picker",
                        accentSeed = idx + 1,
                    )
                }
            }
            mediaRepo.addManuallyPickedVideos(resolved)
            prefsStore.setOnboardingCompleted(true)
        }
    }

    fun addSafFolderGrant(uri: Uri) {
        viewModelScope.launch {
            prefsStore.addSafFolderUri(uri.toString())
            prefsStore.setOnboardingCompleted(true)
            scanCoordinator.triggerManualScan()
        }
    }

    fun removeSafFolderGrant(uriString: String) {
        viewModelScope.launch {
            prefsStore.removeSafFolderUri(uriString)
            mediaRepo.removeSafFolderEntries(uriString)
        }
    }

    fun refreshThumbnailCacheSize() {
        viewModelScope.launch {
            _measuredCacheBytes.value = thumbCache.measureCacheBytes()
        }
    }

    fun updateSearchQuery(query: String) {
        _filterState.update { it.copy(searchQuery = query) }
    }

    fun selectCategory(category: VideoCategory) {
        _filterState.update {
            it.copy(
                selectedCategory = category,
                activePlaylistId = null,
                activePlaylistName = null,
            )
        }
    }

    fun selectSortOption(option: VideoSortOption) {
        _filterState.update { it.copy(sortOption = option) }
        viewModelScope.launch {
            prefsStore.setVideoSortOption(option)
        }
    }

    fun toggleVideoGridLayout() {
        val next = !foundationPreferences.value.videoGridLayout
        viewModelScope.launch {
            prefsStore.setVideoGridLayout(next)
        }
    }

    fun selectFolderSortOption(option: FolderSortOption) {
        viewModelScope.launch {
            prefsStore.setFolderSortOption(option)
        }
    }

    fun toggleFolderGridLayout() {
        val next = !foundationPreferences.value.folderGridLayout
        viewModelScope.launch {
            prefsStore.setFolderGridLayout(next)
        }
    }

    fun filterByFolder(folderName: String?) {
        _selectedVideoIds.value = emptySet()
        _filterState.update {
            it.copy(
                activeFolderFilter = folderName,
                activePlaylistId = null,
                activePlaylistName = null,
                selectedCategory = VideoCategory.All,
            )
        }
    }

    fun filterByPlaylist(playlist: PlaylistSummary?) {
        _selectedVideoIds.value = emptySet()
        _filterState.update {
            it.copy(
                activePlaylistId = playlist?.id,
                activePlaylistName = playlist?.name,
                activeFolderFilter = null,
                selectedCategory = VideoCategory.All,
            )
        }
    }

    fun toggleVideoFavourite(videoId: String) {
        mediaRepo.toggleFavourite(videoId)
    }

    // Multi-select non-destructive actions
    fun toggleVideoSelection(videoId: String) {
        _selectedVideoIds.update { current ->
            if (videoId in current) current - videoId else current + videoId
        }
    }

    fun selectVideoIds(ids: Collection<String>) {
        _selectedVideoIds.value = ids.toSet()
    }

    fun clearVideoSelection() {
        _selectedVideoIds.value = emptySet()
    }

    fun batchSetFavourites(isFavourite: Boolean) {
        val ids = _selectedVideoIds.value.toList()
        if (ids.isEmpty()) return
        mediaRepo.setFavouritesBatch(ids, isFavourite)
        _libraryMessage.value = if (isFavourite) {
            "Added ${ids.size} ${if (ids.size == 1) "video" else "videos"} to Favourites."
        } else {
            "Removed ${ids.size} ${if (ids.size == 1) "video" else "videos"} from Favourites."
        }
        _selectedVideoIds.value = emptySet()
    }

    fun createPlaylist(name: String, videoIds: List<String> = emptyList()) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        mediaRepo.createPlaylist(clean, videoIds)
        _libraryMessage.value = if (videoIds.isEmpty()) {
            "Created playlist \"$clean\"."
        } else {
            "Created \"$clean\" with ${videoIds.size} ${if (videoIds.size == 1) "video" else "videos"}."
        }
        _selectedVideoIds.value = emptySet()
    }

    fun addVideosToPlaylist(playlistId: String, playlistName: String, videoIds: List<String>) {
        if (videoIds.isEmpty()) return
        mediaRepo.addVideosToPlaylist(playlistId, videoIds)
        _libraryMessage.value = "Added ${videoIds.size} ${if (videoIds.size == 1) "video" else "videos"} to \"$playlistName\"."
        _selectedVideoIds.value = emptySet()
    }

    fun removeVideoFromActivePlaylist(videoId: String) {
        val plId = _filterState.value.activePlaylistId ?: return
        mediaRepo.removeVideoFromPlaylist(plId, videoId)
        _libraryMessage.value = "Removed video from playlist (original file untouched)."
    }

    fun deletePlaylist(playlist: PlaylistSummary) {
        mediaRepo.deletePlaylist(playlist.id)
        if (_filterState.value.activePlaylistId == playlist.id) {
            filterByPlaylist(null)
        }
        _libraryMessage.value = "Deleted playlist \"${playlist.name}\" (video files untouched)."
    }

    /**
     * Verifies a local `content://` URI can still be opened before launching playback so revoked
     * permissions or externally deleted files produce an informative UI state rather than crashing.
     */
    fun openVideoWithAccessCheck(
        video: VideoItem,
        contentResolver: ContentResolver,
        onAccessible: () -> Unit,
    ) {
        viewModelScope.launch {
            val accessible = withContext(container.dispatchers.io) {
                if (!video.contentUri.startsWith("content://")) {
                    true
                } else {
                    runCatching {
                        contentResolver.openAssetFileDescriptor(Uri.parse(video.contentUri), "r")?.use { true } ?: false
                    }.getOrDefault(false)
                }
            }
            if (!accessible) {
                _inaccessibleVideoTitle.value = video.title
                return@launch
            }
            openVideo(video)
            onAccessible()
        }
    }

    fun openVideo(video: VideoItem) {
        playback.openLocalVideo(video, listOf(video))
        viewModelScope.launch {
            val filter = _filterState.value
            val queue = mediaRepo.getOrderedSnapshot(
                category = filter.selectedCategory,
                query = filter.searchQuery,
                sortOption = filter.sortOption,
                folderFilter = filter.activeFolderFilter,
                playlistId = filter.activePlaylistId,
            )
            if (queue.size > 1) {
                playback.updateQueueAroundCurrent(queue)
            }
        }
    }

    fun openVaultVideo(vaultItem: VaultVideoItem) {
        playback.openVaultVideo(vaultItem)
    }

    fun retryPlayback() = playback.retryPlayback()
    fun pauseForBackgroundIfNeeded() = playback.pauseForBackgroundIfNeeded()
    fun persistCurrentPositionNow() = playback.persistCurrentPositionNow()
    fun setFullscreen(fullscreen: Boolean) = playback.setFullscreen(fullscreen)

    fun onScrubPositionChanged(positionMs: Long) {
        val state = playbackState.value
        val uri = state.currentVideo?.contentUri ?: state.activeStream?.rawUrl
        val sig = state.currentVideo?.thumbnailCacheKey?.takeIf { it.isNotBlank() } ?: uri
        val width = state.videoWidth.takeIf { it > 0 } ?: state.currentVideo?.width ?: 0
        val height = state.videoHeight.takeIf { it > 0 } ?: state.currentVideo?.height ?: 0
        val durationMs = playbackProgress.value.durationMs.takeIf { it > 0L } ?: state.durationMs
        scrubPreviewEngine.onScrubPositionChanged(
            mediaUri = uri,
            mediaCacheSignature = sig,
            positionMs = positionMs,
            durationMs = durationMs,
            videoWidth = width,
            videoHeight = height,
            isSeekable = state.isSeekable,
            isVaultPlayback = state.isVaultPlayback,
        )
    }

    fun onScrubFinished(commitPositionMs: Long) {
        scrubPreviewEngine.endScrubbing()
        playback.seekTo(commitPositionMs)
    }

    fun onScrubCancelled() {
        scrubPreviewEngine.endScrubbing()
    }

    fun onPlayerExited() {
        scrubPreviewEngine.releaseForPlayerExit()
        playback.persistCurrentPositionNow()
        refreshThumbnailCacheSize()
    }

    // Private Vault actions
    fun setupVault(
        pin: String,
        confirmPin: String,
        enableBiometric: Boolean,
        lockPolicy: VaultLockPolicy,
        acknowledgedDataLossWarning: Boolean,
    ) {
        viewModelScope.launch {
            vaultRepo.setupVault(
                pin = pin,
                confirmPin = confirmPin,
                enableBiometric = enableBiometric,
                lockPolicy = lockPolicy,
                acknowledgedDataLossWarning = acknowledgedDataLossWarning,
            )
        }
    }

    fun unlockVaultWithPin(pin: String) {
        viewModelScope.launch {
            vaultRepo.unlockWithPin(pin)
        }
    }

    fun onVaultBiometricSuccess() = vaultRepo.onBiometricUnlockSucceeded()
    fun onVaultBiometricError(message: String) = vaultRepo.onBiometricUnlockError(message)
    fun lockVaultNow() = vaultRepo.lockVaultNow()
    fun clearVaultFeedback() = vaultRepo.clearFeedback()

    fun updateVaultLockPolicy(policy: VaultLockPolicy) {
        viewModelScope.launch { vaultRepo.updateLockPolicy(policy) }
    }

    fun setVaultBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch { vaultRepo.setBiometricEnabled(enabled) }
    }

    fun importVideoToVault(video: VideoItem) {
        viewModelScope.launch {
            val ok = vaultRepo.importVideoCopy(video)
            if (ok) {
                _libraryMessage.value = "Encrypted copy saved to Private Vault. Original file untouched."
            }
        }
    }

    fun importUrisToVault(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            uris.forEach { uri ->
                vaultRepo.importUriCopy(uri)
            }
        }
    }

    fun removeVaultItem(itemId: String) {
        viewModelScope.launch { vaultRepo.removeVaultItem(itemId) }
    }

    fun disableAndWipeVault() {
        viewModelScope.launch { vaultRepo.disableAndWipeVault() }
    }

    fun clearStreamResolutionError() {
        _streamResolutionError.value = null
    }

    // Stream & Playback controls (supports direct streams + VLC-style public web video resolution)
    fun openValidStream(
        valid: StreamUrlValidationResult.Valid,
        saveToHistory: Boolean = true,
        onReadyToPlay: (StreamEntry) -> Unit,
    ) {
        if (_isResolvingStream.value) return
        _streamResolutionError.value = null

        val now = System.currentTimeMillis()
        if (!valid.requiresResolution) {
            val liveEntry = StreamEntry(
                id = UUID.randomUUID().toString(),
                title = valid.suggestedTitle,
                rawUrl = valid.normalizedUrl,
                displayUrl = valid.displayUrl,
                protocol = valid.protocol,
                lastPlayedEpochMs = now,
            )
            if (saveToHistory) {
                streamRepo.recordStream(liveEntry.copy(rawUrl = valid.safePersistUrl))
            }
            playback.openStream(liveEntry)
            onReadyToPlay(liveEntry)
            return
        }

        viewModelScope.launch {
            _isResolvingStream.value = true
            try {
                when (val resolved = streamResolver.resolve(valid.normalizedUrl)) {
                    is StreamResolutionResult.Success -> {
                        val finalTitle = resolved.resolvedTitle?.takeIf { it.isNotBlank() } ?: valid.suggestedTitle
                        val liveEntry = StreamEntry(
                            id = UUID.randomUUID().toString(),
                            title = finalTitle,
                            rawUrl = valid.safePersistUrl,
                            displayUrl = valid.displayUrl,
                            protocol = resolved.resolvedProtocol,
                            lastPlayedEpochMs = System.currentTimeMillis(),
                            resolvedPlaybackUrl = resolved.playbackUrl,
                            playbackHeaders = resolved.playbackHeaders,
                        )
                        if (saveToHistory) {
                            // Persist ONLY the canonical page URL & WebPage marker (never ephemeral CDN tokens)
                            streamRepo.recordStream(
                                liveEntry.copy(
                                    rawUrl = valid.safePersistUrl,
                                    protocol = com.vidglass.app.domain.model.StreamProtocol.WebPage,
                                    resolvedPlaybackUrl = null,
                                    playbackHeaders = emptyMap(),
                                ),
                            )
                        }
                        playback.openStream(liveEntry)
                        onReadyToPlay(liveEntry)
                    }
                    is StreamResolutionResult.Failure -> {
                        _streamResolutionError.value = resolved.userMessage
                    }
                }
            } finally {
                _isResolvingStream.value = false
            }
        }
    }

    fun openRecentStream(
        entry: StreamEntry,
        onReadyToPlay: (StreamEntry) -> Unit,
    ) {
        if (_isResolvingStream.value) return
        _streamResolutionError.value = null

        val revalidated = validateStreamUrlUseCase(entry.rawUrl)
        val needsResolve = entry.protocol == com.vidglass.app.domain.model.StreamProtocol.WebPage ||
            (revalidated as? StreamUrlValidationResult.Valid)?.requiresResolution == true

        if (!needsResolve) {
            val updated = entry.copy(lastPlayedEpochMs = System.currentTimeMillis())
            streamRepo.recordStream(updated)
            playback.openStream(updated)
            onReadyToPlay(updated)
            return
        }

        viewModelScope.launch {
            _isResolvingStream.value = true
            try {
                when (val resolved = streamResolver.resolve(entry.rawUrl)) {
                    is StreamResolutionResult.Success -> {
                        val resolvedTitle = resolved.resolvedTitle?.takeIf { it.isNotBlank() } ?: entry.title
                        val liveEntry = entry.copy(
                            title = resolvedTitle,
                            protocol = resolved.resolvedProtocol,
                            lastPlayedEpochMs = System.currentTimeMillis(),
                            resolvedPlaybackUrl = resolved.playbackUrl,
                            playbackHeaders = resolved.playbackHeaders,
                        )
                        streamRepo.recordStream(
                            entry.copy(
                                title = resolvedTitle,
                                protocol = com.vidglass.app.domain.model.StreamProtocol.WebPage,
                                lastPlayedEpochMs = liveEntry.lastPlayedEpochMs,
                                resolvedPlaybackUrl = null,
                                playbackHeaders = emptyMap(),
                            ),
                        )
                        playback.openStream(liveEntry)
                        onReadyToPlay(liveEntry)
                    }
                    is StreamResolutionResult.Failure -> {
                        _streamResolutionError.value = resolved.userMessage
                    }
                }
            } finally {
                _isResolvingStream.value = false
            }
        }
    }

    fun toggleStreamFavourite(id: String) = streamRepo.toggleFavourite(id)
    fun removeRecentStream(id: String) = streamRepo.removeStream(id)

    fun togglePlayPause() = playback.togglePlayPause()
    fun seekTo(positionMs: Long) = playback.seekTo(positionMs)
    fun skipBack10s() = playback.skipBy(-10_000L)
    fun skipForward10s() = playback.skipBy(10_000L)
    fun playPrevious() { playback.playPrevious() }
    fun playNext() { playback.playNext() }
    fun upNextVideo(): VideoItem? = playback.upNextVideo()
    fun toggleControlsLock() = playback.toggleControlsLocked()
    fun toggleOrientationLock() = playback.toggleOrientationLocked()
    fun toggleFullscreen() = playback.toggleFullscreen()

    fun setVolumePercent(percent: Int) = playback.setVolumePercent(percent)
    fun setAllowBoostTo400(allowed: Boolean) = playback.setAllowBoostTo400(allowed)
    fun setHearingWarningEnabled(enabled: Boolean) = playback.setHearingWarningEnabled(enabled)
    fun setEqPreset(preset: EqPreset) = playback.setEqPreset(preset)
    fun setEqBandGain(index: Int, gainDb: Float) = playback.setEqBandGain(index, gainDb)
    fun setSuperBass(enabled: Boolean) = playback.setSuperBass(enabled)
    fun setLoudnessEnhancer(enabled: Boolean) = playback.setLoudnessEnhancer(enabled)
    fun setSpeechBooster(enabled: Boolean) = playback.setSpeechBooster(enabled)
    fun resetAudioToNormal() = playback.resetAudioToNormal()

    fun setPlaybackSpeed(speed: Float) = playback.setPlaybackSpeed(speed)
    fun setResetSpeedPerVideo(resetPerVideo: Boolean) = playback.setResetSpeedPerVideo(resetPerVideo)
    fun cyclePlaybackSpeed() {
        val presets = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
        val current = playbackToolsState.value.playbackSpeed
        val next = presets.firstOrNull { it > current + 0.05f } ?: presets.first()
        playback.setPlaybackSpeed(next)
    }

    fun setAspectRatio(mode: AspectRatioMode) = playback.setAspectRatio(mode)
    fun cycleAspectRatio() {
        val modes = AspectRatioMode.entries
        val nextIdx = (modes.indexOf(playbackToolsState.value.aspectRatio) + 1) % modes.size
        playback.setAspectRatio(modes[nextIdx])
    }

    fun selectAudioTrack(track: String) = playback.selectAudioTrack(track)
    fun selectSubtitleTrack(track: String) = playback.selectSubtitleTrack(track)
    fun loadExternalSubtitle(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            val name = withContext(container.dispatchers.io) {
                var resolved: String? = null
                runCatching {
                    contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { c ->
                        if (c.moveToFirst()) {
                            val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (col >= 0 && !c.isNull(col)) resolved = c.getString(col)
                        }
                    }
                }
                resolved ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Subtitle"
            }
            playback.loadExternalSubtitle(uri.toString(), name)
        }
    }
    fun clearExternalSubtitle() = playback.clearExternalSubtitle()

    fun setPipEnabled(enabled: Boolean) = playback.setPipEnabled(enabled)
    fun setBackgroundAudioEnabled(enabled: Boolean) = playback.setBackgroundAudioEnabled(enabled)
    fun setResumeFromLastPlayed(enabled: Boolean) = playback.setResumeFromLastPlayed(enabled)
    fun setKeepScreenOn(enabled: Boolean) = playback.setKeepScreenOn(enabled)
    fun setSubtitleDelaySec(delaySec: Float) = playback.setSubtitleDelaySec(delaySec)
    fun setSubtitleSize(size: SubtitleSizeOption) = playback.setSubtitleSize(size)
    fun setSubtitleColor(color: SubtitleColorOption) = playback.setSubtitleColor(color)
    fun setAllowDecoderFallback(enabled: Boolean) = playback.setAllowDecoderFallback(enabled)

    fun setAutoScanOnColdLaunch(enabled: Boolean) {
        settings.setAutoScanOnColdLaunch(enabled)
        viewModelScope.launch {
            prefsStore.setAutoScanOnColdLaunch(enabled)
        }
    }

    fun setIncludeHiddenMedia(enabled: Boolean) = settings.setIncludeHiddenMedia(enabled)
    fun setSkipRemoteVolumes(enabled: Boolean) = settings.setSkipRemoteVolumes(enabled)
    fun setSkipFilesUnder5Mb(enabled: Boolean) = settings.setSkipFilesUnder5Mb(enabled)
    fun setNetworkBufferProfile(profile: NetworkBufferProfile) = settings.setNetworkBufferProfile(profile)
    fun setGestureControlsEnabled(enabled: Boolean) = settings.setGestureControlsEnabled(enabled)
    fun setHapticsEnabled(enabled: Boolean) = settings.setHapticsEnabled(enabled)
    fun clearThumbnailCache() {
        viewModelScope.launch {
            scrubPreviewCache.clearAll()
            thumbCache.clearAllCaches()
            settings.clearThumbnailCache()
            _measuredCacheBytes.value = thumbCache.measureCacheBytes()
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    VidGlassAppViewModel(container) as T
            }
    }
}
