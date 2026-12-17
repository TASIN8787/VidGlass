package com.vidglass.app.domain.repository

import androidx.media3.common.Player
import androidx.paging.PagingData
import com.vidglass.app.domain.model.ActivePlaybackState
import com.vidglass.app.domain.model.AppSettingsState
import com.vidglass.app.domain.model.AspectRatioMode
import com.vidglass.app.domain.model.AudioDspState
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface MediaLibraryRepository {
    val videos: StateFlow<List<VideoItem>>
    val folders: StateFlow<List<FolderSummary>>
    val playlists: StateFlow<List<PlaylistSummary>>
    val storageSummary: StateFlow<StorageSummary>
    val scanState: StateFlow<ScanState>
    val permissionState: StateFlow<PermissionState>
    val isPreviewDataMode: Boolean

    fun pagedVideos(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String? = null,
        playlistId: String? = null,
    ): Flow<PagingData<VideoItem>>

    suspend fun getOrderedSnapshot(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String? = null,
        playlistId: String? = null,
    ): List<VideoItem>

    fun queryVideos(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String? = null,
    ): List<VideoItem>

    fun toggleFavourite(videoId: String)
    fun setFavouritesBatch(videoIds: List<String>, isFavourite: Boolean)
    fun createPlaylist(name: String, initialVideoIds: List<String> = emptyList())
    fun addVideosToPlaylist(playlistId: String, videoIds: List<String>)
    fun removeVideoFromPlaylist(playlistId: String, videoId: String)
    fun deletePlaylist(playlistId: String)
    fun updatePlaybackProgress(videoId: String, positionMs: Long)
    fun addManuallyPickedVideos(items: List<VideoItem>)
    fun clearScannedVideosOnRevocation()
    fun removeSafFolderEntries(treeUri: String)
    suspend fun executeScanPass(
        isPartialAccess: Boolean,
        onProgress: (scannedCount: Int, indexedBytes: Long, currentVolume: String?) -> Unit,
    ): com.vidglass.app.data.scanner.ScanExecutionSummary
}

interface StreamHistoryRepository {
    val recentStreams: StateFlow<List<StreamEntry>>
    fun recordStream(entry: StreamEntry)
    fun removeStream(id: String)
    fun toggleFavourite(id: String)
}

interface PlaybackSessionGateway {
    val player: StateFlow<Player?>
    val playbackState: StateFlow<ActivePlaybackState>
    val playbackProgress: StateFlow<PlaybackProgressState>
    val audioDspState: StateFlow<AudioDspState>
    val playbackToolsState: StateFlow<PlaybackToolsState>

    fun openLocalVideo(video: VideoItem, queue: List<VideoItem>)
    fun updateQueueAroundCurrent(queue: List<VideoItem>)
    fun openVaultVideo(vaultItem: VaultVideoItem)
    fun openStream(entry: StreamEntry)
    fun retryPlayback()
    fun pauseForBackgroundIfNeeded()
    fun persistCurrentPositionNow()
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun skipBy(deltaMs: Long)
    fun playNext(): Boolean
    fun playPrevious(): Boolean
    fun upNextVideo(): VideoItem?
    fun toggleControlsLocked()
    fun toggleOrientationLocked()
    fun toggleFullscreen()
    fun setFullscreen(fullscreen: Boolean)

    // Shared Audio DSP (synchronized across Player, Amplifier, and Settings)
    fun setVolumePercent(percent: Int)
    fun setAllowBoostTo400(allowed: Boolean)
    fun setHearingWarningEnabled(enabled: Boolean)
    fun setEqPreset(preset: EqPreset)
    fun setEqBandGain(bandIndex: Int, gainDb: Float)
    fun setSuperBass(enabled: Boolean)
    fun setLoudnessEnhancer(enabled: Boolean)
    fun setSpeechBooster(enabled: Boolean)
    fun resetAudioToNormal()

    // Playback Tools
    fun setPlaybackSpeed(speed: Float)
    fun setResetSpeedPerVideo(resetPerVideo: Boolean)
    fun setAspectRatio(mode: AspectRatioMode)
    fun setPipEnabled(enabled: Boolean)
    fun setBackgroundAudioEnabled(enabled: Boolean)
    fun setResumeFromLastPlayed(enabled: Boolean)
    fun setKeepScreenOn(enabled: Boolean)
    fun selectAudioTrack(track: String)
    fun selectSubtitleTrack(track: String)
    fun loadExternalSubtitle(uriString: String, displayName: String?)
    fun clearExternalSubtitle()
    fun setSubtitleDelaySec(delaySec: Float)
    fun setSubtitleSize(size: SubtitleSizeOption)
    fun setSubtitleColor(color: SubtitleColorOption)
    fun setAllowDecoderFallback(enabled: Boolean)
    fun reportActiveVideoDecoder(decoderName: String)
}

interface SettingsGateway {
    val settingsState: StateFlow<AppSettingsState>
    fun setAutoScanOnColdLaunch(enabled: Boolean)
    fun setIncludeHiddenMedia(enabled: Boolean)
    fun setSkipRemoteVolumes(enabled: Boolean)
    fun setSkipFilesUnder5Mb(enabled: Boolean)
    fun setNetworkBufferProfile(profile: NetworkBufferProfile)
    fun setGestureControlsEnabled(enabled: Boolean)
    fun setHapticsEnabled(enabled: Boolean)
    fun clearThumbnailCache()
}
