package com.vidglass.app.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.data.local.prefs.SettingsDataStore
import com.vidglass.app.data.vault.PrivateVaultRepository
import com.vidglass.app.domain.model.ActivePlaybackState
import com.vidglass.app.domain.model.AspectRatioMode
import com.vidglass.app.domain.model.AudioDspState
import com.vidglass.app.domain.model.EqPreset
import com.vidglass.app.domain.model.PlaybackProgressState
import com.vidglass.app.domain.model.PlaybackToolsState
import com.vidglass.app.domain.model.StreamEntry
import com.vidglass.app.domain.model.SubtitleColorOption
import com.vidglass.app.domain.model.SubtitleSizeOption
import com.vidglass.app.domain.model.VaultVideoItem
import com.vidglass.app.domain.model.VideoItem
import com.vidglass.app.domain.repository.MediaLibraryRepository
import com.vidglass.app.domain.repository.PlaybackSessionGateway
import com.vidglass.app.playback.audio.AudioDspEngine
import com.vidglass.app.playback.subtitle.ExternalSubtitleParser
import com.vidglass.app.playback.subtitle.SubtitleCue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Single application-scoped AndroidX Media3 [MediaController] gateway bound to
 * [VidGlassPlaybackService]. Owns playback state, ordered queue synchronization, resume position
 * persistence in Room, real Media3 error mapping, and vault-lock playback termination.
 *
 * All [Player] interactions execute strictly on the Main looper (Media3 requirement), while Room
 * persistence runs off the main thread inside [MediaLibraryRepository].
 */
