package com.vidglass.app.data.repository

import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.data.local.prefs.SettingsDataStore
import com.vidglass.app.domain.model.AppSettingsState
import com.vidglass.app.domain.model.NetworkBufferProfile
import com.vidglass.app.domain.repository.SettingsGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Production DataStore-backed [SettingsGateway] replacing the legacy in-memory Stage 2 stub.
 * Persists every scanner filter, network buffer profile, gesture preference, SAF grant list, and
 * last-scan timestamp across app upgrades and cold process restarts.
 */
class DataStoreSettingsGateway(
    private val settingsDataStore: SettingsDataStore,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : SettingsGateway {

    override val settingsState: StateFlow<AppSettingsState> = settingsDataStore.preferencesFlow
        .map { prefs ->
            AppSettingsState(
                autoScanOnColdLaunch = prefs.autoScanOnColdLaunch,
                includeHiddenMedia = prefs.includeHiddenMedia,
                skipRemoteVolumes = prefs.skipRemoteVolumes,
                skipFilesUnder5Mb = prefs.skipFilesUnder5Mb,
                networkBufferProfile = prefs.networkBufferProfile,
                thumbnailCacheBytes = 0L,
                gestureControlsEnabled = prefs.gestureControlsEnabled,
                hapticsEnabled = prefs.hapticsEnabled,
                lastScanEpochMs = prefs.lastScanEpochMs,
                safFolders = prefs.safFolderUris.sorted(),
            )
        }
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = AppSettingsState(),
        )

    override fun setAutoScanOnColdLaunch(enabled: Boolean) {
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setAutoScanOnColdLaunch(enabled)
        }
    }

    override fun setIncludeHiddenMedia(enabled: Boolean) {
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setIncludeHiddenMedia(enabled)
        }
    }

    override fun setSkipRemoteVolumes(enabled: Boolean) {
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setSkipRemoteVolumes(enabled)
        }
    }

    override fun setSkipFilesUnder5Mb(enabled: Boolean) {
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setSkipFilesUnder5Mb(enabled)
        }
    }

    override fun setNetworkBufferProfile(profile: NetworkBufferProfile) {
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setNetworkBufferProfile(profile)
        }
    }

    override fun setGestureControlsEnabled(enabled: Boolean) {
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setGestureControlsEnabled(enabled)
        }
    }

    override fun setHapticsEnabled(enabled: Boolean) {
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setHapticsEnabled(enabled)
        }
    }

    override fun clearThumbnailCache() {
        // Disk/RAM thumbnail & scrub cache eviction is coordinated via VidGlassAppViewModel + ThumbnailCacheManager
    }
}
