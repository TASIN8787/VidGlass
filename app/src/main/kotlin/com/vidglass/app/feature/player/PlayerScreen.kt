package com.vidglass.app.feature.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenLockRotation
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.rememberVidGlassHaptics
import com.vidglass.app.core.designsystem.vidGlassPressScale
import com.vidglass.app.core.designsystem.components.AmbientGlowPlacement
import com.vidglass.app.core.designsystem.components.GlassBackground
import com.vidglass.app.core.designsystem.components.GlassBadge
import com.vidglass.app.core.designsystem.components.GlassCard
import com.vidglass.app.core.designsystem.components.GlassSlider
import com.vidglass.app.core.designsystem.components.VidGlassAmberButton
import com.vidglass.app.core.designsystem.components.VidGlassIconButton
import com.vidglass.app.core.designsystem.components.VidGlassSecondaryButton
import com.vidglass.app.core.util.Formatters
import com.vidglass.app.domain.model.ActivePlaybackState
import com.vidglass.app.domain.model.AspectRatioMode
import com.vidglass.app.domain.model.AudioDspState
import com.vidglass.app.domain.model.PlaybackProgressState
import com.vidglass.app.domain.model.PlaybackToolsState
import com.vidglass.app.domain.model.VideoItem
import com.vidglass.app.MainActivity
import com.vidglass.app.feature.home.VideoThumbnailPlaceholder
import com.vidglass.app.playback.PictureInPictureHelper
import com.vidglass.app.playback.audio.AudioDspMath
import com.vidglass.app.playback.scrub.ScrubPreviewUiState
import com.vidglass.app.playback.scrub.ScrubQuantizer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private tailrec fun Context.findPlayerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findPlayerActivity()
    else -> null
}