class Media3PlaybackController(
    context: Context,
    private val mediaLibraryRepository: MediaLibraryRepository,
    private val privateVaultRepository: PrivateVaultRepository,
    private val audioDspEngine: AudioDspEngine,
    private val settingsDataStore: SettingsDataStore,
    private val activeStreamHeaders: AtomicReference<Map<String, String>>,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : PlaybackSessionGateway {

    private data class Media3TrackOption(
        val label: String,
        val trackGroup: TrackGroup,
        val trackIndex: Int,
    )

    private val appContext = context.applicationContext

    private val _player = MutableStateFlow<Player?>(null)
    override val player: StateFlow<Player?> = _player.asStateFlow()

    private val _playbackState = MutableStateFlow(ActivePlaybackState())
    override val playbackState: StateFlow<ActivePlaybackState> = _playbackState.asStateFlow()

    private val _playbackProgress = MutableStateFlow(PlaybackProgressState())
    override val playbackProgress: StateFlow<PlaybackProgressState> = _playbackProgress.asStateFlow()

    override val audioDspState: StateFlow<AudioDspState> = audioDspEngine.state

    private val _playbackToolsState = MutableStateFlow(
        PlaybackToolsState(
            pipSupported = PictureInPictureHelper.isSupported(appContext),
        ),
    )
    override val playbackToolsState: StateFlow<PlaybackToolsState> = _playbackToolsState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var isConnecting: Boolean = false
    private var pendingCommand: ((MediaController) -> Unit)? = null

    private var activeQueue: List<VideoItem> = emptyList()
    private var activeVaultItem: VaultVideoItem? = null
    private var positionTickerJob: Job? = null
    private var embeddedCueDelayJob: Job? = null
    private var lastPersistedPositionMs: Long = -1L
    private var lastPersistedVideoId: String? = null
    private var lastPersistedAtWallMs: Long = 0L

    private var audioTrackMap: Map<String, Media3TrackOption> = emptyMap()
    private var embeddedSubtitleTrackMap: Map<String, Media3TrackOption> = emptyMap()
    private var externalSubtitleCues: List<SubtitleCue> = emptyList()
    private var externalSubtitleLabel: String? = null
    private var usingExternalSubtitle: Boolean = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playbackState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startPositionTicker()
            } else {
                stopPositionTicker()
                persistCurrentPositionNow()
            }
        }

        override fun onPlaybackStateChanged(playbackStateCode: Int) {
            val controller = _player.value ?: return
            val duration = controller.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                ?: _playbackState.value.durationMs
            val pos = controller.currentPosition.coerceAtLeast(0L)
            val buffered = controller.bufferedPosition.coerceAtLeast(0L)
            val isBuffering = playbackStateCode == Player.STATE_BUFFERING
            val isLive = _playbackState.value.activeStream != null && controller.isCurrentMediaItemLive
            val isSeekable = when {
                _playbackState.value.currentVideo != null -> true
                isLive -> false
                else -> controller.isCurrentMediaItemSeekable
            }

            val finalPos = if (playbackStateCode == Player.STATE_ENDED && duration > 0L) duration else pos
            val finalDuration = if (isLive) 0L else duration
            _playbackProgress.value = PlaybackProgressState(
                positionMs = finalPos,
                bufferedPositionMs = buffered,
                durationMs = finalDuration,
            )
            _playbackState.update { state ->
                state.copy(
                    isBuffering = isBuffering,
                    durationMs = finalDuration,
                    positionMs = finalPos,
                    bufferedPositionMs = buffered,
                    isSeekable = isSeekable,
                    isLiveStream = isLive,
                    hasNextInQueue = controller.hasNextMediaItem(),
                    hasPreviousInQueue = controller.hasPreviousMediaItem(),
                    playbackError = if (playbackStateCode == Player.STATE_READY) null else state.playbackError,
                )
            }

            if (playbackStateCode == Player.STATE_ENDED) {
                // Reset resume point to 0 so completed videos start fresh next time
                val finishedId = _playbackState.value.currentVideo?.id
                if (finishedId != null && !_playbackState.value.isVaultPlayback) {
                    mediaLibraryRepository.updatePlaybackProgress(finishedId, 0L)
                    lastPersistedVideoId = finishedId
                    lastPersistedPositionMs = 0L
                }
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val controller = _player.value ?: return
            if (timeline.isEmpty) return
            val isLive = _playbackState.value.activeStream != null && controller.isCurrentMediaItemLive
            val duration = controller.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
            val isSeekable = when {
                _playbackState.value.currentVideo != null -> true
                isLive -> false
                else -> controller.isCurrentMediaItemSeekable
            }
            val resolvedDur = if (isLive) 0L else duration.takeIf { it > 0L } ?: _playbackState.value.durationMs
            val buffered = controller.bufferedPosition.coerceAtLeast(0L)
            _playbackProgress.update {
                it.copy(
                    bufferedPositionMs = buffered,
                    durationMs = resolvedDur,
                )
            }
            _playbackState.update { state ->
                state.copy(
                    isLiveStream = isLive,
                    isSeekable = isSeekable,
                    durationMs = resolvedDur,
                    bufferedPositionMs = buffered,
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val controller = _player.value ?: return
            persistCurrentPositionNow()

            val transitionId = mediaItem?.mediaId
            val matchedVideo = if (transitionId != null) {
                activeQueue.firstOrNull { it.id == transitionId }
            } else {
                null
            }

            if (matchedVideo != null) {
                val duration = controller.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                    ?: matchedVideo.durationMs
                val startPos = controller.currentPosition.coerceAtLeast(0L)
                val isVault = activeVaultItem != null && matchedVideo.volumeName == "vault"
                _playbackProgress.value = PlaybackProgressState(
                    positionMs = startPos,
                    bufferedPositionMs = controller.bufferedPosition.coerceAtLeast(0L),
                    durationMs = duration,
                )
                _playbackState.update { state ->
                    state.copy(
                        currentVideo = matchedVideo,
                        activeStream = null,
                        durationMs = duration,
                        positionMs = startPos,
                        videoWidth = matchedVideo.width,
                        videoHeight = matchedVideo.height,
                        playbackError = null,
                        hasNextInQueue = controller.hasNextMediaItem(),
                        hasPreviousInQueue = controller.hasPreviousMediaItem(),
                        isVaultPlayback = isVault,
                    )
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val pos = newPosition.positionMs.coerceAtLeast(0L)
            _playbackProgress.update { it.copy(positionMs = pos) }
            _playbackState.update { it.copy(positionMs = pos) }
            updateExternalSubtitleForPosition(pos)
        }

        override fun onCues(cueGroup: CueGroup) {
            if (usingExternalSubtitle) return
            val tools = _playbackToolsState.value
            if (tools.selectedSubtitleTrack == "Off") {
                if (tools.activeSubtitleText != null) {
                    _playbackToolsState.update { it.copy(activeSubtitleText = null) }
                }
                return
            }
            val cueText = cueGroup.cues
                .mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotBlank) }
                .joinToString("\n")
                .takeIf { it.isNotBlank() }

            val delayMs = (tools.subtitleDelaySec * 1_000f).toLong()
            embeddedCueDelayJob?.cancel()
            if (delayMs > 0L && cueText != null) {
                embeddedCueDelayJob = applicationScope.launch(dispatchers.main) {
                    delay(delayMs)
                    if (!usingExternalSubtitle && _playbackToolsState.value.selectedSubtitleTrack != "Off") {
                        _playbackToolsState.update { it.copy(activeSubtitleText = cueText) }
                    }
                }
            } else {
                _playbackToolsState.update { it.copy(activeSubtitleText = cueText) }
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                // Media3 1.1+ already delivers display-oriented width/height in VideoSize
                _playbackState.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val audioTracks = mutableListOf<String>()
            val newAudioMap = linkedMapOf<String, Media3TrackOption>()
            var selectedAudio = "Default Audio"

            val subtitleTracks = mutableListOf("Off")
            val newSubMap = linkedMapOf<String, Media3TrackOption>()
            var selectedSubtitle = if (usingExternalSubtitle && externalSubtitleLabel != null) {
                externalSubtitleLabel!!
            } else {
                "Off"
            }

            tracks.groups.forEach { group ->
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        for (i in 0 until group.length) {
                            if (!group.isTrackSupported(i)) continue
                            val fmt = group.getTrackFormat(i)
                            val baseLabel = fmt.label?.takeIf { it.isNotBlank() }
                                ?: fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.let {
                                    java.util.Locale.forLanguageTag(it).displayLanguage
                                        .replaceFirstChar { ch -> ch.uppercase() }
                                        .ifBlank { it.uppercase() }
                                }
                                ?: "Audio Track ${audioTracks.size + 1}"
                            val uniqueLabel = disambiguateLabel(baseLabel, newAudioMap.keys)
                            audioTracks.add(uniqueLabel)
                            newAudioMap[uniqueLabel] = Media3TrackOption(uniqueLabel, group.mediaTrackGroup, i)
                            if (group.isTrackSelected(i)) {
                                selectedAudio = uniqueLabel
                            }
                        }
                    }

                    C.TRACK_TYPE_TEXT -> {
                        for (i in 0 until group.length) {
                            if (!group.isTrackSupported(i)) continue
                            val fmt = group.getTrackFormat(i)
                            val baseLabel = fmt.label?.takeIf { it.isNotBlank() }
                                ?: fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.let {
                                    java.util.Locale.forLanguageTag(it).displayLanguage
                                        .replaceFirstChar { ch -> ch.uppercase() }
                                        .ifBlank { it.uppercase() }
                                }
                                ?: "Subtitle ${subtitleTracks.size}"
                            val uniqueLabel = disambiguateLabel(baseLabel, newSubMap.keys)
                            subtitleTracks.add(uniqueLabel)
                            newSubMap[uniqueLabel] = Media3TrackOption(uniqueLabel, group.mediaTrackGroup, i)
                            if (!usingExternalSubtitle && group.isTrackSelected(i)) {
                                selectedSubtitle = uniqueLabel
                            }
                        }
                    }
                }
            }

            externalSubtitleLabel?.let { extLabel ->
                if (extLabel !in subtitleTracks) {
                    subtitleTracks.add(extLabel)
                }
            }

            audioTrackMap = newAudioMap
            embeddedSubtitleTrackMap = newSubMap

            _playbackToolsState.update { current ->
                current.copy(
                    availableAudioTracks = audioTracks.ifEmpty { listOf("Default Audio") },
                    selectedAudioTrack = if (audioTracks.isEmpty()) "Default Audio" else selectedAudio,
                    availableSubtitleTracks = subtitleTracks,
                    selectedSubtitleTrack = selectedSubtitle,
                    activeSubtitleText = if (selectedSubtitle == "Off") null else current.activeSubtitleText,
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Never log raw URLs or auth query parameters; log only the Media3 error code name.
            Log.w(TAG, "Media3 playback error code=${error.errorCode} (${PlaybackException.getErrorCodeName(error.errorCode)})")
            stopPositionTicker()
            val mapped = PlaybackErrorMapper.mapException(error)
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    playbackError = mapped,
                )
            }
        }
    }

    init {
        // Hydrate persisted Playback Tools preferences off the main thread
        applicationScope.launch(dispatchers.io) {
            val prefs = settingsDataStore.preferencesFlow.first()
            _playbackToolsState.update { current ->
                current.copy(
                    playbackSpeed = prefs.playbackSpeed,
                    resetSpeedPerVideo = prefs.resetSpeedPerVideo,
                    aspectRatio = prefs.aspectRatio,
                    pipEnabled = prefs.pipEnabled,
                    pipSupported = PictureInPictureHelper.isSupported(appContext),
                    backgroundAudioEnabled = prefs.backgroundAudioEnabled,
                    resumeFromLastPlayed = prefs.resumeFromLastPlayed,
                    keepScreenOn = prefs.keepScreenOn,
                    subtitleDelaySec = prefs.subtitleDelaySec,
                    subtitleSize = prefs.subtitleSize,
                    subtitleColor = prefs.subtitleColor,
                    allowDecoderFallback = prefs.allowDecoderFallback,
                )
            }
            applicationScope.launch(dispatchers.main) {
                _player.value?.let { applyPlayerParameters(it) }
            }
        }

        // Immediately stop encrypted vault playback if Private Vault locks (manual or background auto-lock)
        applicationScope.launch(dispatchers.main) {
            privateVaultRepository.vaultState.collect { vault ->
                if (!vault.isUnlocked && _playbackState.value.isVaultPlayback) {
                    stopAndClearVaultPlayback()
                }
            }
        }
    }

    private fun ensureController(onReady: (MediaController) -> Unit) {
        applicationScope.launch(dispatchers.main) {
            val existing = _player.value as? MediaController
            if (existing != null && existing.isConnected) {
                onReady(existing)
                return@launch
            }
            if (existing != null && !existing.isConnected) {
                runCatching { existing.removeListener(playerListener) }
                _player.value = null
            }
            pendingCommand = onReady
            if (isConnecting) return@launch

            isConnecting = true
            val token = SessionToken(
                appContext,
                ComponentName(appContext, VidGlassPlaybackService::class.java),
            )
            val future = MediaController.Builder(appContext, token)
                .setListener(
                    object : MediaController.Listener {
                        override fun onDisconnected(controller: MediaController) {
                            stopPositionTicker()
                            if (_player.value === controller) {
                                _player.value = null
                                _playbackState.update { it.copy(isPlaying = false, isBuffering = false) }
                            }
                        }
                    },
                )
                .buildAsync()
            controllerFuture = future
            future.addListener(
                {
                    isConnecting = false
                    runCatching { future.get() }
                        .onSuccess { controller ->
                            controller.addListener(playerListener)
                            applyPlayerParameters(controller)
                            _player.value = controller
                            val cmd = pendingCommand
                            pendingCommand = null
                            cmd?.invoke(controller)
                        }
                        .onFailure { err ->
                            Log.e(TAG, "Failed to connect MediaController", err)
                            _playbackState.update {
                                it.copy(
                                    isPlaying = false,
                                    isBuffering = false,
                                    playbackError = "Unable to start VidGlass playback service. Tap Retry.",
                                )
                            }
                        }
                },
                ContextCompat.getMainExecutor(appContext),
            )
        }
    }

    /** Caps Binder MediaItem queue size around the active index to avoid TransactionTooLargeException on huge libraries. */
    private fun windowQueueAround(queue: List<VideoItem>, targetIndex: Int): Pair<List<VideoItem>, Int> {
        if (queue.size <= MAX_BINDER_QUEUE_SIZE) return queue to targetIndex
        val half = MAX_BINDER_QUEUE_SIZE / 2
        val start = (targetIndex - half).coerceAtLeast(0)
        val end = (start + MAX_BINDER_QUEUE_SIZE).coerceAtMost(queue.size)
        val adjustedStart = (end - MAX_BINDER_QUEUE_SIZE).coerceAtLeast(0)
        return queue.subList(adjustedStart, end) to (targetIndex - adjustedStart)
    }

    override fun openLocalVideo(video: VideoItem, queue: List<VideoItem>) {
        persistCurrentPositionNow()
        resetPerVideoTransientTools()
        val normalizedQueue = buildList {
            if (queue.isEmpty()) {
                add(video)
            } else {
                addAll(queue)
                if (none { it.id == video.id }) {
                    add(0, video)
                }
            }
        }
        val fullStartIndex = normalizedQueue.indexOfFirst { it.id == video.id }.coerceAtLeast(0)
        val (windowedQueue, startIndex) = windowQueueAround(normalizedQueue, fullStartIndex)
        val startPositionMs = PlaybackResumePolicy.computeStartPositionMs(
            savedPositionMs = video.lastPositionMs,
            durationMs = video.durationMs,
            resumeEnabled = _playbackToolsState.value.resumeFromLastPlayed,
        )

        activeQueue = windowedQueue
        activeVaultItem = null
        activeStreamHeaders.set(emptyMap())

        _playbackProgress.value = PlaybackProgressState(
            positionMs = startPositionMs,
            bufferedPositionMs = 0L,
            durationMs = video.durationMs,
        )
        _playbackState.update {
            it.copy(
                currentVideo = video,
                activeStream = null,
                isPlaying = false,
                positionMs = startPositionMs,
                bufferedPositionMs = 0L,
                durationMs = video.durationMs,
                isBuffering = true,
                isSeekable = true,
                isLiveStream = false,
                playbackError = null,
                videoWidth = video.width,
                videoHeight = video.height,
                hasNextInQueue = startIndex < windowedQueue.lastIndex,
                hasPreviousInQueue = startIndex > 0,
                isVaultPlayback = false,
            )
        }

        ensureController { controller ->
            val mediaItems = windowedQueue.map { toLocalMediaItem(it) }
            controller.setMediaItems(mediaItems, startIndex, startPositionMs)
            applyPlayerParameters(controller)
            controller.prepare()
            controller.play()
        }
    }

    /**
     * Silently expands the active Media3 playlist with surrounding library videos without
     * interrupting or re-buffering the currently playing item.
     */
    override fun updateQueueAroundCurrent(queue: List<VideoItem>) {
        val current = _playbackState.value.currentVideo ?: return
        if (_playbackState.value.isVaultPlayback || queue.size <= 1) return
        val rawTargetIdx = queue.indexOfFirst { it.id == current.id }
        if (rawTargetIdx < 0) return

        val (windowedQueue, targetIdx) = windowQueueAround(queue, rawTargetIdx)
        activeQueue = windowedQueue
        val before = windowedQueue.subList(0, targetIdx)
        val after = windowedQueue.subList(targetIdx + 1, windowedQueue.size)

        applicationScope.launch(dispatchers.main) {
            val controller = _player.value as? MediaController ?: return@launch
            if (controller.currentMediaItem?.mediaId != current.id) return@launch
            val currentIdx = controller.currentMediaItemIndex
            if (controller.mediaItemCount == 1 && currentIdx == 0) {
                if (before.isNotEmpty()) {
                    controller.addMediaItems(0, before.map { toLocalMediaItem(it) })
                }
                if (after.isNotEmpty()) {
                    controller.addMediaItems(after.map { toLocalMediaItem(it) })
                }
            }
            _playbackState.update {
                it.copy(
                    hasNextInQueue = controller.hasNextMediaItem(),
                    hasPreviousInQueue = controller.hasPreviousMediaItem(),
                )
            }
        }
    }

    override fun openVaultVideo(vaultItem: VaultVideoItem) {
        if (!privateVaultRepository.vaultState.value.isUnlocked) return
        persistCurrentPositionNow()
        resetPerVideoTransientTools()
        activeStreamHeaders.set(emptyMap())

        val encryptedFileName = File(vaultItem.encryptedFilePath).name
        val vaultUri = VaultDataSource.buildUri(encryptedFileName)
        val syntheticVideo = VideoItem(
            id = "vault-${vaultItem.id}",
            contentUri = vaultUri,
            title = vaultItem.displayTitle,
            folderName = "Private Vault",
            relativePath = "Encrypted App Storage",
            durationMs = vaultItem.durationMs,
            sizeBytes = vaultItem.plaintextSizeBytes,
            width = vaultItem.width,
            height = vaultItem.height,
            mimeType = vaultItem.mimeType,
            dateModifiedEpochSec = vaultItem.importedAtEpochMs / 1000L,
            volumeName = "vault",
        )

        activeQueue = listOf(syntheticVideo)
        activeVaultItem = vaultItem

        _playbackProgress.value = PlaybackProgressState(
            positionMs = 0L,
            bufferedPositionMs = 0L,
            durationMs = vaultItem.durationMs,
        )
        _playbackState.update {
            it.copy(
                currentVideo = syntheticVideo,
                activeStream = null,
                isPlaying = false,
                positionMs = 0L,
                bufferedPositionMs = 0L,
                durationMs = vaultItem.durationMs,
                isBuffering = true,
                isSeekable = true,
                isLiveStream = false,
                playbackError = null,
                videoWidth = vaultItem.width,
                videoHeight = vaultItem.height,
                hasNextInQueue = false,
                hasPreviousInQueue = false,
                isVaultPlayback = true,
            )
        }

        ensureController { controller ->
            // Use generic MediaMetadata title so Android lockscreen/notification never leaks private filenames
            val item = MediaItem.Builder()
                .setMediaId(syntheticVideo.id)
                .setUri(Uri.parse(vaultUri))
                .setMimeType(vaultItem.mimeType.ifBlank { null })
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Private Vault Video")
                        .build(),
                )
                .build()
            controller.setMediaItem(item, 0L)
            applyPlayerParameters(controller)
            controller.prepare()
            controller.play()
        }
    }

    override fun openStream(entry: StreamEntry) {
        persistCurrentPositionNow()
        resetPerVideoTransientTools()
        activeQueue = emptyList()
        activeVaultItem = null
        activeStreamHeaders.set(entry.playbackHeaders)

        _playbackProgress.value = PlaybackProgressState(
            positionMs = 0L,
            bufferedPositionMs = 0L,
            durationMs = 0L,
        )
        _playbackState.update {
            it.copy(
                currentVideo = null,
                activeStream = entry,
                isPlaying = false,
                positionMs = 0L,
                bufferedPositionMs = 0L,
                durationMs = 0L,
                isBuffering = true,
                isSeekable = entry.protocol != com.vidglass.app.domain.model.StreamProtocol.Rtsp,
                isLiveStream = entry.protocol == com.vidglass.app.domain.model.StreamProtocol.Rtsp,
                playbackError = null,
                videoWidth = 0,
                videoHeight = 0,
                hasNextInQueue = false,
                hasPreviousInQueue = false,
                isVaultPlayback = false,
            )
        }

        ensureController { controller ->
            val targetUrl = entry.effectivePlaybackUrl
            val builder = MediaItem.Builder()
                .setMediaId(entry.id)
                .setUri(Uri.parse(targetUrl))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(entry.title)
                        .build(),
                )
            // Hint manifest MIME when protocol or path explicitly signals HLS/DASH.
            val lowerPath = Uri.parse(targetUrl).path?.lowercase(java.util.Locale.US).orEmpty()
            when {
                entry.protocol == com.vidglass.app.domain.model.StreamProtocol.Hls ||
                    lowerPath.endsWith(".m3u8") -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
                entry.protocol == com.vidglass.app.domain.model.StreamProtocol.Dash ||
                    lowerPath.endsWith(".mpd") -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
            }
            controller.setMediaItem(builder.build(), 0L)
            applyPlayerParameters(controller)
            controller.prepare()
            controller.play()
        }
    }

    override fun retryPlayback() {
        val state = _playbackState.value
        _playbackState.update { it.copy(playbackError = null, isBuffering = true) }
        ensureController { controller ->
            if (controller.mediaItemCount > 0) {
                if (state.isLiveStream) {
                    controller.seekToDefaultPosition()
                }
                controller.prepare()
                controller.play()
            } else if (state.currentVideo != null && !state.isVaultPlayback) {
                openLocalVideo(state.currentVideo, activeQueue)
            } else if (state.activeStream != null) {
                openStream(state.activeStream)
            } else {
                activeVaultItem?.let { openVaultVideo(it) }
            }
        }
    }

    override fun pauseForBackgroundIfNeeded() {
        persistCurrentPositionNow()
        if (_playbackToolsState.value.backgroundAudioEnabled && !_playbackState.value.isVaultPlayback) {
            return
        }
        applicationScope.launch(dispatchers.main) {
            _player.value?.pause()
        }
    }

    override fun persistCurrentPositionNow() {
        val state = _playbackState.value
        val video = state.currentVideo ?: return
        if (state.isVaultPlayback) return // Never leak vault history to public Room videos table

        val livePos = _player.value?.currentPosition?.coerceAtLeast(0L) ?: state.positionMs
        val duration = _player.value?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: state.durationMs
        val persisted = PlaybackResumePolicy.computePersistedPositionMs(livePos, duration)

        if (video.id == lastPersistedVideoId && persisted == lastPersistedPositionMs) return
        lastPersistedVideoId = video.id
        lastPersistedPositionMs = persisted
        lastPersistedAtWallMs = System.currentTimeMillis()
        mediaLibraryRepository.updatePlaybackProgress(video.id, persisted)
    }

    override fun togglePlayPause() {
        applicationScope.launch(dispatchers.main) {
            val controller = (_player.value as? MediaController)?.takeIf { it.isConnected }
            if (controller == null) {
                // Gracefully recover if Android reclaimed the idle playback service after hours paused
                val state = _playbackState.value
                when {
                    state.currentVideo != null && !state.isVaultPlayback -> openLocalVideo(state.currentVideo, activeQueue)
                    state.activeStream != null -> openStream(state.activeStream)
                    activeVaultItem != null -> activeVaultItem?.let { openVaultVideo(it) }
                }
                return@launch
            }
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekTo(0L)
                controller.play()
            } else if (controller.isPlaying) {
                controller.pause()
            } else {
                if (controller.playbackState == Player.STATE_IDLE) {
                    controller.prepare()
                }
                controller.play()
            }
        }
    }

    override fun seekTo(positionMs: Long) {
        applicationScope.launch(dispatchers.main) {
            val controller = _player.value ?: return@launch
            if (!controller.isCurrentMediaItemSeekable && _playbackState.value.currentVideo == null) return@launch
            val duration = controller.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                ?: _playbackProgress.value.durationMs.takeIf { it > 0L }
                ?: _playbackState.value.durationMs
            val target = PlaybackResumePolicy.clampSeekTarget(0L, positionMs, duration)
            controller.seekTo(target)
            _playbackProgress.update { it.copy(positionMs = target, durationMs = duration) }
            _playbackState.update { it.copy(positionMs = target) }
            persistCurrentPositionNow()
        }
    }

    override fun skipBy(deltaMs: Long) {
        applicationScope.launch(dispatchers.main) {
            val controller = _player.value ?: return@launch
            val current = controller.currentPosition.coerceAtLeast(0L)
            val duration = controller.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                ?: _playbackProgress.value.durationMs.takeIf { it > 0L }
                ?: _playbackState.value.durationMs
            val target = PlaybackResumePolicy.clampSeekTarget(current, deltaMs, duration)
            controller.seekTo(target)
            _playbackProgress.update { it.copy(positionMs = target, durationMs = duration) }
            _playbackState.update { it.copy(positionMs = target) }
            persistCurrentPositionNow()
        }
    }

    override fun playNext(): Boolean {
        val controller = _player.value ?: return false
        if (!controller.hasNextMediaItem()) return false
        persistCurrentPositionNow()
        controller.seekToNextMediaItem()
        controller.play()
        return true
    }

    override fun playPrevious(): Boolean {
        val controller = _player.value ?: return false
        if (controller.currentPosition > 3_000L && !controller.hasPreviousMediaItem()) {
            controller.seekTo(0L)
            return true
        }
        if (controller.hasPreviousMediaItem()) {
            persistCurrentPositionNow()
            controller.seekToPreviousMediaItem()
            controller.play()
            return true
        }
        controller.seekTo(0L)
        return true
    }

    override fun upNextVideo(): VideoItem? {
        val currentId = _playbackState.value.currentVideo?.id ?: return null
        if (_playbackState.value.isVaultPlayback) return null
        val idx = activeQueue.indexOfFirst { it.id == currentId }
        return if (idx in 0 until activeQueue.lastIndex) activeQueue[idx + 1] else null
    }

    override fun toggleControlsLocked() {
        _playbackState.update { it.copy(isControlsLocked = !it.isControlsLocked) }
    }

    override fun toggleOrientationLocked() {
        _playbackState.update { it.copy(isOrientationLocked = !it.isOrientationLocked) }
    }

    override fun toggleFullscreen() {
        _playbackState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    override fun setFullscreen(fullscreen: Boolean) {
        _playbackState.update { it.copy(isFullscreen = fullscreen) }
    }

    // Shared Audio DSP (0..400% VidGlassAudioProcessor + 5-band EQ + session LoudnessEnhancer + DataStore)
    override fun setVolumePercent(percent: Int) {
        audioDspEngine.setVolumePercent(percent)
        syncPlayerGainFloor()
    }

    override fun setAllowBoostTo400(allowed: Boolean) {
        audioDspEngine.setAllowBoostTo400(allowed)
        syncPlayerGainFloor()
    }

    override fun setHearingWarningEnabled(enabled: Boolean) {
        audioDspEngine.setHearingWarningEnabled(enabled)
    }

    override fun setEqPreset(preset: EqPreset) {
        audioDspEngine.setEqPreset(preset)
    }

    override fun setEqBandGain(bandIndex: Int, gainDb: Float) {
        audioDspEngine.setEqBandGain(bandIndex, gainDb)
    }

    override fun setSuperBass(enabled: Boolean) {
        audioDspEngine.setSuperBass(enabled)
    }

    override fun setLoudnessEnhancer(enabled: Boolean) {
        audioDspEngine.setLoudnessEnhancer(enabled)
    }

    override fun setSpeechBooster(enabled: Boolean) {
        audioDspEngine.setSpeechBooster(enabled)
    }

    override fun resetAudioToNormal() {
        audioDspEngine.resetAudioToNormal()
        syncPlayerGainFloor()
    }

    private fun syncPlayerGainFloor() {
        applicationScope.launch(dispatchers.main) {
            val player = _player.value ?: return@launch
            val pct = audioDspEngine.state.value.volumePercent
            // PCM playback runs cleanly through VidGlassAudioProcessor (0.0x..4.0x with 20ms ramp);
            // only force player.volume = 0f if PCM DSP isn't active (e.g. encoded passthrough).
            player.volume = if (pct == 0 && !audioDspEngine.audioProcessor.isPcmPipelineActive) 0f else 1f
        }
    }

    // Playback Tools (persisted in DataStore & wired directly to Media3)
    override fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        _playbackToolsState.update { it.copy(playbackSpeed = clamped) }
        applicationScope.launch(dispatchers.main) {
            _player.value?.playbackParameters = PlaybackParameters(clamped)
        }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setPlaybackSpeed(clamped)
        }
    }

    override fun setResetSpeedPerVideo(resetPerVideo: Boolean) {
        _playbackToolsState.update { it.copy(resetSpeedPerVideo = resetPerVideo) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setResetSpeedPerVideo(resetPerVideo)
        }
    }

    override fun setAspectRatio(mode: AspectRatioMode) {
        _playbackToolsState.update { it.copy(aspectRatio = mode) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setAspectRatio(mode)
        }
    }

    override fun setPipEnabled(enabled: Boolean) {
        val effective = enabled && _playbackToolsState.value.pipSupported
        _playbackToolsState.update { it.copy(pipEnabled = effective) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setPipEnabled(effective)
        }
    }

    override fun setBackgroundAudioEnabled(enabled: Boolean) {
        _playbackToolsState.update { it.copy(backgroundAudioEnabled = enabled) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setBackgroundAudioEnabled(enabled)
        }
    }

    override fun setResumeFromLastPlayed(enabled: Boolean) {
        _playbackToolsState.update { it.copy(resumeFromLastPlayed = enabled) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setResumeFromLastPlayed(enabled)
        }
    }

    override fun setKeepScreenOn(enabled: Boolean) {
        _playbackToolsState.update { it.copy(keepScreenOn = enabled) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setKeepScreenOn(enabled)
        }
    }

    override fun selectAudioTrack(track: String) {
        val option = audioTrackMap[track]
        _playbackToolsState.update { it.copy(selectedAudioTrack = track) }
        if (option == null) return
        applicationScope.launch(dispatchers.main) {
            val controller = _player.value ?: return@launch
            controller.trackSelectionParameters = controller.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .setOverrideForType(TrackSelectionOverride(option.trackGroup, listOf(option.trackIndex)))
                .build()
        }
    }

    override fun selectSubtitleTrack(track: String) {
        embeddedCueDelayJob?.cancel()
        if (track == "Off") {
            usingExternalSubtitle = false
            _playbackToolsState.update { it.copy(selectedSubtitleTrack = "Off", activeSubtitleText = null) }
            applicationScope.launch(dispatchers.main) {
                val controller = _player.value ?: return@launch
                controller.trackSelectionParameters = controller.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            return
        }

        if (track == externalSubtitleLabel && externalSubtitleCues.isNotEmpty()) {
            usingExternalSubtitle = true
            _playbackToolsState.update { it.copy(selectedSubtitleTrack = track) }
            applicationScope.launch(dispatchers.main) {
                val controller = _player.value
                controller?.let {
                    it.trackSelectionParameters = it.trackSelectionParameters
                        .buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                }
                updateExternalSubtitleForPosition(_playbackState.value.positionMs)
            }
            return
        }

        val option = embeddedSubtitleTrackMap[track] ?: return
        usingExternalSubtitle = false
        _playbackToolsState.update { it.copy(selectedSubtitleTrack = track, activeSubtitleText = null) }
        applicationScope.launch(dispatchers.main) {
            val controller = _player.value ?: return@launch
            controller.trackSelectionParameters = controller.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(option.trackGroup, listOf(option.trackIndex)))
                .build()
        }
    }

    override fun loadExternalSubtitle(uriString: String, displayName: String?) {
        applicationScope.launch(dispatchers.io) {
            val rawText = runCatching {
                appContext.contentResolver.openInputStream(Uri.parse(uriString))?.use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8 * 1024)
                    var total = 0
                    while (total < MAX_SUBTITLE_BYTES) {
                        val read = stream.read(buf, 0, minOf(buf.size, MAX_SUBTITLE_BYTES - total))
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        total += read
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            }.getOrNull() ?: return@launch

            val parsed = ExternalSubtitleParser.parse(rawText)
            if (parsed.isEmpty()) return@launch

            val cleanName = displayName?.takeIf { it.isNotBlank() }?.take(32) ?: "Loaded Subtitle"
            val label = "External: $cleanName"
            externalSubtitleCues = parsed
            externalSubtitleLabel = label
            usingExternalSubtitle = true

            applicationScope.launch(dispatchers.main) {
                _playbackToolsState.update { current ->
                    val updatedList = (current.availableSubtitleTracks.filterNot { it.startsWith("External: ") }) + label
                    current.copy(
                        availableSubtitleTracks = updatedList,
                        selectedSubtitleTrack = label,
                        externalSubtitleName = cleanName,
                    )
                }
                _player.value?.let { controller ->
                    controller.trackSelectionParameters = controller.trackSelectionParameters
                        .buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                }
                updateExternalSubtitleForPosition(_playbackState.value.positionMs)
            }
        }
    }

    override fun clearExternalSubtitle() {
        externalSubtitleCues = emptyList()
        val removedLabel = externalSubtitleLabel
        externalSubtitleLabel = null
        usingExternalSubtitle = false
        _playbackToolsState.update { current ->
            val filtered = current.availableSubtitleTracks.filterNot { it == removedLabel }
            val nextSelected = if (current.selectedSubtitleTrack == removedLabel) "Off" else current.selectedSubtitleTrack
            current.copy(
                availableSubtitleTracks = filtered.ifEmpty { listOf("Off") },
                selectedSubtitleTrack = nextSelected,
                externalSubtitleName = null,
                activeSubtitleText = if (nextSelected == "Off") null else current.activeSubtitleText,
            )
        }
    }

    override fun setSubtitleDelaySec(delaySec: Float) {
        val clamped = delaySec.coerceIn(-1.5f, 1.5f)
        _playbackToolsState.update { it.copy(subtitleDelaySec = clamped) }
        updateExternalSubtitleForPosition(_playbackState.value.positionMs)
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setSubtitleDelaySec(clamped)
        }
    }

    override fun setSubtitleSize(size: SubtitleSizeOption) {
        _playbackToolsState.update { it.copy(subtitleSize = size) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setSubtitleSize(size)
        }
    }

    override fun setSubtitleColor(color: SubtitleColorOption) {
        _playbackToolsState.update { it.copy(subtitleColor = color) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setSubtitleColor(color)
        }
    }

    override fun setAllowDecoderFallback(enabled: Boolean) {
        _playbackToolsState.update { it.copy(allowDecoderFallback = enabled) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setAllowDecoderFallback(enabled)
        }
    }

    override fun reportActiveVideoDecoder(decoderName: String) {
        if (decoderName.isBlank()) return
        val isSoftware = decoderName.startsWith("c2.android.", ignoreCase = true) ||
            decoderName.startsWith("OMX.google.", ignoreCase = true)
        val formatted = if (isSoftware) "Software ($decoderName)" else "Hardware ($decoderName)"
        _playbackToolsState.update { it.copy(activeDecoderStatus = formatted) }
    }

    private fun resetPerVideoTransientTools() {
        embeddedCueDelayJob?.cancel()
        externalSubtitleCues = emptyList()
        externalSubtitleLabel = null
        usingExternalSubtitle = false
        val shouldResetSpeed = _playbackToolsState.value.resetSpeedPerVideo
        _playbackToolsState.update { current ->
            current.copy(
                playbackSpeed = if (shouldResetSpeed) 1.0f else current.playbackSpeed,
                externalSubtitleName = null,
                activeSubtitleText = null,
            )
        }
        if (shouldResetSpeed) {
            applicationScope.launch(dispatchers.io) {
                settingsDataStore.setPlaybackSpeed(1.0f)
            }
        }
    }

    private fun updateExternalSubtitleForPosition(positionMs: Long) {
        if (!usingExternalSubtitle || externalSubtitleCues.isEmpty()) return
        val text = ExternalSubtitleParser.findActiveText(
            cues = externalSubtitleCues,
            playbackPositionMs = positionMs,
            delaySec = _playbackToolsState.value.subtitleDelaySec,
        )
        if (_playbackToolsState.value.activeSubtitleText != text) {
            _playbackToolsState.update { it.copy(activeSubtitleText = text) }
        }
    }

    private fun disambiguateLabel(base: String, existing: Set<String>): String {
        if (base !in existing) return base
        var idx = 2
        while ("$base #$idx" in existing) idx++
        return "$base #$idx"
    }

    private fun applyPlayerParameters(player: Player) {
        val speed = _playbackToolsState.value.playbackSpeed
        player.playbackParameters = PlaybackParameters(speed)
        val pct = audioDspEngine.state.value.volumePercent
        player.volume = if (pct == 0 && !audioDspEngine.audioProcessor.isPcmPipelineActive) 0f else 1f
    }

    private fun stopAndClearVaultPlayback() {
        stopPositionTicker()
        activeVaultItem = null
        activeQueue = emptyList()
        _player.value?.run {
            stop()
            clearMediaItems()
        }
        _playbackProgress.value = PlaybackProgressState()
        _playbackState.update {
            ActivePlaybackState()
        }
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = applicationScope.launch(dispatchers.main) {
            while (isActive) {
                val controller = _player.value
                if (controller != null && controller.isPlaying) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val buffered = controller.bufferedPosition.coerceAtLeast(0L)
                    val currentState = _playbackState.value
                    val isLive = currentState.activeStream != null && controller.isCurrentMediaItemLive
                    val dur = if (isLive) {
                        0L
                    } else {
                        controller.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                            ?: _playbackProgress.value.durationMs.takeIf { it > 0L }
                            ?: currentState.durationMs
                    }

                    // Update ONLY the isolated progress flow on periodic ticks so PlayerScreen,
                    // NavHost, and Library screens never recompose on every timestamp tick.
                    val prevProgress = _playbackProgress.value
                    if (prevProgress.positionMs != pos || prevProgress.bufferedPositionMs != buffered || prevProgress.durationMs != dur) {
                        _playbackProgress.value = PlaybackProgressState(
                            positionMs = pos,
                            bufferedPositionMs = buffered,
                            durationMs = dur,
                        )
                    }

                    // Only touch ActivePlaybackState if structural live/duration state changed
                    if (currentState.isLiveStream != isLive || (dur > 0L && currentState.durationMs != dur)) {
                        _playbackState.update { state ->
                            state.copy(
                                durationMs = dur,
                                isLiveStream = isLive,
                                isSeekable = if (state.currentVideo != null) true else (!isLive && controller.isCurrentMediaItemSeekable),
                            )
                        }
                    }

                    updateExternalSubtitleForPosition(pos)
                    val now = System.currentTimeMillis()
                    if (now - lastPersistedAtWallMs >= PERIODIC_PERSIST_INTERVAL_MS) {
                        persistCurrentPositionNow()
                    }
                }
                val intervalMs = if (usingExternalSubtitle) {
                    POSITION_POLL_SUBTITLE_INTERVAL_MS
                } else {
                    POSITION_POLL_INTERVAL_MS
                }
                delay(intervalMs)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun toLocalMediaItem(video: VideoItem): MediaItem =
        MediaItem.Builder()
            .setMediaId(video.id)
            .setUri(Uri.parse(video.contentUri))
            .setMimeType(video.mimeType.takeIf { it.isNotBlank() && it != "video/*" })
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(video.title)
                    .setAlbumTitle(video.folderName)
                    .build(),
            )
            .build()

    companion object {
        private const val TAG = "VidGlassPlayback"
        private const val POSITION_POLL_INTERVAL_MS = 500L
        private const val POSITION_POLL_SUBTITLE_INTERVAL_MS = 250L
        private const val PERIODIC_PERSIST_INTERVAL_MS = 10_000L
        private const val MAX_BINDER_QUEUE_SIZE = 100
        private const val MAX_SUBTITLE_BYTES = 5 * 1024 * 1024
    }
}
