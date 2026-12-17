package com.vidglass.app.data.repository

import androidx.media3.common.Player
import androidx.paging.PagingData
import com.vidglass.app.BuildConfig
import com.vidglass.app.data.scanner.ScanExecutionSummary
import com.vidglass.app.domain.model.ActivePlaybackState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import com.vidglass.app.domain.model.AppSettingsState
import com.vidglass.app.domain.model.AspectRatioMode
import com.vidglass.app.domain.model.AudioDspState
import com.vidglass.app.domain.model.AudioGainLimits
import com.vidglass.app.domain.model.EqPreset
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
import com.vidglass.app.domain.model.VaultVideoItem
import com.vidglass.app.domain.model.VideoCategory
import com.vidglass.app.domain.model.VideoItem
import com.vidglass.app.domain.model.VideoSortOption
import com.vidglass.app.domain.repository.MediaLibraryRepository
import com.vidglass.app.domain.repository.PlaybackSessionGateway
import com.vidglass.app.domain.repository.SettingsGateway
import com.vidglass.app.domain.repository.StreamHistoryRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/**
 * Stage 3-wired preview repository behind [MediaLibraryRepository].
 * Respects real permission state: stays empty until access is granted (or user picks files via
 * zero-permission Photo Picker), then streams staged results off the main thread when invoked by
 * [com.vidglass.app.data.scanner.MediaScanCoordinator].
 * Replaced by real Room + MediaStore + SAF scanner in Stage 4.
 */
