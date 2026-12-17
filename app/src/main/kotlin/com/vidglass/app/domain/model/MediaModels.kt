package com.vidglass.app.domain.model

import androidx.compose.runtime.Immutable

enum class VideoCategory(val label: String) {
    All("All"),
    Camera("Camera"),
    Downloads("Downloads"),
    Movies("Movies"),
    ScreenRecordings("Screen Rec"),
    WhatsApp("WhatsApp"),
    Recents("Recents"),
    Favourites("Favourites"),
    ContinueWatching("Continue"),
}

enum class VideoSortOption(val label: String) {
    DateNewest("Newest First"),
    NameAsc("Name (A\u2013Z)"),
    DurationLongest("Longest Duration"),
    SizeLargest("Largest Size"),
}

enum class FolderSortOption(val label: String) {
    SizeLargest("Largest Size"),
    CountHighest("Most Videos"),
    NameAsc("Name (A\u2013Z)"),
}

enum class VaultLockPolicy(val label: String, val timeoutMs: Long) {
    Immediate("Immediately on background", 0L),
    OneMinute("After 1 minute in background", 60_000L),
    FiveMinutes("After 5 minutes in background", 300_000L),
}

@Immutable
data class PlaylistSummary(
    val id: String,
    val name: String,
    val videoCount: Int,
    val createdAtEpochMs: Long,
)

@Immutable
data class VaultVideoItem(
    val id: String,
    val displayTitle: String,
    val durationMs: Long,
    val plaintextSizeBytes: Long,
    val encryptedSizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val importedAtEpochMs: Long,
    val encryptedFilePath: String,
)

@Immutable
data class VaultUiState(
    val isConfigured: Boolean = false,
    val isUnlocked: Boolean = false,
    val biometricAvailable: Boolean = false,
    val biometricEnabled: Boolean = false,
    val lockPolicy: VaultLockPolicy = VaultLockPolicy.Immediate,
    val itemCount: Int = 0,
    val totalEncryptedBytes: Long = 0L,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val failedAttemptCount: Int = 0,
    val lockoutRemainingSec: Int = 0,
    val unlockedItems: List<VaultVideoItem> = emptyList(),
) {
    val cardSubtitle: String
        get() = when {
            !isConfigured -> "Locked \u2022 Not Set Up"
            isUnlocked -> "Unlocked \u2022 $itemCount ${if (itemCount == 1) "Video" else "Videos"}"
            else -> "Locked \u2022 $itemCount ${if (itemCount == 1) "Video" else "Videos"}"
        }
}

enum class AspectRatioMode(val label: String) {
    Fit("Fit"),
    Fill("Fill"),
    Ratio16x9("16:9"),
    Ratio4x3("4:3"),
    Ratio21x9("21:9"),
}

enum class SubtitleSizeOption(val label: String, val scaleFactor: Float) {
    Small("Small", 0.85f),
    Medium("Medium", 1.0f),
    Large("Large", 1.25f),
    ExtraLarge("Extra Large", 1.5f),
}

enum class SubtitleColorOption(val label: String, val argb: Long) {
    White("White", 0xFFFFFFFF),
    Yellow("Yellow", 0xFFFDE047),
    Amber("Amber", 0xFFFFA94D),
    Cyan("Cyan", 0xFF67E8F9),
}

enum class NetworkBufferProfile(val label: String, val targetBufferSec: Int) {
    Low("Low (15s)", 15),
    Balanced("Balanced (50s)", 50),
    High("High (120s)", 120),
}

enum class EqPreset(val label: String, val bandGainsDb: List<Float>) {
    Flat("Flat", listOf(0f, 0f, 0f, 0f, 0f)),
    Bass("Bass", listOf(7f, 4f, 0f, 1f, 2f)),
    Vocal("Vocal", listOf(-2f, 1f, 5f, 4f, 1f)),
    Custom("Custom", listOf(0f, 0f, 0f, 0f, 0f)),
}

@Immutable
data class VideoItem(
    val id: String,
    val contentUri: String,
    val title: String,
    val folderName: String,
    val relativePath: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val dateModifiedEpochSec: Long,
    val volumeName: String,
    val isFavourite: Boolean = false,
    val lastPositionMs: Long = 0L,
    val lastPlayedAtEpochMs: Long = 0L,
    val categoryHint: VideoCategory = VideoCategory.All,
    val accentSeed: Int = 0,
    val thumbnailCacheKey: String = "",
)

@Immutable
data class FolderSummary(
    val id: String,
    val name: String,
    val videoCount: Int,
    val totalBytes: Long,
    val isSafFolder: Boolean = false,
)

