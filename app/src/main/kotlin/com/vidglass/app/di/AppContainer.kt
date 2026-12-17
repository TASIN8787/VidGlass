package com.vidglass.app.di

import android.content.Context
import android.util.Log
import com.vidglass.app.core.media.ThumbnailCacheManager
import com.vidglass.app.core.util.DefaultDispatcherProvider
import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.data.local.db.VidGlassDatabase
import com.vidglass.app.data.local.prefs.SettingsDataStore
import com.vidglass.app.data.repository.DataStoreSettingsGateway
import com.vidglass.app.data.repository.RoomMediaLibraryRepository
import com.vidglass.app.data.repository.RoomStreamHistoryRepository
import com.vidglass.app.data.scanner.DeviceStorageStatsProvider
import com.vidglass.app.data.scanner.MediaScanCoordinator
import com.vidglass.app.data.scanner.MediaScanExecutor
import com.vidglass.app.data.scanner.MediaStoreScanner
import com.vidglass.app.data.scanner.SafTreeScanner
import com.vidglass.app.data.vault.AndroidKeyStoreVaultKeyProvider
import com.vidglass.app.data.vault.PrivateVaultRepository
import com.vidglass.app.data.vault.VaultCryptoEngine
import com.vidglass.app.data.vault.VaultKeyProvider
import com.vidglass.app.domain.repository.MediaLibraryRepository
import com.vidglass.app.domain.repository.PlaybackSessionGateway
import com.vidglass.app.domain.repository.SettingsGateway
import com.vidglass.app.domain.repository.StreamHistoryRepository
import com.vidglass.app.domain.usecase.ValidateStreamUrlUseCase
import com.vidglass.app.playback.Media3PlaybackController
import com.vidglass.app.playback.audio.AudioDspEngine
import com.vidglass.app.playback.scrub.ScrubPreviewCache
import com.vidglass.app.playback.scrub.ScrubPreviewEngine
import com.vidglass.app.playback.stream.PublicStreamResolver
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext

    val dispatchers: DispatcherProvider = DefaultDispatcherProvider()

    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatchers.default)

    val database: VidGlassDatabase by lazy {
        VidGlassDatabase.create(appContext)
    }

    val settingsDataStore: SettingsDataStore by lazy {
        SettingsDataStore(appContext)
    }

    val thumbnailCacheManager: ThumbnailCacheManager by lazy {
        ThumbnailCacheManager(appContext, dispatchers)
    }

    val scrubPreviewCache: ScrubPreviewCache by lazy {
        ScrubPreviewCache(
            diskCacheDirProvider = { File(appContext.cacheDir, ScrubPreviewCache.SCRUB_CACHE_DIR) },
        )
    }

    val scrubPreviewEngine: ScrubPreviewEngine by lazy {
        ScrubPreviewEngine(
            context = appContext,
            cache = scrubPreviewCache,
            applicationScope = applicationScope,
        )
    }

    val validateStreamUrlUseCase: ValidateStreamUrlUseCase = ValidateStreamUrlUseCase()

    /** Transient in-memory HTTP headers (User-Agent, Referer, Cookie) for active resolved streams. */
    val activeStreamHeaders: AtomicReference<Map<String, String>> = AtomicReference(emptyMap())

    val publicStreamResolver: PublicStreamResolver by lazy {
        PublicStreamResolver(dispatchers)
    }

    private val mediaStoreScanner: MediaStoreScanner by lazy {
        MediaStoreScanner(appContext)
    }

    private val safTreeScanner: SafTreeScanner by lazy {
        SafTreeScanner(appContext)
    }

    private val storageStatsProvider: DeviceStorageStatsProvider by lazy {
        DeviceStorageStatsProvider()
    }

    /**
     * Process-scoped single-flight coordinator: strictly enforces at most ONE automatic scan
     * per cold app process launch once video access is granted.
     */
    val mediaScanCoordinator: MediaScanCoordinator by lazy {
        MediaScanCoordinator(
            applicationScope = applicationScope,
            dispatchers = dispatchers,
            scanExecutor = MediaScanExecutor { isPartialAccess, onProgress ->
                Log.i(
                    TAG,
                    "Executing scan pass (partial=$isPartialAccess, autoRuns=${mediaScanCoordinator.automaticScanCount}, manualRuns=${mediaScanCoordinator.manualScanCount})",
                )
                mediaLibraryRepository.executeScanPass(isPartialAccess, onProgress)
            },
        )
    }

    val settingsGateway: SettingsGateway by lazy {
        DataStoreSettingsGateway(
            settingsDataStore = settingsDataStore,
            applicationScope = applicationScope,
            dispatchers = dispatchers,
        )
    }

    val vaultKeyProvider: VaultKeyProvider by lazy {
        AndroidKeyStoreVaultKeyProvider()
    }

    val vaultCryptoEngine: VaultCryptoEngine by lazy {
        VaultCryptoEngine(vaultKeyProvider)
    }

    val privateVaultRepository: PrivateVaultRepository by lazy {
        PrivateVaultRepository(
            context = appContext,
            vaultDao = database.vaultDao(),
            settingsDataStore = settingsDataStore,
            cryptoEngine = vaultCryptoEngine,
            keyProvider = vaultKeyProvider,
            applicationScope = applicationScope,
            dispatchers = dispatchers,
        )
    }

    val mediaLibraryRepository: MediaLibraryRepository by lazy {
        RoomMediaLibraryRepository(
            videoDao = database.videoDao(),
            playlistDao = database.playlistDao(),
            mediaStoreScanner = mediaStoreScanner,
            safTreeScanner = safTreeScanner,
            storageStatsProvider = storageStatsProvider,
            settingsDataStore = settingsDataStore,
            settingsGateway = settingsGateway,
            applicationScope = applicationScope,
            dispatchers = dispatchers,
            scanState = mediaScanCoordinator.scanState,
            permissionState = mediaScanCoordinator.permissionState,
        )
    }

    val streamHistoryRepository: StreamHistoryRepository by lazy {
        RoomStreamHistoryRepository(
            streamHistoryDao = database.streamHistoryDao(),
            applicationScope = applicationScope,
            dispatchers = dispatchers,
        )
    }

    val audioDspEngine: AudioDspEngine by lazy {
        AudioDspEngine(
            settingsDataStore = settingsDataStore,
            applicationScope = applicationScope,
            dispatchers = dispatchers,
        )
    }

    val playbackSessionGateway: PlaybackSessionGateway by lazy {
        Media3PlaybackController(
            context = appContext,
            mediaLibraryRepository = mediaLibraryRepository,
            privateVaultRepository = privateVaultRepository,
            audioDspEngine = audioDspEngine,
            settingsDataStore = settingsDataStore,
            activeStreamHeaders = activeStreamHeaders,
            applicationScope = applicationScope,
            dispatchers = dispatchers,
        )
    }

    companion object {
        private const val TAG = "VidGlassScan"
    }
}
