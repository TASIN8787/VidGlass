package com.vidglass.app.core.navigation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.paging.compose.collectAsLazyPagingItems
import com.vidglass.app.MainActivity
import com.vidglass.app.core.designsystem.LocalVidGlassHapticsEnabled
import com.vidglass.app.core.designsystem.components.VidGlassTab
import com.vidglass.app.data.scanner.VideoPermissionManager
import com.vidglass.app.data.vault.VaultBiometricHelper
import com.vidglass.app.di.AppContainer
import com.vidglass.app.feature.VidGlassAppViewModel
import com.vidglass.app.feature.amplifier.VolumeAmplifierScreen
import com.vidglass.app.feature.folders.FoldersLibraryScreen
import com.vidglass.app.feature.home.LocalVideosScreen
import com.vidglass.app.feature.onboarding.WelcomeScreen
import com.vidglass.app.feature.player.PlayerScreen
import com.vidglass.app.feature.settings.SettingsScreen
import com.vidglass.app.feature.stream.StreamUrlScreen
import com.vidglass.app.feature.tools.PlaybackToolsScreen
import com.vidglass.app.feature.vault.PrivateVaultScreen
import com.vidglass.app.playback.PictureInPictureHelper
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun VidGlassNavHost(
    appContainer: AppContainer,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val vm: VidGlassAppViewModel = viewModel(factory = VidGlassAppViewModel.factory(appContainer))

    // Root collects ONLY low-frequency lifecycle/global preferences — never high-frequency
    // playback progress, scrub preview, or audio DSP flows — eliminating root recompositions.
    val hapticsEnabled by remember(vm) {
        vm.settingsState.map { it.hapticsEnabled }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = true)
    val permissionState by vm.permissionState.collectAsStateWithLifecycle()

    val startDestination: VidGlassRoute = remember {
        val liveAtLaunch = VideoPermissionManager.checkCurrentState(context, activity)
        if (liveAtLaunch.hasAnyVideoAccess) VidGlassRoute.Home else VidGlassRoute.Welcome
    }

    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val isCurrentlyOnWelcome = currentBackStackEntry?.destination?.route
        ?.contains("Welcome") == true

    fun navigatePastWelcomeToHome() {
        vm.markOnboardingCompleted()
        navController.navigate(VidGlassRoute.Home) {
            popUpTo(VidGlassRoute.Welcome) { inclusive = true }
            launchSingleTop = true
        }
    }

    fun openAndroidAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
        runCatching { context.startActivity(intent) }
    }

    // Single runtime video-permission launcher (API 26-36+ compliant)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val actualState = VideoPermissionManager.checkCurrentState(
            context = context,
            activity = activity,
            hasRequestedBefore = true,
        )
        vm.onUserCompletedPermissionPrompt(actualState)
        if (actualState.hasAnyVideoAccess && isCurrentlyOnWelcome) {
            navigatePastWelcomeToHome()
        }
    }

    // Zero-permission Android Photo Picker (Video-only) for library
    val pickVideosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            vm.addManuallyPickedVideos(uris, context.contentResolver)
            if (isCurrentlyOnWelcome) {
                navigatePastWelcomeToHome()
            }
        }
    }

    // Zero-permission Android Photo Picker (Video-only) for encrypted Private Vault import
    val pickVaultImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            vm.importUrisToVault(uris)
        }
    }

    // Storage Access Framework (SAF) user-selected directory picker
    val pickSafFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            vm.addSafFolderGrant(treeUri)
            if (isCurrentlyOnWelcome) {
                navigatePastWelcomeToHome()
            }
        }
    }

    // System document picker for external .srt / .vtt subtitle files
    val pickExternalSubtitleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            vm.loadExternalSubtitle(uri, context.contentResolver)
        }
    }

    // Just-in-time POST_NOTIFICATIONS permission on API 33+ requested ONLY when enabling Background Audio
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Background audio stays active via MediaSessionService; notification controls appear when granted
    }

    val hostActivity = activity as? MainActivity

    fun requestVideoPermission() {
        permissionLauncher.launch(VideoPermissionManager.requiredPermissionsForSdk())
    }

    fun launchVideoPicker() {
        pickVideosLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
        )
    }

    fun launchVaultImportPicker() {
        pickVaultImportLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
        )
    }

    fun launchSafFolderPicker() {
        pickSafFolderLauncher.launch(null)
    }

    fun triggerVaultBiometricPrompt() {
        val fragmentActivity = activity as? FragmentActivity
        if (fragmentActivity == null) {
            vm.onVaultBiometricError("Biometric prompt requires a FragmentActivity host. Unlock with your Vault PIN.")
            return
        }
        VaultBiometricHelper.authenticate(
            activity = fragmentActivity,
            onSuccess = vm::onVaultBiometricSuccess,
            onError = vm::onVaultBiometricError,
        )
    }

    // Sync live OS permission on every ON_RESUME (e.g. returning from Android Settings).
    // MediaScanCoordinator guarantees at most ONE automatic scan per cold process launch.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val liveState = VideoPermissionManager.checkCurrentState(
            context = context,
            activity = activity,
            hasRequestedBefore = vm.foundationPreferences.value.hasRequestedVideoPermission,
        )
        vm.onSystemPermissionSynced(liveState)
    }

    // Pause playback & persist position cleanly when app enters background (unless PiP or Background Audio enabled)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        val inPip = activity?.isInPictureInPictureMode == true
        if (!inPip) {
            vm.pauseForBackgroundIfNeeded()
        }
    }

    // If user granted permission via Android Settings while on Welcome, advance to Home cleanly
    LaunchedEffect(permissionState, isCurrentlyOnWelcome) {
        if (permissionState.hasAnyVideoAccess && isCurrentlyOnWelcome) {
            navigatePastWelcomeToHome()
        }
    }

    fun navigateToTab(tab: VidGlassTab) {
        val target: VidGlassRoute = when (tab) {
            VidGlassTab.Home -> VidGlassRoute.Home
            VidGlassTab.Library -> VidGlassRoute.Folders
            VidGlassTab.Stream -> VidGlassRoute.Stream
            VidGlassTab.Settings -> VidGlassRoute.Settings
        }
        navController.navigate(target) {
            popUpTo(VidGlassRoute.Home) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    CompositionLocalProvider(LocalVidGlassHapticsEnabled provides hapticsEnabled) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            enterTransition = {
                fadeIn(animationSpec = tween(190, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.985f, animationSpec = tween(190, easing = FastOutSlowInEasing))
            },
            exitTransition = {
                fadeOut(animationSpec = tween(150, easing = FastOutSlowInEasing))
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(180, easing = FastOutSlowInEasing))
            },
            popExitTransition = {
                fadeOut(animationSpec = tween(150, easing = FastOutSlowInEasing))
            },
            modifier = modifier,
        ) {
            composable<VidGlassRoute.Welcome> {
                val scanState by vm.scanState.collectAsStateWithLifecycle()
                val foundationPrefs by vm.foundationPreferences.collectAsStateWithLifecycle()
                WelcomeScreen(
                    permissionState = permissionState,
                    scanState = scanState,
                    isPreviewMode = vm.isPreviewDataMode,
                    hasRequestedPermissionBefore = foundationPrefs.hasRequestedVideoPermission,
                    onRequestVideoPermission = ::requestVideoPermission,
                    onOpenLocalLibrary = ::navigatePastWelcomeToHome,
                    onOpenStream = {
                        vm.markOnboardingCompleted()
                        navController.navigate(VidGlassRoute.Home) {
                            popUpTo(VidGlassRoute.Welcome) { inclusive = true }
                        }
                        navController.navigate(VidGlassRoute.Stream) {
                            launchSingleTop = true
                        }
                    },
                    onChooseVideosPicker = ::launchVideoPicker,
                    onChooseFolderSaf = ::launchSafFolderPicker,
                    onOpenAppSettings = ::openAndroidAppSettings,
                )
            }

            composable<VidGlassRoute.Home> {
                val pagedVideos = vm.pagedVideos.collectAsLazyPagingItems()
                val foundationPrefs by vm.foundationPreferences.collectAsStateWithLifecycle()
                val filterState by vm.filterState.collectAsStateWithLifecycle()
                val selectedVideoIds by vm.selectedVideoIds.collectAsStateWithLifecycle()
                val libraryMessage by vm.libraryMessage.collectAsStateWithLifecycle()
                val inaccessibleVideoTitle by vm.inaccessibleVideoTitle.collectAsStateWithLifecycle()
                val playlists by vm.playlists.collectAsStateWithLifecycle()
                val scanState by vm.scanState.collectAsStateWithLifecycle()
                val vaultState by vm.vaultState.collectAsStateWithLifecycle()
                val playbackState by vm.playbackState.collectAsStateWithLifecycle()

                LocalVideosScreen(
                    pagedVideos = pagedVideos,
                    permissionState = permissionState,
                    scanState = scanState,
                    isPreviewMode = vm.isPreviewDataMode,
                    selectedCategory = filterState.selectedCategory,
                    searchQuery = filterState.searchQuery,
                    sortOption = filterState.sortOption,
                    isGridLayout = foundationPrefs.videoGridLayout,
                    activeFolderFilter = filterState.activeFolderFilter,
                    activePlaylistName = filterState.activePlaylistName,
                    selectedVideoIds = selectedVideoIds,
                    playlists = playlists,
                    vaultState = vaultState,
                    libraryMessage = libraryMessage,
                    inaccessibleVideoTitle = inaccessibleVideoTitle,
                    playbackState = playbackState,
                    onSearchQueryChange = vm::updateSearchQuery,
                    onCategorySelected = vm::selectCategory,
                    onSortSelected = vm::selectSortOption,
                    onToggleGridLayout = vm::toggleVideoGridLayout,
                    onClearFolderFilter = { vm.filterByFolder(null) },
                    onClearPlaylistFilter = { vm.filterByPlaylist(null) },
                    onManualScanClick = vm::triggerManualScan,
                    onRequestVideoPermission = ::requestVideoPermission,
                    onManageSelectedVideos = ::requestVideoPermission,
                    onOpenAppSettings = ::openAndroidAppSettings,
                    onChooseVideosPicker = ::launchVideoPicker,
                    onChooseFolderSaf = ::launchSafFolderPicker,
                    onVideoClick = { video ->
                        vm.openVideoWithAccessCheck(
                            video = video,
                            contentResolver = context.contentResolver,
                        ) {
                            navController.navigate(VidGlassRoute.Player(mediaUri = video.contentUri))
                        }
                    },
                    onToggleFavourite = vm::toggleVideoFavourite,
                    onToggleVideoSelection = vm::toggleVideoSelection,
                    onSelectVideoIds = vm::selectVideoIds,
                    onClearSelection = vm::clearVideoSelection,
                    onBatchSetFavourites = vm::batchSetFavourites,
                    onCreatePlaylistWithVideos = vm::createPlaylist,
                    onAddVideosToPlaylist = vm::addVideosToPlaylist,
                    onRemoveFromActivePlaylist = vm::removeVideoFromActivePlaylist,
                    onCopyVideoToVault = vm::importVideoToVault,
                    onOpenPrivateVault = {
                        vm.clearVaultFeedback()
                        navController.navigate(VidGlassRoute.PrivateVault)
                    },
                    onDismissLibraryMessage = vm::clearLibraryMessage,
                    onDismissInaccessibleDialog = vm::dismissInaccessibleVideoDialog,
                    onMiniPlayerClick = {
                        val current = vm.playbackState.value
                        val uri = current.currentVideo?.contentUri
                            ?: current.activeStream?.displayUrl
                            ?: ""
                        navController.navigate(VidGlassRoute.Player(mediaUri = uri))
                    },
                    onMiniPlayerPlayPause = vm::togglePlayPause,
                    onSelectTab = ::navigateToTab,
                )
            }

            composable<VidGlassRoute.Folders> {
                val folders by vm.folders.collectAsStateWithLifecycle()
                val playlists by vm.playlists.collectAsStateWithLifecycle()
                val storageSummary by vm.storageSummary.collectAsStateWithLifecycle()
                val foundationPrefs by vm.foundationPreferences.collectAsStateWithLifecycle()
                val vaultState by vm.vaultState.collectAsStateWithLifecycle()
                val playbackState by vm.playbackState.collectAsStateWithLifecycle()

                FoldersLibraryScreen(
                    folders = folders,
                    playlists = playlists,
                    storageSummary = storageSummary,
                    permissionState = permissionState,
                    folderSortOption = foundationPrefs.folderSortOption,
                    isGridLayout = foundationPrefs.folderGridLayout,
                    vaultState = vaultState,
                    playbackState = playbackState,
                    onFolderClick = { folderName ->
                        vm.filterByFolder(folderName)
                        navigateToTab(VidGlassTab.Home)
                    },
                    onPlaylistClick = { playlist ->
                        vm.filterByPlaylist(playlist)
                        navigateToTab(VidGlassTab.Home)
                    },
                    onCreatePlaylist = { name -> vm.createPlaylist(name) },
                    onDeletePlaylist = vm::deletePlaylist,
                    onFolderSortSelected = vm::selectFolderSortOption,
                    onToggleGridLayout = vm::toggleFolderGridLayout,
                    onOpenPrivateVault = {
                        vm.clearVaultFeedback()
                        navController.navigate(VidGlassRoute.PrivateVault)
                    },
                    onRequestVideoPermission = ::requestVideoPermission,
                    onChooseFolderSaf = ::launchSafFolderPicker,
                    onMiniPlayerClick = {
                        val current = vm.playbackState.value
                        val uri = current.currentVideo?.contentUri
                            ?: current.activeStream?.displayUrl
                            ?: ""
                        navController.navigate(VidGlassRoute.Player(mediaUri = uri))
                    },
                    onMiniPlayerPlayPause = vm::togglePlayPause,
                    onSelectTab = ::navigateToTab,
                )
            }

            composable<VidGlassRoute.PrivateVault> {
                val vaultState by vm.vaultState.collectAsStateWithLifecycle()
                PrivateVaultScreen(
                    vaultState = vaultState,
                    onBack = { navController.popBackStack() },
                    onSetupVault = vm::setupVault,
                    onUnlockWithPin = vm::unlockVaultWithPin,
                    onTriggerBiometricUnlock = ::triggerVaultBiometricPrompt,
                    onLockNow = vm::lockVaultNow,
                    onImportVideosPicker = ::launchVaultImportPicker,
                    onPlayVaultItem = { vaultItem ->
                        vm.openVaultVideo(vaultItem)
                        navController.navigate(VidGlassRoute.Player(mediaUri = vaultItem.encryptedFilePath))
                    },
                    onRemoveItem = vm::removeVaultItem,
                    onUpdateLockPolicy = vm::updateVaultLockPolicy,
                    onToggleBiometric = vm::setVaultBiometricEnabled,
                    onDisableAndWipeVault = vm::disableAndWipeVault,
                )
            }

            composable<VidGlassRoute.Stream> {
                val recentStreams by vm.recentStreams.collectAsStateWithLifecycle()
                val isResolvingStream by vm.isResolvingStream.collectAsStateWithLifecycle()
                val streamResolutionError by vm.streamResolutionError.collectAsStateWithLifecycle()

                StreamUrlScreen(
                    recentStreams = recentStreams,
                    validateStreamUrl = vm.validateStreamUrlUseCase,
                    isResolvingStream = isResolvingStream,
                    streamResolutionError = streamResolutionError,
                    onClearResolutionError = vm::clearStreamResolutionError,
                    onPlayValidStream = { valid, saveToHistory ->
                        vm.openValidStream(valid, saveToHistory) { entry ->
                            // Pass sanitized displayUrl (never raw token/query secrets) in SavedStateHandle route
                            navController.navigate(VidGlassRoute.Player(mediaUri = entry.displayUrl))
                        }
                    },
                    onPlayRecentStream = { entry ->
                        vm.openRecentStream(entry) { resolvedEntry ->
                            navController.navigate(VidGlassRoute.Player(mediaUri = resolvedEntry.displayUrl))
                        }
                    },
                    onToggleRecentFavourite = vm::toggleStreamFavourite,
                    onRemoveRecentStream = vm::removeRecentStream,
                    onSelectTab = ::navigateToTab,
                )
            }

            composable<VidGlassRoute.Settings> {
                val settingsState by vm.settingsState.collectAsStateWithLifecycle()
                val audioDspState by vm.audioDspState.collectAsStateWithLifecycle()
                val scanState by vm.scanState.collectAsStateWithLifecycle()

                LaunchedEffect(Unit) {
                    vm.refreshThumbnailCacheSize()
                }
                SettingsScreen(
                    settingsState = settingsState,
                    audioDspState = audioDspState,
                    permissionState = permissionState,
                    scanState = scanState,
                    onToggleAutoScan = vm::setAutoScanOnColdLaunch,
                    onToggleIncludeHidden = vm::setIncludeHiddenMedia,
                    onToggleSkipRemote = vm::setSkipRemoteVolumes,
                    onToggleSkipUnder5Mb = vm::setSkipFilesUnder5Mb,
                    onScanStorageNow = vm::triggerManualScan,
                    onRequestVideoPermission = ::requestVideoPermission,
                    onChooseFolderSaf = ::launchSafFolderPicker,
                    onRemoveSafFolder = { uriString ->
                        runCatching {
                            context.contentResolver.releasePersistableUriPermission(
                                Uri.parse(uriString),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        }
                        vm.removeSafFolderGrant(uriString)
                    },
                    onToggleAllowBoost400 = vm::setAllowBoostTo400,
                    onToggleHearingWarning = vm::setHearingWarningEnabled,
                    onResetAudioTo100 = vm::resetAudioToNormal,
                    onSelectBufferProfile = vm::setNetworkBufferProfile,
                    onClearCache = vm::clearThumbnailCache,
                    onToggleGestures = vm::setGestureControlsEnabled,
                    onToggleHaptics = vm::setHapticsEnabled,
                    onSelectTab = ::navigateToTab,
                )
            }

            composable<VidGlassRoute.Player> {
                val activePlayer by vm.activePlayer.collectAsStateWithLifecycle()
                val playbackState by vm.playbackState.collectAsStateWithLifecycle()
                val scrubPreviewState by vm.scrubPreviewState.collectAsStateWithLifecycle()
                val audioDspState by vm.audioDspState.collectAsStateWithLifecycle()
                val playbackToolsState by vm.playbackToolsState.collectAsStateWithLifecycle()
                val gestureControlsEnabled by remember(vm) {
                    vm.settingsState.map { it.gestureControlsEnabled }.distinctUntilChanged()
                }.collectAsStateWithLifecycle(initialValue = true)
                val isInPipMode by remember(hostActivity) {
                    hostActivity?.isInPipMode ?: kotlinx.coroutines.flow.MutableStateFlow(false)
                }.collectAsStateWithLifecycle()
                val upNextVideo = remember(playbackState.currentVideo?.id, playbackState.hasNextInQueue) {
                    vm.upNextVideo()
                }

                PlayerScreen(
                    player = activePlayer,
                    playbackState = playbackState,
                    playbackProgressFlow = vm.playbackProgress,
                    scrubPreviewState = scrubPreviewState,
                    audioDspState = audioDspState,
                    playbackToolsState = playbackToolsState,
                    upNextVideo = upNextVideo,
                    gestureControlsEnabled = gestureControlsEnabled,
                    isInPipMode = isInPipMode,
                    onEnterPip = {
                        val current = vm.playbackState.value
                        val w = current.videoWidth.takeIf { it > 0 } ?: current.currentVideo?.width ?: 16
                        val h = current.videoHeight.takeIf { it > 0 } ?: current.currentVideo?.height ?: 9
                        PictureInPictureHelper.enterPipMode(activity, w, h)
                    },
                    onBack = { navController.popBackStack() },
                    onOpenVolumeAmplifier = { navController.navigate(VidGlassRoute.VolumeAmplifier) },
                    onOpenPlaybackTools = { navController.navigate(VidGlassRoute.PlaybackTools) },
                    onTogglePlayPause = vm::togglePlayPause,
                    onScrubPositionChanged = vm::onScrubPositionChanged,
                    onScrubFinished = vm::onScrubFinished,
                    onScrubCancelled = vm::onScrubCancelled,
                    onSkipBack10s = vm::skipBack10s,
                    onSkipForward10s = vm::skipForward10s,
                    onPrevious = vm::playPrevious,
                    onNext = vm::playNext,
                    onRetryPlayback = vm::retryPlayback,
                    onPlayerExited = vm::onPlayerExited,
                    onSetFullscreen = vm::setFullscreen,
                    onVolumePercentChange = vm::setVolumePercent,
                    onCycleAspectRatio = vm::cycleAspectRatio,
                    onCycleSpeed = vm::cyclePlaybackSpeed,
                    onToggleControlsLock = vm::toggleControlsLock,
                    onToggleOrientationLock = vm::toggleOrientationLock,
                    onToggleFullscreen = vm::toggleFullscreen,
                    onSelectUpNext = vm::playNext,
                )
            }

            composable<VidGlassRoute.VolumeAmplifier> {
                val audioDspState by vm.audioDspState.collectAsStateWithLifecycle()
                VolumeAmplifierScreen(
                    audioDspState = audioDspState,
                    onBack = { navController.popBackStack() },
                    onVolumePercentChange = vm::setVolumePercent,
                    onEqPresetSelected = vm::setEqPreset,
                    onEqBandChange = vm::setEqBandGain,
                    onToggleSuperBass = vm::setSuperBass,
                    onToggleLoudnessEnhancer = vm::setLoudnessEnhancer,
                    onToggleAllowBoost400 = vm::setAllowBoostTo400,
                    onToggleSpeechBooster = vm::setSpeechBooster,
                    onResetToNormal = vm::resetAudioToNormal,
                )
            }

            composable<VidGlassRoute.PlaybackTools> {
                val playbackToolsState by vm.playbackToolsState.collectAsStateWithLifecycle()
                PlaybackToolsScreen(
                    toolsState = playbackToolsState,
                    onBack = { navController.popBackStack() },
                    onSpeedChange = vm::setPlaybackSpeed,
                    onToggleResetSpeedPerVideo = vm::setResetSpeedPerVideo,
                    onAspectRatioSelected = vm::setAspectRatio,
                    onSelectAudioTrack = vm::selectAudioTrack,
                    onSelectSubtitleTrack = vm::selectSubtitleTrack,
                    onLoadExternalSubtitle = {
                        pickExternalSubtitleLauncher.launch(
                            arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*"),
                        )
                    },
                    onClearExternalSubtitle = vm::clearExternalSubtitle,
                    onTogglePip = vm::setPipEnabled,
                    onToggleBackgroundAudio = { enabled ->
                        vm.setBackgroundAudioEnabled(enabled)
                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    },
                    onToggleResumeLastPlayed = vm::setResumeFromLastPlayed,
                    onToggleKeepScreenOn = vm::setKeepScreenOn,
                    onSubtitleDelayChange = vm::setSubtitleDelaySec,
                    onSubtitleSizeSelected = vm::setSubtitleSize,
                    onSubtitleColorSelected = vm::setSubtitleColor,
                    onToggleDecoderFallback = vm::setAllowDecoderFallback,
                )
            }
        }
    }
}