@Immutable
data class StorageSummary(
    val indexedVideoCount: Int,
    val indexedVideoBytes: Long,
    val deviceUsedBytes: Long,
    val deviceTotalBytes: Long,
)

@Immutable
data class AudioDspState(
    val volumePercent: Int = AudioGainLimits.NORMAL_PERCENT,
    val allowBoostTo400: Boolean = true,
    val hearingWarningEnabled: Boolean = true,
    val eqPreset: EqPreset = EqPreset.Flat,
    val eqBandsDb: List<Float> = EqPreset.Flat.bandGainsDb,
    val superBassEnabled: Boolean = false,
    val loudnessEnhancerEnabled: Boolean = false,
    val speechBoosterEnabled: Boolean = false,
    val audioEffectAvailable: Boolean = true,
) {
    val maxAllowedPercent: Int
        get() = if (allowBoostTo400) AudioGainLimits.MAX_PERCENT else AudioGainLimits.NORMAL_PERCENT

    val isBoostActive: Boolean
        get() = volumePercent > AudioGainLimits.NORMAL_PERCENT

    companion object {
        val EQ_BAND_LABELS = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
    }
}

@Immutable
data class PlaybackToolsState(
    val playbackSpeed: Float = 1.0f,
    val resetSpeedPerVideo: Boolean = false,
    val aspectRatio: AspectRatioMode = AspectRatioMode.Fit,
    val pipEnabled: Boolean = true,
    val pipSupported: Boolean = true,
    val backgroundAudioEnabled: Boolean = false,
    val resumeFromLastPlayed: Boolean = true,
    val keepScreenOn: Boolean = true,
    val selectedAudioTrack: String = "Default Audio",
    val availableAudioTracks: List<String> = listOf("Default Audio"),
    val selectedSubtitleTrack: String = "Off",
    val availableSubtitleTracks: List<String> = listOf("Off"),
    val externalSubtitleName: String? = null,
    val activeSubtitleText: String? = null,
    val subtitleDelaySec: Float = 0.0f,
    val subtitleSize: SubtitleSizeOption = SubtitleSizeOption.Medium,
    val subtitleColor: SubtitleColorOption = SubtitleColorOption.White,
    val allowDecoderFallback: Boolean = true,
    val activeDecoderStatus: String = "Media3 Auto (Waiting for video)",
)

enum class StreamProtocol(val badge: String) {
    Hls("HLS"),
    Dash("DASH"),
    Rtsp("RTSP"),
    Progressive("DIRECT"),
    WebPage("WEB"),
}

@Immutable
data class StreamEntry(
    val id: String,
    val title: String,
    val rawUrl: String,
    val displayUrl: String,
    val protocol: StreamProtocol,
    val lastPlayedEpochMs: Long,
    val isFavourite: Boolean = false,
    /** Transient resolved CDN stream URL (strictly in memory; never persisted or logged). */
    val resolvedPlaybackUrl: String? = null,
    /** Transient HTTP request headers (User-Agent, Referer, Cookie) strictly in memory. */
    val playbackHeaders: Map<String, String> = emptyMap(),
) {
    val effectivePlaybackUrl: String
        get() = resolvedPlaybackUrl?.takeIf { it.isNotBlank() } ?: rawUrl
}

@Immutable
data class PlaybackProgressState(
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
)

@Immutable
data class ActivePlaybackState(
    val currentVideo: VideoItem? = null,
    val activeStream: StreamEntry? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isBuffering: Boolean = false,
    val isSeekable: Boolean = true,
    val isLiveStream: Boolean = false,
    val isControlsLocked: Boolean = false,
    val isOrientationLocked: Boolean = false,
    val isFullscreen: Boolean = false,
    val playbackError: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val hasNextInQueue: Boolean = false,
    val hasPreviousInQueue: Boolean = false,
    val isVaultPlayback: Boolean = false,
) {
    val activeTitle: String?
        get() = currentVideo?.title ?: activeStream?.title

    val hasActiveSession: Boolean
        get() = currentVideo != null || activeStream != null
}

@Immutable
data class AppSettingsState(
    val autoScanOnColdLaunch: Boolean = true,
    val includeHiddenMedia: Boolean = false,
    val skipRemoteVolumes: Boolean = true,
    val skipFilesUnder5Mb: Boolean = false,
    val networkBufferProfile: NetworkBufferProfile = NetworkBufferProfile.Balanced,
    val thumbnailCacheBytes: Long = 0L,
    val gestureControlsEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val lastScanEpochMs: Long? = null,
    val safFolders: List<String> = emptyList(),
)