class Stage2MediaLibraryRepository(
    override val scanState: StateFlow<ScanState>,
    override val permissionState: StateFlow<PermissionState>,
) : MediaLibraryRepository {

    override val isPreviewDataMode: Boolean = true

    private val manuallyPicked = MutableStateFlow<List<VideoItem>>(emptyList())
    private val scannedCatalog = MutableStateFlow<List<VideoItem>>(emptyList())

    private val _videos = MutableStateFlow<List<VideoItem>>(emptyList())
    override val videos: StateFlow<List<VideoItem>> = _videos.asStateFlow()

    private val _folders = MutableStateFlow<List<FolderSummary>>(emptyList())
    override val folders: StateFlow<List<FolderSummary>> = _folders.asStateFlow()

    private val _playlists = MutableStateFlow<List<PlaylistSummary>>(emptyList())
    override val playlists: StateFlow<List<PlaylistSummary>> = _playlists.asStateFlow()

    private val _storageSummary = MutableStateFlow(buildStorageSummary(emptyList()))
    override val storageSummary: StateFlow<StorageSummary> = _storageSummary.asStateFlow()

    private fun refreshMergedSnapshot() {
        val merged = (manuallyPicked.value + scannedCatalog.value).distinctBy { it.contentUri }
        _videos.value = merged
        _folders.value = buildFolderSummaries(merged)
        _storageSummary.value = buildStorageSummary(merged)
    }

    override fun queryVideos(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String?,
    ): List<VideoItem> {
        val needle = query.trim().lowercase(Locale.US)
        val filtered = _videos.value.filter { item ->
            val matchesFolder = folderFilter == null || item.folderName.equals(folderFilter, ignoreCase = true)
            val matchesCategory = when (category) {
                VideoCategory.All -> true
                VideoCategory.Camera -> item.categoryHint == VideoCategory.Camera || item.folderName.contains("Camera", true)
                VideoCategory.Downloads -> item.categoryHint == VideoCategory.Downloads || item.folderName.contains("Download", true)
                VideoCategory.Movies -> item.categoryHint == VideoCategory.Movies || item.folderName.contains("Movie", true)
                VideoCategory.ScreenRecordings -> item.categoryHint == VideoCategory.ScreenRecordings || item.folderName.contains("Screen", true)
                VideoCategory.WhatsApp -> item.categoryHint == VideoCategory.WhatsApp || item.folderName.contains("WhatsApp", true)
                VideoCategory.Recents -> item.lastPlayedAtEpochMs > 0L || item.dateModifiedEpochSec > 1_760_000_000L
                VideoCategory.Favourites -> item.isFavourite
                VideoCategory.ContinueWatching -> item.lastPositionMs > 0L
            }
            val matchesQuery = needle.isEmpty() ||
                item.title.lowercase(Locale.US).contains(needle) ||
                item.folderName.lowercase(Locale.US).contains(needle)
            matchesFolder && matchesCategory && matchesQuery
        }

        return when (sortOption) {
            VideoSortOption.DateNewest -> filtered.sortedByDescending { it.dateModifiedEpochSec }
            VideoSortOption.NameAsc -> filtered.sortedBy { it.title.lowercase(Locale.US) }
            VideoSortOption.DurationLongest -> filtered.sortedByDescending { it.durationMs }
            VideoSortOption.SizeLargest -> filtered.sortedByDescending { it.sizeBytes }
        }
    }

    override fun pagedVideos(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String?,
        playlistId: String?,
    ): Flow<PagingData<VideoItem>> =
        flowOf(PagingData.from(queryVideos(category, query, sortOption, folderFilter)))

    override suspend fun getOrderedSnapshot(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String?,
        playlistId: String?,
    ): List<VideoItem> = queryVideos(category, query, sortOption, folderFilter)

    override fun setFavouritesBatch(videoIds: List<String>, isFavourite: Boolean) {
        val idSet = videoIds.toSet()
        scannedCatalog.update { list -> list.map { if (it.id in idSet) it.copy(isFavourite = isFavourite) else it } }
        manuallyPicked.update { list -> list.map { if (it.id in idSet) it.copy(isFavourite = isFavourite) else it } }
        refreshMergedSnapshot()
    }

    override fun createPlaylist(name: String, initialVideoIds: List<String>) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        _playlists.update {
            listOf(
                PlaylistSummary(
                    id = "preview-pl-${System.currentTimeMillis()}",
                    name = clean,
                    videoCount = initialVideoIds.size,
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            ) + it
        }
    }

    override fun addVideosToPlaylist(playlistId: String, videoIds: List<String>) = Unit
    override fun removeVideoFromPlaylist(playlistId: String, videoId: String) = Unit
    override fun deletePlaylist(playlistId: String) {
        _playlists.update { list -> list.filterNot { it.id == playlistId } }
    }

    override fun updatePlaybackProgress(videoId: String, positionMs: Long) {
        scannedCatalog.update { list ->
            list.map { if (it.id == videoId) it.copy(lastPositionMs = positionMs) else it }
        }
        refreshMergedSnapshot()
    }

    override fun removeSafFolderEntries(treeUri: String) {
        // No-op in Stage 2 preview repository
    }

    override fun toggleFavourite(videoId: String) {
        scannedCatalog.update { list ->
            list.map { if (it.id == videoId) it.copy(isFavourite = !it.isFavourite) else it }
        }
        manuallyPicked.update { list ->
            list.map { if (it.id == videoId) it.copy(isFavourite = !it.isFavourite) else it }
        }
        refreshMergedSnapshot()
    }

    override fun addManuallyPickedVideos(items: List<VideoItem>) {
        if (items.isEmpty()) return
        manuallyPicked.update { current ->
            (items + current).distinctBy { it.contentUri }
        }
        refreshMergedSnapshot()
    }

    override fun clearScannedVideosOnRevocation() {
        scannedCatalog.value = emptyList()
        refreshMergedSnapshot()
    }

    override suspend fun executeScanPass(
        isPartialAccess: Boolean,
        onProgress: (scannedCount: Int, indexedBytes: Long, currentVolume: String?) -> Unit,
    ): ScanExecutionSummary {
        val sourceItems = if (BuildConfig.DEBUG) {
            val all = stage2DebugPreviewVideos()
            if (isPartialAccess) all.take(2) else all
        } else {
            emptyList()
        }

        val halfway = (sourceItems.size / 2).coerceAtLeast(if (sourceItems.isEmpty()) 0 else 1)
        delay(220)
        val firstBatch = sourceItems.take(halfway)
        scannedCatalog.value = firstBatch
        refreshMergedSnapshot()
        onProgress(
            _videos.value.size,
            _videos.value.sumOf { it.sizeBytes },
            "external_primary",
        )

        delay(220)
        scannedCatalog.value = sourceItems
        refreshMergedSnapshot()
        val finalVideos = _videos.value
        val totalBytes = finalVideos.sumOf { it.sizeBytes }
        onProgress(finalVideos.size, totalBytes, "external_primary")
        return ScanExecutionSummary(
            totalCount = finalVideos.size,
            totalBytes = totalBytes,
            completedAtEpochMs = System.currentTimeMillis(),
        )
    }

    private fun buildFolderSummaries(items: List<VideoItem>): List<FolderSummary> =
        items.groupBy { it.folderName }.map { (folder, group) ->
            FolderSummary(
                id = folder.lowercase(Locale.US).replace(" ", "_"),
                name = folder,
                videoCount = group.size,
                totalBytes = group.sumOf { it.sizeBytes },
            )
        }.sortedByDescending { it.totalBytes }

    private fun buildStorageSummary(items: List<VideoItem>): StorageSummary {
        val indexedBytes = items.sumOf { it.sizeBytes }
        return StorageSummary(
            indexedVideoCount = items.size,
            indexedVideoBytes = indexedBytes,
            deviceUsedBytes = indexedBytes + 18_500_000_000L,
            deviceTotalBytes = 128_000_000_000L,
        )
    }

    private fun stage2DebugPreviewVideos(): List<VideoItem> = listOf(
        VideoItem(
            id = "preview-1",
            contentUri = "preview://local/1",
            title = "Cinematic Drone Over Alps.mp4",
            folderName = "Movies & Series",
            relativePath = "Movies/Travel/",
            durationMs = 765_000L,
            sizeBytes = 1_288_490_188L,
            width = 3840,
            height = 2160,
            mimeType = "video/mp4",
            dateModifiedEpochSec = 1_765_820_000L,
            volumeName = "external_primary",
            isFavourite = true,
            lastPositionMs = 272_000L,
            lastPlayedAtEpochMs = 1_765_825_000_000L,
            categoryHint = VideoCategory.Movies,
            accentSeed = 1,
        ),
        VideoItem(
            id = "preview-2",
            contentUri = "preview://local/2",
            title = "Morning Cardio Workout.mp4",
            folderName = "Downloads",
            relativePath = "Download/",
            durationMs = 1_450_000L,
            sizeBytes = 471_859_200L,
            width = 1920,
            height = 1080,
            mimeType = "video/mp4",
            dateModifiedEpochSec = 1_765_780_000L,
            volumeName = "external_primary",
            lastPositionMs = 310_000L,
            lastPlayedAtEpochMs = 1_765_785_000_000L,
            categoryHint = VideoCategory.Downloads,
            accentSeed = 2,
        ),
        VideoItem(
            id = "preview-3",
            contentUri = "preview://local/3",
            title = "Tech Unboxing & Review.mkv",
            folderName = "Downloads",
            relativePath = "Download/Reviews/",
            durationMs = 1_112_000L,
            sizeBytes = 859_832_320L,
            width = 1920,
            height = 1080,
            mimeType = "video/x-matroska",
            dateModifiedEpochSec = 1_765_710_000L,
            volumeName = "external_primary",
            categoryHint = VideoCategory.Downloads,
            accentSeed = 3,
        ),
        VideoItem(
            id = "preview-4",
            contentUri = "preview://local/4",
            title = "Family Vacation Vlog 2026.mp4",
            folderName = "Camera Roll",
            relativePath = "DCIM/Camera/",
            durationMs = 495_000L,
            sizeBytes = 1_181_116_006L,
            width = 3840,
            height = 2160,
            mimeType = "video/mp4",
            dateModifiedEpochSec = 1_765_690_000L,
            volumeName = "external_primary",
            isFavourite = true,
            categoryHint = VideoCategory.Camera,
            accentSeed = 4,
        ),
        VideoItem(
            id = "preview-5",
            contentUri = "preview://local/5",
            title = "Concert Acoustic Clip.mp4",
            folderName = "WhatsApp Video",
            relativePath = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/",
            durationMs = 188_000L,
            sizeBytes = 74_500_000L,
            width = 1280,
            height = 720,
            mimeType = "video/mp4",
            dateModifiedEpochSec = 1_765_610_000L,
            volumeName = "external_primary",
            categoryHint = VideoCategory.WhatsApp,
            accentSeed = 5,
        ),
        VideoItem(
            id = "preview-6",
            contentUri = "preview://local/6",
            title = "Compose Animation Demo.mp4",
            folderName = "Screen Recordings",
            relativePath = "Movies/Screen recordings/",
            durationMs = 96_000L,
            sizeBytes = 42_900_000L,
            width = 1080,
            height = 2400,
            mimeType = "video/mp4",
            dateModifiedEpochSec = 1_765_540_000L,
            volumeName = "external_primary",
            categoryHint = VideoCategory.ScreenRecordings,
            accentSeed = 6,
        ),
    )
}