@Composable
fun PlayerScreen(
    player: Player?,
    playbackState: ActivePlaybackState,
    playbackProgressFlow: StateFlow<PlaybackProgressState>,
    scrubPreviewState: ScrubPreviewUiState,
    audioDspState: AudioDspState,
    playbackToolsState: PlaybackToolsState,
    upNextVideo: VideoItem?,
    onBack: () -> Unit,
    onOpenVolumeAmplifier: () -> Unit,
    onOpenPlaybackTools: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onScrubPositionChanged: (Long) -> Unit,
    onScrubFinished: (Long) -> Unit,
    onScrubCancelled: () -> Unit,
    onSkipBack10s: () -> Unit,
    onSkipForward10s: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRetryPlayback: () -> Unit,
    onPlayerExited: () -> Unit,
    onSetFullscreen: (Boolean) -> Unit,
    onVolumePercentChange: (Int) -> Unit,
    onCycleAspectRatio: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleControlsLock: () -> Unit,
    onToggleOrientationLock: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSelectUpNext: () -> Unit,
    modifier: Modifier = Modifier,
    gestureControlsEnabled: Boolean = true,
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {},
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val context = LocalContext.current
    val activity = remember(context) { context.findPlayerActivity() }
    val configuration = LocalConfiguration.current
    val isDeviceLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isImmersiveLayout = isDeviceLandscape || playbackState.isFullscreen

    var controlsVisible by remember { mutableStateOf(true) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableFloatStateOf(playbackProgressFlow.value.positionMs.toFloat()) }
    var pendingSeekTargetMs by remember { mutableStateOf<Long?>(null) }
    var hadVaultSession by remember { mutableStateOf(playbackState.isVaultPlayback) }
    var gestureHudMessage by remember { mutableStateOf<String?>(null) }

    val latestVolumePercent by rememberUpdatedState(audioDspState.volumePercent)
    val latestMaxVolumePercent by rememberUpdatedState(audioDspState.maxAllowedPercent)
    val latestOnVolumeChange by rememberUpdatedState(onVolumePercentChange)
    val latestOnSkipBack by rememberUpdatedState(onSkipBack10s)
    val latestOnSkipForward by rememberUpdatedState(onSkipForward10s)
    val latestHaptics by rememberUpdatedState(haptics)

    LaunchedEffect(gestureHudMessage) {
        if (gestureHudMessage != null) {
            delay(850L)
            gestureHudMessage = null
        }
    }

    // Cancel scrubbing cleanly if media changes or controls lock while dragging
    LaunchedEffect(playbackState.currentVideo?.id, playbackState.activeStream?.id, playbackState.isControlsLocked) {
        if (isScrubbing) {
            isScrubbing = false
            pendingSeekTargetMs = null
            onScrubCancelled()
        }
    }

    // Latch pending commit-on-release position briefly until ExoPlayer confirms the seek
    LaunchedEffect(pendingSeekTargetMs) {
        val target = pendingSeekTargetMs ?: return@LaunchedEffect
        delay(650L)
        if (pendingSeekTargetMs == target) {
            pendingSeekTargetMs = null
        }
    }

    LaunchedEffect(playbackState.positionMs, pendingSeekTargetMs) {
        val target = pendingSeekTargetMs
        if (target != null && abs(playbackState.positionMs - target) <= 1_200L) {
            pendingSeekTargetMs = null
        }
    }

    // If a Private Vault video was stopped because the Vault locked, exit Player back to Lock screen
    LaunchedEffect(playbackState.isVaultPlayback, playbackState.hasActiveSession) {
        if (playbackState.isVaultPlayback) {
            hadVaultSession = true
        } else if (hadVaultSession && !playbackState.hasActiveSession) {
            hadVaultSession = false
            onBack()
        }
    }

    // Back in fullscreen returns to portrait player cleanly before popping back stack
    BackHandler(enabled = playbackState.isFullscreen) {
        onSetFullscreen(false)
    }

    // Keep screen awake strictly while playing on PlayerScreen (when user setting allows)
    DisposableEffect(activity, playbackState.isPlaying, playbackToolsState.keepScreenOn) {
        val window = activity?.window
        if (playbackState.isPlaying && playbackToolsState.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Immersive system bars strictly scoped to fullscreen/landscape playback
    DisposableEffect(activity, isImmersiveLayout) {
        val window = activity?.window
        if (window != null) {
            val insetsController = WindowInsetsControllerCompat(window, window.decorView)
            if (isImmersiveLayout) {
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            activity?.window?.let { win ->
                WindowInsetsControllerCompat(win, win.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Orientation lock & fullscreen rotation strictly scoped to PlayerScreen.
    // Vertical/portrait videos stay in portrait fullscreen instead of rotating sideways.
    val effectiveVideoWidth = playbackState.videoWidth.takeIf { it > 0 }
        ?: playbackState.currentVideo?.width
        ?: 0
    val effectiveVideoHeight = playbackState.videoHeight.takeIf { it > 0 }
        ?: playbackState.currentVideo?.height
        ?: 0
    val isPortraitVideo = com.vidglass.app.playback.PlaybackResumePolicy.isPortraitVideo(
        videoWidth = effectiveVideoWidth,
        videoHeight = effectiveVideoHeight,
    )

    DisposableEffect(
        activity,
        playbackState.isOrientationLocked,
        playbackState.isFullscreen,
        isPortraitVideo,
    ) {
        if (activity != null) {
            activity.requestedOrientation =
                com.vidglass.app.playback.PlaybackResumePolicy.resolveRequestedOrientation(
                    isOrientationLocked = playbackState.isOrientationLocked,
                    isFullscreen = playbackState.isFullscreen,
                    videoWidth = effectiveVideoWidth,
                    videoHeight = effectiveVideoHeight,
                )
        }
        onDispose { }
    }

    // Configure Android Picture-in-Picture auto-enter strictly while playing non-vault media on PlayerScreen
    val canEnterPip = playbackToolsState.pipSupported &&
        playbackToolsState.pipEnabled &&
        !playbackState.isVaultPlayback &&
        playbackState.playbackError == null
    val pipW = playbackState.videoWidth.takeIf { it > 0 } ?: playbackState.currentVideo?.width ?: 16
    val pipH = playbackState.videoHeight.takeIf { it > 0 } ?: playbackState.currentVideo?.height ?: 9

    LaunchedEffect(activity, canEnterPip, playbackState.isPlaying, pipW, pipH) {
        val autoEnter = canEnterPip && playbackState.isPlaying
        (activity as? MainActivity)?.let { host ->
            host.autoEnterPipOnUserLeave = autoEnter
            host.pipAspectWidth = pipW
            host.pipAspectHeight = pipH
        }
        PictureInPictureHelper.updateAutoEnter(
            activity = activity,
            autoEnterEnabled = autoEnter,
            videoWidth = pipW,
            videoHeight = pipH,
        )
    }

    // Guaranteed cleanup when leaving PlayerScreen: release scrub extractor, disable PiP auto-enter, restore bars
    DisposableEffect(activity) {
        onDispose {
            onPlayerExited()
            onSetFullscreen(false)
            (activity as? MainActivity)?.autoEnterPipOnUserLeave = false
            PictureInPictureHelper.updateAutoEnter(
                activity = activity,
                autoEnterEnabled = false,
                videoWidth = 16,
                videoHeight = 9,
            )
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { win ->
                win.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val attrs = win.attributes
                if (attrs.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    win.attributes = attrs
                }
                WindowInsetsControllerCompat(win, win.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Auto-fade controls during active playback when not scrubbing, buffering, errored, or locked
    LaunchedEffect(
        controlsVisible,
        playbackState.isPlaying,
        isScrubbing,
        playbackState.isControlsLocked,
        playbackState.playbackError,
    ) {
        if (controlsVisible &&
            playbackState.isPlaying &&
            !isScrubbing &&
            !playbackState.isControlsLocked &&
            playbackState.playbackError == null
        ) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    val title = playbackState.activeTitle ?: "No Video Selected"
    val resWidth = playbackState.videoWidth.takeIf { it > 0 } ?: playbackState.currentVideo?.width ?: 0
    val resHeight = playbackState.videoHeight.takeIf { it > 0 } ?: playbackState.currentVideo?.height ?: 0
    val resBadge = when {
        playbackState.isVaultPlayback -> "VAULT"
        playbackState.isLiveStream -> "LIVE"
        resWidth > 0 && resHeight > 0 -> Formatters.resolutionBadge(resWidth, resHeight)
        playbackState.activeStream != null -> playbackState.activeStream.protocol.badge
        else -> "MEDIA3"
    }

    if (isInPipMode) {
        // Pure clean video surface + subtitles while floating in Android Picture-in-Picture
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            PlayerVideoViewport(
                player = player,
                aspectRatioMode = playbackToolsState.aspectRatio,
                isBuffering = playbackState.isBuffering,
                playbackError = playbackState.playbackError,
                subtitleText = playbackToolsState.activeSubtitleText,
                subtitleSize = playbackToolsState.subtitleSize,
                subtitleColor = playbackToolsState.subtitleColor,
                gestureHudMessage = null,
                isLandscape = true,
                onRetry = onRetryPlayback,
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    val viewportGesturesModifier = Modifier
        .pointerInput(
            gestureControlsEnabled,
            playbackState.isControlsLocked,
            playbackState.isSeekable,
            playbackState.isLiveStream,
            playbackState.playbackError,
        ) {
            val activeGestures = gestureControlsEnabled &&
                !playbackState.isControlsLocked &&
                playbackState.playbackError == null
            detectTapGestures(
                onTap = {
                    if (playbackState.isControlsLocked) {
                        latestHaptics.reject()
                    }
                    controlsVisible = !controlsVisible
                },
                onDoubleTap = if (activeGestures && playbackState.isSeekable && !playbackState.isLiveStream) {
                    { offset ->
                        latestHaptics.doubleSkip()
                        if (offset.x < size.width / 2f) {
                            latestOnSkipBack()
                            gestureHudMessage = "-10s"
                        } else {
                            latestOnSkipForward()
                            gestureHudMessage = "+10s"
                        }
                    }
                } else {
                    null
                },
            )
        }
        .pointerInput(
            gestureControlsEnabled,
            playbackState.isControlsLocked,
            playbackState.playbackError,
            activity,
        ) {
            if (!gestureControlsEnabled || playbackState.isControlsLocked || playbackState.playbackError != null) {
                return@pointerInput
            }
            var dragIsLeftSide = true
            var dragStartBrightness = 0.5f
            var dragStartVolume = 100f
            var cumulativeDy = 0f
            var lastBrightnessStep = -1
            var lastVolumeValue = -1

            detectVerticalDragGestures(
                onDragStart = { startOffset ->
                    dragIsLeftSide = startOffset.x < size.width / 2f
                    cumulativeDy = 0f
                    val currentWinBright = activity?.window?.attributes?.screenBrightness
                    dragStartBrightness = if (currentWinBright != null && currentWinBright in 0.05f..1f) {
                        currentWinBright
                    } else {
                        0.5f
                    }
                    dragStartVolume = latestVolumePercent.toFloat()
                    lastBrightnessStep = (dragStartBrightness * 20f).roundToInt()
                    lastVolumeValue = latestVolumePercent
                    latestHaptics.gestureStart()
                },
                onDragEnd = {
                    latestHaptics.gestureEnd()
                },
                onVerticalDrag = { change, dragAmount ->
                    change.consume()
                    cumulativeDy += dragAmount
                    val heightPx = size.height.coerceAtLeast(1).toFloat()
                    val deltaFraction = -cumulativeDy / heightPx
                    if (dragIsLeftSide) {
                        val nextBrightness = (dragStartBrightness + deltaFraction).coerceIn(0.05f, 1.0f)
                        activity?.window?.let { win ->
                            val lp = win.attributes
                            lp.screenBrightness = nextBrightness
                            win.attributes = lp
                        }
                        val pct = (nextBrightness * 100f).roundToInt()
                        val step = pct / 5
                        if (step != lastBrightnessStep) {
                            lastBrightnessStep = step
                            latestHaptics.tick()
                        }
                        gestureHudMessage = "Brightness $pct%"
                    } else {
                        val maxPct = latestMaxVolumePercent.toFloat()
                        val nextVol = (dragStartVolume + deltaFraction * maxPct)
                            .roundToInt()
                            .coerceIn(0, latestMaxVolumePercent)
                        if (nextVol != lastVolumeValue) {
                            val hitDetent = (nextVol == 0 || nextVol == 100 || nextVol == 200 || nextVol == 300 || nextVol == 400) ||
                                (lastVolumeValue < 100 && nextVol > 100) || (lastVolumeValue > 100 && nextVol < 100)
                            if (hitDetent) {
                                latestHaptics.detent()
                            } else if (nextVol / 10 != lastVolumeValue / 10) {
                                latestHaptics.tick()
                            }
                            lastVolumeValue = nextVol
                        }
                        latestOnVolumeChange(nextVol)
                        gestureHudMessage = "Volume $nextVol%"
                    }
                },
            )
        }

    GlassBackground(
        glowPlacement = AmbientGlowPlacement.Subtle,
        modifier = modifier,
    ) {
        if (isImmersiveLayout) {
            // Fullscreen / Landscape Immersive Player Layout
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .then(viewportGesturesModifier),
            ) {
                PlayerVideoViewport(
                    player = player,
                    aspectRatioMode = playbackToolsState.aspectRatio,
                    isBuffering = playbackState.isBuffering,
                    playbackError = playbackState.playbackError,
                    subtitleText = playbackToolsState.activeSubtitleText,
                    subtitleSize = playbackToolsState.subtitleSize,
                    subtitleColor = playbackToolsState.subtitleColor,
                    gestureHudMessage = gestureHudMessage,
                    isLandscape = isDeviceLandscape,
                    onRetry = onRetryPlayback,
                    onBack = onBack,
                    modifier = Modifier.fillMaxSize(),
                )

                AnimatedVisibility(
                    visible = controlsVisible && playbackState.playbackError == null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f))
                            .safeDrawingPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        if (playbackState.isControlsLocked) {
                            LockedControlsBanner(
                                onUnlock = onToggleControlsLock,
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        } else {
                            PlayerTopBar(
                                title = title,
                                badge = resBadge,
                                isOrientationLocked = playbackState.isOrientationLocked,
                                isFullscreen = true,
                                showPipButton = canEnterPip,
                                onEnterPip = onEnterPip,
                                onBack = {
                                    if (playbackState.isFullscreen) {
                                        onSetFullscreen(false)
                                    } else {
                                        onBack()
                                    }
                                },
                                onToggleOrientationLock = onToggleOrientationLock,
                                onToggleFullscreen = onToggleFullscreen,
                                onToggleLock = onToggleControlsLock,
                                onOpenSettings = onOpenPlaybackTools,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )

                            PlayerTransportCluster(
                                isPlaying = playbackState.isPlaying,
                                onPrevious = onPrevious,
                                onSkipBack = onSkipBack10s,
                                onPlayPause = onTogglePlayPause,
                                onSkipForward = onSkipForward10s,
                                onNext = onNext,
                                modifier = Modifier.align(Alignment.Center),
                            )

                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SeekTimelineWithPreview(
                                    playbackProgressFlow = playbackProgressFlow,
                                    fallbackDurationMs = playbackState.durationMs,
                                    isSeekable = playbackState.isSeekable,
                                    isLiveStream = playbackState.isLiveStream,
                                    isScrubbing = isScrubbing,
                                    scrubPositionMs = scrubPositionMs.toLong(),
                                    pendingSeekTargetMs = pendingSeekTargetMs,
                                    scrubPreviewState = scrubPreviewState,
                                    isLandscape = isDeviceLandscape,
                                    isPortraitVideo = isPortraitVideo,
                                    onScrubChange = { pos ->
                                        isScrubbing = true
                                        scrubPositionMs = pos
                                        onScrubPositionChanged(pos.toLong())
                                    },
                                    onScrubFinished = {
                                        val commitPos = scrubPositionMs.toLong()
                                        pendingSeekTargetMs = commitPos
                                        isScrubbing = false
                                        onScrubFinished(commitPos)
                                    },
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    QuickMetaChipsRow(
                                        audioTrack = playbackToolsState.selectedAudioTrack,
                                        subtitleTrack = playbackToolsState.selectedSubtitleTrack,
                                        speed = playbackToolsState.playbackSpeed,
                                        aspectRatio = playbackToolsState.aspectRatio,
                                        onOpenTools = onOpenPlaybackTools,
                                        onCycleSpeed = onCycleSpeed,
                                        onCycleAspect = onCycleAspectRatio,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    GlassBadge(
                                        text = "Vol ${audioDspState.volumePercent}%",
                                        highlighted = audioDspState.isBoostActive,
                                        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenVolumeAmplifier),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Portrait Video Player Layout matching Screen 03 Reference
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PlayerTopBar(
                    title = title,
                    badge = resBadge,
                    isOrientationLocked = playbackState.isOrientationLocked,
                    isFullscreen = false,
                    showPipButton = canEnterPip,
                    onEnterPip = onEnterPip,
                    onBack = onBack,
                    onToggleOrientationLock = onToggleOrientationLock,
                    onToggleFullscreen = onToggleFullscreen,
                    onToggleLock = onToggleControlsLock,
                    onOpenSettings = onOpenPlaybackTools,
                )

                // Real Media3 Video Surface Container
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9.5f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                        .then(viewportGesturesModifier),
                ) {
                    PlayerVideoViewport(
                        player = player,
                        aspectRatioMode = playbackToolsState.aspectRatio,
                        isBuffering = playbackState.isBuffering,
                        playbackError = playbackState.playbackError,
                        subtitleText = playbackToolsState.activeSubtitleText,
                        subtitleSize = playbackToolsState.subtitleSize,
                        subtitleColor = playbackToolsState.subtitleColor,
                        gestureHudMessage = gestureHudMessage,
                        isLandscape = false,
                        onRetry = onRetryPlayback,
                        onBack = onBack,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (playbackState.isControlsLocked) {
                        LockedControlsBanner(
                            onUnlock = onToggleControlsLock,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(12.dp),
                        )
                    } else if (controlsVisible && playbackState.playbackError == null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp),
                        ) {
                            VidGlassIconButton(
                                icon = Icons.Rounded.Lock,
                                contentDescription = "Lock controls",
                                onClick = onToggleControlsLock,
                                size = 38.dp,
                                iconSize = 18.dp,
                            )
                            VidGlassIconButton(
                                icon = Icons.Rounded.Fullscreen,
                                contentDescription = "Enter full screen",
                                onClick = onToggleFullscreen,
                                size = 38.dp,
                                iconSize = 18.dp,
                            )
                        }
                        GlassBadge(
                            text = when {
                                playbackState.isVaultPlayback -> "Vault \u2022 AES-256-GCM"
                                playbackState.isBuffering -> "Buffering..."
                                playbackState.isPlaying -> "Playing \u2022 ${playbackToolsState.aspectRatio.label}"
                                else -> "Paused"
                            },
                            highlighted = playbackState.isVaultPlayback,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp),
                        )
                    }
                }

                if (!playbackState.isControlsLocked) {
                    SeekTimelineWithPreview(
                        playbackProgressFlow = playbackProgressFlow,
                        fallbackDurationMs = playbackState.durationMs,
                        isSeekable = playbackState.isSeekable,
                        isLiveStream = playbackState.isLiveStream,
                        isScrubbing = isScrubbing,
                        scrubPositionMs = scrubPositionMs.toLong(),
                        pendingSeekTargetMs = pendingSeekTargetMs,
                        scrubPreviewState = scrubPreviewState,
                        isLandscape = false,
                        isPortraitVideo = isPortraitVideo,
                        onScrubChange = { pos ->
                            isScrubbing = true
                            scrubPositionMs = pos
                            onScrubPositionChanged(pos.toLong())
                        },
                        onScrubFinished = {
                            val commitPos = scrubPositionMs.toLong()
                            pendingSeekTargetMs = commitPos
                            isScrubbing = false
                            onScrubFinished(commitPos)
                        },
                    )

                    // Main Glass Transport + Quick Metadata Card
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        strongSurface = true,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                    ) {
                        PlayerTransportCluster(
                            isPlaying = playbackState.isPlaying,
                            onPrevious = onPrevious,
                            onSkipBack = onSkipBack10s,
                            onPlayPause = onTogglePlayPause,
                            onSkipForward = onSkipForward10s,
                            onNext = onNext,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        QuickMetaChipsRow(
                            audioTrack = playbackToolsState.selectedAudioTrack,
                            subtitleTrack = playbackToolsState.selectedSubtitleTrack,
                            speed = playbackToolsState.playbackSpeed,
                            aspectRatio = playbackToolsState.aspectRatio,
                            onOpenTools = onOpenPlaybackTools,
                            onCycleSpeed = onCycleSpeed,
                            onCycleAspect = onCycleAspectRatio,
                        )
                    }

                    // Synchronized Inline Volume Booster Card (0-400%)
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        warmHighlight = audioDspState.isBoostActive,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        onClick = onOpenVolumeAmplifier,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = null,
                                    tint = if (audioDspState.isBoostActive) colors.accentAmberBright else colors.textPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = if (audioDspState.volumePercent == 0) {
                                        "Volume: Muted (0%)"
                                    } else {
                                        "Volume: ${audioDspState.volumePercent}%"
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.textPrimary,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                GlassBadge(
                                    text = if (audioDspState.isBoostActive) {
                                        "Boost ${AudioDspMath.formatGainDb(audioDspState.volumePercent)}"
                                    } else {
                                        "Amplifier"
                                    },
                                    highlighted = audioDspState.isBoostActive,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "Open Volume Amplifier",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        GlassSlider(
                            value = audioDspState.volumePercent.toFloat(),
                            onValueChange = { onVolumePercentChange(it.roundToInt()) },
                            valueRange = 0f..audioDspState.maxAllowedPercent.toFloat(),
                            activeColor = if (audioDspState.volumePercent > 200) Color(0xFFFF6B35) else colors.accentAmber,
                            hapticStep = 10f,
                            detentValues = listOf(0f, 100f, 200f, 300f, 400f),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // Up Next Card
                    if (upNextVideo != null) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = VidGlassTheme.radii.md,
                            contentPadding = PaddingValues(10.dp),
                            onClick = onSelectUpNext,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                VideoThumbnailPlaceholder(
                                    seed = upNextVideo.accentSeed,
                                    resolutionBadge = Formatters.resolutionBadge(upNextVideo.width, upNextVideo.height),
                                    progressFraction = 0f,
                                    contentUri = upNextVideo.contentUri,
                                    cacheKey = upNextVideo.thumbnailCacheKey,
                                    modifier = Modifier.size(width = 68.dp, height = 44.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Up Next",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textTertiary,
                                    )
                                    Text(
                                        text = upNextVideo.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Play Up Next",
                                    tint = colors.textSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerTopBar(
    title: String,
    badge: String,
    isOrientationLocked: Boolean,
    isFullscreen: Boolean,
    showPipButton: Boolean,
    onEnterPip: () -> Unit,
    onBack: () -> Unit,
    onToggleOrientationLock: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleLock: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VidGlassIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            size = 44.dp,
            iconSize = 20.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            GlassBadge(text = badge, highlighted = badge == "4K" || badge == "VAULT" || badge == "LIVE")
        }
        if (showPipButton) {
            VidGlassIconButton(
                icon = Icons.Rounded.PictureInPictureAlt,
                contentDescription = "Enter Picture-in-Picture",
                onClick = onEnterPip,
                size = 42.dp,
                iconSize = 18.dp,
            )
        }
        VidGlassIconButton(
            icon = if (isOrientationLocked) Icons.Rounded.ScreenLockRotation else Icons.Rounded.ScreenRotation,
            contentDescription = if (isOrientationLocked) "Unlock orientation" else "Lock orientation",
            onClick = onToggleOrientationLock,
            highlighted = isOrientationLocked,
            size = 42.dp,
            iconSize = 18.dp,
        )
        if (isFullscreen) {
            VidGlassIconButton(
                icon = Icons.Rounded.Lock,
                contentDescription = "Lock controls",
                onClick = onToggleLock,
                size = 42.dp,
                iconSize = 18.dp,
            )
            VidGlassIconButton(
                icon = Icons.Rounded.FullscreenExit,
                contentDescription = "Exit full screen",
                onClick = onToggleFullscreen,
                size = 42.dp,
                iconSize = 18.dp,
            )
        }
        VidGlassIconButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "Playback tools",
            onClick = onOpenSettings,
            size = 42.dp,
            iconSize = 18.dp,
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerVideoViewport(
    player: Player?,
    aspectRatioMode: AspectRatioMode,
    isBuffering: Boolean,
    playbackError: String?,
    subtitleText: String?,
    subtitleSize: com.vidglass.app.domain.model.SubtitleSizeOption,
    subtitleColor: com.vidglass.app.domain.model.SubtitleColorOption,
    gestureHudMessage: String?,
    isLandscape: Boolean,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val forcedRatio: Float? = when (aspectRatioMode) {
        AspectRatioMode.Fit, AspectRatioMode.Fill -> null
        AspectRatioMode.Ratio16x9 -> 16f / 9f
        AspectRatioMode.Ratio4x3 -> 4f / 3f
        AspectRatioMode.Ratio21x9 -> 21f / 9f
    }
    // Never stretch faces: use ContentScale.Crop inside aspect-framed modes instead of FillBounds.
    val contentScale = when (aspectRatioMode) {
        AspectRatioMode.Fit -> ContentScale.Fit
        AspectRatioMode.Fill,
        AspectRatioMode.Ratio16x9,
        AspectRatioMode.Ratio4x3,
        AspectRatioMode.Ratio21x9,
        -> ContentScale.Crop
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(Color.Black),
    ) {
        val frameModifier = when {
            forcedRatio == null -> Modifier.fillMaxSize()
            isLandscape -> Modifier
                .fillMaxHeight()
                .aspectRatio(forcedRatio, matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(0.dp))
            else -> Modifier
                .fillMaxWidth()
                .aspectRatio(forcedRatio)
                .clip(RoundedCornerShape(0.dp))
        }

        if (player != null) {
            ContentFrame(
                player = player,
                modifier = frameModifier,
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                contentScale = contentScale,
                keepContentOnReset = false,
            )
        }

        if (!subtitleText.isNullOrBlank() && playbackError == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = if (isLandscape) 26.dp else 14.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                val baseFont = if (isLandscape) 16f else 13.5f
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = androidx.compose.ui.unit.TextUnit(
                            baseFont * subtitleSize.scaleFactor,
                            androidx.compose.ui.unit.TextUnitType.Sp,
                        ),
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color(subtitleColor.argb),
                    textAlign = TextAlign.Center,
                )
            }
        }

        AnimatedVisibility(
            visible = !gestureHudMessage.isNullOrBlank() && playbackError == null,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.90f, animationSpec = tween(140)),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.92f, animationSpec = tween(180)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val hudText = gestureHudMessage.orEmpty()
            val hudIcon = when {
                hudText.startsWith("Brightness") -> Icons.Rounded.Brightness6
                hudText.startsWith("Volume") -> Icons.AutoMirrored.Rounded.VolumeUp
                hudText.startsWith("-10") -> Icons.Rounded.Replay10
                hudText.startsWith("+10") -> Icons.Rounded.Forward10
                else -> null
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xE6121318))
                    .border(1.dp, colors.borderWarm, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                if (hudIcon != null) {
                    Icon(
                        imageVector = hudIcon,
                        contentDescription = null,
                        tint = colors.accentAmberBright,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = hudText,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.accentAmberBright,
                )
            }
        }

        if (isBuffering && playbackError == null) {
            CircularProgressIndicator(
                color = colors.accentAmberBright,
                strokeWidth = 3.dp,
                modifier = Modifier.size(36.dp),
            )
        }

        if (playbackError != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.82f))
                    .padding(16.dp),
            ) {
                Spacer(modifier = Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = colors.boostDanger,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = "Unable to Play Video",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                )
                Text(
                    text = playbackError,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VidGlassAmberButton(
                        text = "Retry",
                        leadingIcon = Icons.Rounded.Refresh,
                        onClick = onRetry,
                    )
                    VidGlassSecondaryButton(
                        text = "Back",
                        onClick = onBack,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SeekTimelineWithPreview(
    playbackProgressFlow: StateFlow<PlaybackProgressState>,
    fallbackDurationMs: Long,
    isSeekable: Boolean,
    isLiveStream: Boolean,
    isScrubbing: Boolean,
    scrubPositionMs: Long,
    pendingSeekTargetMs: Long?,
    scrubPreviewState: ScrubPreviewUiState,
    isLandscape: Boolean,
    isPortraitVideo: Boolean,
    onScrubChange: (Float) -> Unit,
    onScrubFinished: () -> Unit,
) {
    // Collect high-frequency progress ticks strictly inside this seekbar subtree so PlayerScreen
    // and VideoViewport do NOT recompose on every timestamp tick.
    val progressState by playbackProgressFlow.collectAsStateWithLifecycle()
    val durationMs = progressState.durationMs.takeIf { it > 0L } ?: fallbackDurationMs.coerceAtLeast(1L)
    val actualPlaybackPositionMs = progressState.positionMs
    val positionMs = when {
        isScrubbing -> scrubPositionMs
        pendingSeekTargetMs != null -> pendingSeekTargetMs
        else -> actualPlaybackPositionMs
    }

    val colors = VidGlassTheme.colors
    val density = LocalDensity.current
    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val bufferedFraction = if (!isLiveStream && progressState.bufferedPositionMs > 0L) {
        (progressState.bufferedPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }
    val scrubTickStepMs = (safeDuration / 40f).coerceIn(1_000f, 15_000f)
    val showPreview = isScrubbing && isSeekable
    val isTimeOnly = scrubPreviewState.isTimeOnlyFallback
    val previewBmp = scrubPreviewState.previewBitmap?.takeUnless { it.isRecycled }
    val showVerticalCard = isPortraitVideo || (previewBmp != null && previewBmp.height > previewBmp.width)
    val cardWidth = when {
        isTimeOnly -> 124.dp
        showVerticalCard && isLandscape -> 88.dp
        showVerticalCard -> 98.dp
        isLandscape -> 172.dp
        else -> 156.dp
    }
    val cardHeight = when {
        isTimeOnly -> 42.dp
        showVerticalCard && isLandscape -> 134.dp
        showVerticalCard -> 154.dp
        isLandscape -> 114.dp
        else -> 104.dp
    }

    var trackWidthPx by remember { mutableFloatStateOf(0f) }

    val deltaSec = ((positionMs - actualPlaybackPositionMs) / 1000L)
    val deltaLabel = when {
        deltaSec > 0L -> "+${Formatters.formatDuration(deltaSec * 1000L)}"
        deltaSec < 0L -> "-${Formatters.formatDuration(abs(deltaSec) * 1000L)}"
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { size -> trackWidthPx = size.width.toFloat() },
    ) {
        if (showPreview && trackWidthPx > 0f) {
            val cardWidthPx = with(density) { cardWidth.toPx() }
            val cardHeightPx = with(density) { cardHeight.toPx() }
            val edgeMarginPx = with(density) { 4.dp.toPx() }
            val verticalGapPx = with(density) { 10.dp.toPx() }
            val offsetX = ScrubQuantizer.computeFloatingCardOffsetPx(
                fraction = fraction,
                trackWidthPx = trackWidthPx,
                cardWidthPx = cardWidthPx,
                edgeMarginPx = edgeMarginPx,
            )
            val offsetY = -(cardHeightPx + verticalGapPx).roundToInt()

            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(offsetX, offsetY),
                properties = PopupProperties(
                    focusable = false,
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                    clippingEnabled = false,
                ),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = cardWidth, height = cardHeight)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xF214151A))
                        .border(1.2.dp, colors.borderWarm, RoundedCornerShape(12.dp))
                        .padding(if (isTimeOnly) 6.dp else 5.dp),
                ) {
                    if (isTimeOnly) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = Formatters.formatDuration(positionMs),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.accentAmberBright,
                            )
                            if (deltaLabel != null) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = deltaLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0E1015)),
                            ) {
                                val imageBitmap = remember(previewBmp) {
                                    previewBmp?.takeUnless { it.isRecycled }?.let { bmp ->
                                        runCatching { bmp.asImageBitmap() }.getOrNull()
                                    }
                                }
                                if (imageBitmap != null) {
                                    Image(
                                        bitmap = imageBitmap,
                                        contentDescription = "Scrub frame preview",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else if (scrubPreviewState.isFrameLoading) {
                                    CircularProgressIndicator(
                                        color = colors.accentAmberBright,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = Formatters.formatDuration(positionMs),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.accentAmberBright,
                                )
                                if (deltaLabel != null) {
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = deltaLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = when {
                        isLiveStream -> "LIVE"
                        isSeekable -> Formatters.formatDuration(positionMs)
                        else -> "STREAM"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isLiveStream) colors.boostDanger else colors.textPrimary,
                )
                Text(
                    text = when {
                        isLiveStream -> "Live Edge"
                        isSeekable -> Formatters.formatDuration(durationMs)
                        else -> "Unseekable"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
            }
            GlassSlider(
                value = if (isLiveStream) safeDuration.toFloat() else positionMs.toFloat(),
                onValueChange = onScrubChange,
                onValueChangeFinished = onScrubFinished,
                valueRange = 0f..safeDuration.toFloat(),
                enabled = isSeekable && !isLiveStream,
                bufferedFraction = bufferedFraction,
                hapticStep = scrubTickStepMs,
                confirmOnRelease = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PlayerTransportCluster(
    isPlaying: Boolean,
    onPrevious: () -> Unit,
    onSkipBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipForward: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VidGlassIconButton(
            icon = Icons.Rounded.SkipPrevious,
            contentDescription = "Previous video",
            onClick = onPrevious,
            size = 46.dp,
            iconSize = 24.dp,
        )
        VidGlassIconButton(
            icon = Icons.Rounded.Replay10,
            contentDescription = "Rewind 10 seconds",
            onClick = onSkipBack,
            size = 48.dp,
            iconSize = 24.dp,
        )
        VidGlassIconButton(
            icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            onClick = onPlayPause,
            highlighted = true,
            size = 64.dp,
            iconSize = 34.dp,
        )
        VidGlassIconButton(
            icon = Icons.Rounded.Forward10,
            contentDescription = "Forward 10 seconds",
            onClick = onSkipForward,
            size = 48.dp,
            iconSize = 24.dp,
        )
        VidGlassIconButton(
            icon = Icons.Rounded.SkipNext,
            contentDescription = "Next video",
            onClick = onNext,
            size = 46.dp,
            iconSize = 24.dp,
        )
    }
}

@Composable
private fun QuickMetaChipsRow(
    audioTrack: String,
    subtitleTrack: String,
    speed: Float,
    aspectRatio: AspectRatioMode,
    onOpenTools: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleAspect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickMetaTile(
            label = "Audio",
            value = audioTrack.substringBefore(" "),
            onClick = onOpenTools,
            modifier = Modifier.weight(1f),
        )
        QuickMetaTile(
            label = "Subs",
            value = subtitleTrack,
            onClick = onOpenTools,
            modifier = Modifier.weight(1f),
        )
        QuickMetaTile(
            label = "Speed",
            value = if (kotlin.math.abs(speed - 1.25f) < 0.02f) "1.25x" else String.format(Locale.US, "%.1fx", speed),
            onClick = onCycleSpeed,
            modifier = Modifier.weight(1f),
        )
        QuickMetaTile(
            label = "Aspect",
            value = aspectRatio.label,
            onClick = onCycleAspect,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickMetaTile(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val shape = remember { RoundedCornerShape(12.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .vidGlassPressScale(interactionSource, pressedScale = 0.94f)
            .clip(shape)
            .background(colors.surfaceGlass)
            .border(1.dp, colors.borderSubtle, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
            ) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textTertiary,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LockedControlsBanner(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val pillShape = remember { RoundedCornerShape(999.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .vidGlassPressScale(interactionSource, pressedScale = 0.95f)
            .clip(pillShape)
            .background(colors.surfaceGlassStrong)
            .border(1.dp, colors.borderWarm, pillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
            ) {
                haptics.confirm()
                onUnlock()
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.LockOpen,
            contentDescription = null,
            tint = colors.accentAmberBright,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = "Controls Locked \u2022 Tap to Unlock",
            style = MaterialTheme.typography.labelMedium,
            color = colors.textPrimary,
        )
    }
}