/**
 * Starts honestly empty with zero fake pre-populated URLs.
 * Replaced by Room StreamHistoryDao in Stage 9.
 */
class Stage2StreamHistoryRepository : StreamHistoryRepository {
    private val _recentStreams = MutableStateFlow<List<StreamEntry>>(emptyList())
    override val recentStreams: StateFlow<List<StreamEntry>> = _recentStreams.asStateFlow()

    override fun recordStream(entry: StreamEntry) {
        _recentStreams.update { current ->
            val withoutExisting = current.filterNot { it.rawUrl == entry.rawUrl }
            listOf(entry) + withoutExisting.take(24)
        }
    }

    override fun removeStream(id: String) {
        _recentStreams.update { current -> current.filterNot { it.id == id } }
    }

    override fun toggleFavourite(id: String) {
        _recentStreams.update { current ->
            current.map { item -> if (item.id == id) item.copy(isFavourite = !item.isFavourite) else item }
        }
    }
}

class Stage2PlaybackSessionGateway(
    initialVideo: VideoItem? = null,
    initialQueue: List<VideoItem> = emptyList(),
) : PlaybackSessionGateway {

    private var activeQueue: List<VideoItem> = initialQueue

    private val _playbackState = MutableStateFlow(
        ActivePlaybackState(
            currentVideo = initialVideo,
            isPlaying = false,
            positionMs = initialVideo?.lastPositionMs ?: 0L,
            durationMs = initialVideo?.durationMs ?: 0L,
        ),
    )
    private val _player = MutableStateFlow<Player?>(null)
    override val player: StateFlow<Player?> = _player.asStateFlow()

    override val playbackState: StateFlow<ActivePlaybackState> = _playbackState.asStateFlow()

    private val _playbackProgress = MutableStateFlow(
        PlaybackProgressState(
            positionMs = initialVideo?.lastPositionMs ?: 0L,
            durationMs = initialVideo?.durationMs ?: 0L,
        ),
    )
    override val playbackProgress: StateFlow<PlaybackProgressState> = _playbackProgress.asStateFlow()

    private val _audioDspState = MutableStateFlow(AudioDspState())
    override val audioDspState: StateFlow<AudioDspState> = _audioDspState.asStateFlow()

    private val _playbackToolsState = MutableStateFlow(PlaybackToolsState())
    override val playbackToolsState: StateFlow<PlaybackToolsState> = _playbackToolsState.asStateFlow()

    override fun openLocalVideo(video: VideoItem, queue: List<VideoItem>) {
        activeQueue = queue.ifEmpty { listOf(video) }
        val resumePos = if (_playbackToolsState.value.resumeFromLastPlayed) video.lastPositionMs else 0L
        _playbackState.update {
            it.copy(
                currentVideo = video,
                activeStream = null,
                isPlaying = true,
                positionMs = resumePos.coerceIn(0L, video.durationMs.coerceAtLeast(1L)),
                durationMs = video.durationMs,
                isBuffering = false,
                isSeekable = true,
            )
        }
    }

    override fun openStream(entry: StreamEntry) {
        activeQueue = emptyList()
        _playbackState.update {
            it.copy(
                currentVideo = null,
                activeStream = entry,
                isPlaying = true,
                positionMs = 0L,
                durationMs = 0L,
                isBuffering = false,
                isSeekable = entry.protocol != com.vidglass.app.domain.model.StreamProtocol.Rtsp,
            )
        }
    }

    override fun togglePlayPause() {
        _playbackState.update { it.copy(isPlaying = !it.isPlaying) }
    }

    override fun seekTo(positionMs: Long) {
        _playbackState.update { state ->
            if (!state.isSeekable) return@update state
            val maxDur = state.durationMs.coerceAtLeast(0L)
            state.copy(positionMs = positionMs.coerceIn(0L, maxDur))
        }
    }

    override fun skipBy(deltaMs: Long) {
        val current = _playbackState.value
        seekTo(current.positionMs + deltaMs)
    }

    override fun playNext(): Boolean {
        val currentId = _playbackState.value.currentVideo?.id ?: return false
        val idx = activeQueue.indexOfFirst { it.id == currentId }
        if (idx < 0 || idx + 1 >= activeQueue.size) return false
        openLocalVideo(activeQueue[idx + 1], activeQueue)
        return true
    }

    override fun playPrevious(): Boolean {
        val currentId = _playbackState.value.currentVideo?.id ?: return false
        val idx = activeQueue.indexOfFirst { it.id == currentId }
        if (idx <= 0) return false
        openLocalVideo(activeQueue[idx - 1], activeQueue)
        return true
    }

    override fun upNextVideo(): VideoItem? {
        val currentId = _playbackState.value.currentVideo?.id ?: return null
        val idx = activeQueue.indexOfFirst { it.id == currentId }
        return if (idx in 0 until activeQueue.lastIndex) activeQueue[idx + 1] else null
    }

    override fun toggleControlsLocked() {
        _playbackState.update { it.copy(isControlsLocked = !it.isControlsLocked) }
    }

    override fun toggleOrientationLocked() {
        _playbackState.update { it.copy(isOrientationLocked = !it.isOrientationLocked) }
    }

    override fun updateQueueAroundCurrent(queue: List<VideoItem>) {
        if (queue.isNotEmpty()) activeQueue = queue
    }

    override fun openVaultVideo(vaultItem: VaultVideoItem) = Unit
    override fun retryPlayback() = Unit
    override fun pauseForBackgroundIfNeeded() {
        _playbackState.update { it.copy(isPlaying = false) }
    }
    override fun persistCurrentPositionNow() = Unit

    override fun toggleFullscreen() {
        _playbackState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    override fun setFullscreen(fullscreen: Boolean) {
        _playbackState.update { it.copy(isFullscreen = fullscreen) }
    }

    override fun setVolumePercent(percent: Int) {
        _audioDspState.update { current ->
            current.copy(
                volumePercent = AudioGainLimits.clampPercent(percent, current.allowBoostTo400),
            )
        }
    }

    override fun setAllowBoostTo400(allowed: Boolean) {
        _audioDspState.update { current ->
            current.copy(
                allowBoostTo400 = allowed,
                volumePercent = AudioGainLimits.clampPercent(current.volumePercent, allowed),
            )
        }
    }

    override fun setHearingWarningEnabled(enabled: Boolean) {
        _audioDspState.update { it.copy(hearingWarningEnabled = enabled) }
    }

    override fun setEqPreset(preset: EqPreset) {
        _audioDspState.update { current ->
            if (preset == EqPreset.Custom) {
                current.copy(eqPreset = EqPreset.Custom)
            } else {
                current.copy(eqPreset = preset, eqBandsDb = preset.bandGainsDb)
            }
        }
    }

    override fun setEqBandGain(bandIndex: Int, gainDb: Float) {
        _audioDspState.update { current ->
            if (bandIndex !in current.eqBandsDb.indices) return@update current
            val updated = current.eqBandsDb.toMutableList()
            updated[bandIndex] = gainDb.coerceIn(-12f, 12f)
            current.copy(eqPreset = EqPreset.Custom, eqBandsDb = updated)
        }
    }

    override fun setSuperBass(enabled: Boolean) {
        _audioDspState.update { it.copy(superBassEnabled = enabled) }
    }

    override fun setLoudnessEnhancer(enabled: Boolean) {
        _audioDspState.update { it.copy(loudnessEnhancerEnabled = enabled) }
    }

    override fun setSpeechBooster(enabled: Boolean) {
        _audioDspState.update { it.copy(speechBoosterEnabled = enabled) }
    }

    override fun resetAudioToNormal() {
        _audioDspState.update { current ->
            current.copy(
                volumePercent = AudioGainLimits.NORMAL_PERCENT,
                eqPreset = EqPreset.Flat,
                eqBandsDb = EqPreset.Flat.bandGainsDb,
                superBassEnabled = false,
                loudnessEnhancerEnabled = false,
                speechBoosterEnabled = false,
            )
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        _playbackToolsState.update { it.copy(playbackSpeed = speed.coerceIn(0.25f, 4.0f)) }
    }

    override fun setResetSpeedPerVideo(resetPerVideo: Boolean) {
        _playbackToolsState.update { it.copy(resetSpeedPerVideo = resetPerVideo) }
    }

    override fun setAspectRatio(mode: AspectRatioMode) {
        _playbackToolsState.update { it.copy(aspectRatio = mode) }
    }

    override fun setPipEnabled(enabled: Boolean) {
        _playbackToolsState.update { it.copy(pipEnabled = enabled) }
    }

    override fun setBackgroundAudioEnabled(enabled: Boolean) {
        _playbackToolsState.update { it.copy(backgroundAudioEnabled = enabled) }
    }

    override fun setResumeFromLastPlayed(enabled: Boolean) {
        _playbackToolsState.update { it.copy(resumeFromLastPlayed = enabled) }
    }

    override fun setKeepScreenOn(enabled: Boolean) {
        _playbackToolsState.update { it.copy(keepScreenOn = enabled) }
    }

    override fun selectAudioTrack(track: String) {
        _playbackToolsState.update { it.copy(selectedAudioTrack = track) }
    }

    override fun selectSubtitleTrack(track: String) {
        _playbackToolsState.update { it.copy(selectedSubtitleTrack = track) }
    }

    override fun loadExternalSubtitle(uriString: String, displayName: String?) = Unit
    override fun clearExternalSubtitle() = Unit

    override fun setSubtitleDelaySec(delaySec: Float) {
        _playbackToolsState.update { it.copy(subtitleDelaySec = delaySec.coerceIn(-1.5f, 1.5f)) }
    }

    override fun setSubtitleSize(size: SubtitleSizeOption) {
        _playbackToolsState.update { it.copy(subtitleSize = size) }
    }

    override fun setSubtitleColor(color: SubtitleColorOption) {
        _playbackToolsState.update { it.copy(subtitleColor = color) }
    }

    override fun setAllowDecoderFallback(enabled: Boolean) {
        _playbackToolsState.update { it.copy(allowDecoderFallback = enabled) }
    }

    override fun reportActiveVideoDecoder(decoderName: String) {
        _playbackToolsState.update { it.copy(activeDecoderStatus = decoderName) }
    }
}

class Stage2SettingsGateway : SettingsGateway {
    private val _settingsState = MutableStateFlow(
        AppSettingsState(
            thumbnailCacheBytes = 0L,
            lastScanEpochMs = null,
        ),
    )
    override val settingsState: StateFlow<AppSettingsState> = _settingsState.asStateFlow()

    override fun setAutoScanOnColdLaunch(enabled: Boolean) {
        _settingsState.update { it.copy(autoScanOnColdLaunch = enabled) }
    }

    override fun setIncludeHiddenMedia(enabled: Boolean) {
        _settingsState.update { it.copy(includeHiddenMedia = enabled) }
    }

    override fun setSkipRemoteVolumes(enabled: Boolean) {
        _settingsState.update { it.copy(skipRemoteVolumes = enabled) }
    }

    override fun setSkipFilesUnder5Mb(enabled: Boolean) {
        _settingsState.update { it.copy(skipFilesUnder5Mb = enabled) }
    }

    override fun setNetworkBufferProfile(profile: NetworkBufferProfile) {
        _settingsState.update { it.copy(networkBufferProfile = profile) }
    }

    override fun setGestureControlsEnabled(enabled: Boolean) {
        _settingsState.update { it.copy(gestureControlsEnabled = enabled) }
    }

    override fun setHapticsEnabled(enabled: Boolean) {
        _settingsState.update { it.copy(hapticsEnabled = enabled) }
    }

    override fun clearThumbnailCache() {
        _settingsState.update { it.copy(thumbnailCacheBytes = 0L) }
    }
}
