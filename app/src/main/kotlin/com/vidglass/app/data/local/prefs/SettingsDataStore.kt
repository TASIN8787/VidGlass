package com.vidglass.app.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vidglass.app.domain.model.AspectRatioMode
import com.vidglass.app.domain.model.AudioGainLimits
import com.vidglass.app.domain.model.EqPreset
import com.vidglass.app.domain.model.FolderSortOption
import com.vidglass.app.domain.model.NetworkBufferProfile
import com.vidglass.app.domain.model.SubtitleColorOption
import com.vidglass.app.domain.model.SubtitleSizeOption
import com.vidglass.app.domain.model.VaultLockPolicy
import com.vidglass.app.domain.model.VideoSortOption
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vidGlassDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vidglass_preferences",
)

data class FoundationPreferences(
    val onboardingCompleted: Boolean = false,
    val hasRequestedVideoPermission: Boolean = false,
    val autoScanOnColdLaunch: Boolean = true,
    val includeHiddenMedia: Boolean = false,
    val skipRemoteVolumes: Boolean = true,
    val skipFilesUnder5Mb: Boolean = false,
    val networkBufferProfile: NetworkBufferProfile = NetworkBufferProfile.Balanced,
    val gestureControlsEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val lastScanEpochMs: Long? = null,
    val volumeBoostPercent: Int = AudioGainLimits.NORMAL_PERCENT,
    val allowVolumeBoost400: Boolean = true,
    val hearingWarningEnabled: Boolean = true,
    val eqPreset: EqPreset = EqPreset.Flat,
    val customEqBandsDb: List<Float> = EqPreset.Flat.bandGainsDb,
    val superBassEnabled: Boolean = false,
    val loudnessEnhancerEnabled: Boolean = false,
    val speechBoosterEnabled: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val resetSpeedPerVideo: Boolean = false,
    val aspectRatio: AspectRatioMode = AspectRatioMode.Fit,
    val pipEnabled: Boolean = true,
    val backgroundAudioEnabled: Boolean = false,
    val resumeFromLastPlayed: Boolean = true,
    val keepScreenOn: Boolean = true,
    val subtitleDelaySec: Float = 0.0f,
    val subtitleSize: SubtitleSizeOption = SubtitleSizeOption.Medium,
    val subtitleColor: SubtitleColorOption = SubtitleColorOption.White,
    val allowDecoderFallback: Boolean = true,
    val safFolderUris: Set<String> = emptySet(),
    val videoSortOption: VideoSortOption = VideoSortOption.DateNewest,
    val videoGridLayout: Boolean = false,
    val folderSortOption: FolderSortOption = FolderSortOption.SizeLargest,
    val folderGridLayout: Boolean = true,
    val vaultConfigured: Boolean = false,
    val vaultBiometricEnabled: Boolean = false,
    val vaultLockPolicy: VaultLockPolicy = VaultLockPolicy.Immediate,
    val vaultPinHashBase64: String? = null,
    val vaultPinSaltBase64: String? = null,
)

class SettingsDataStore(context: Context) {
    private val dataStore: DataStore<Preferences> = context.applicationContext.vidGlassDataStore

    val preferencesFlow: Flow<FoundationPreferences> = dataStore.data.map { prefs ->
        val allowBoost = prefs[KEY_ALLOW_BOOST_400] ?: true
        val rawPercent = prefs[KEY_VOLUME_BOOST_PERCENT] ?: AudioGainLimits.NORMAL_PERCENT
        FoundationPreferences(
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            hasRequestedVideoPermission = prefs[KEY_HAS_REQUESTED_VIDEO_PERMISSION] ?: false,
            autoScanOnColdLaunch = prefs[KEY_AUTO_SCAN_COLD_LAUNCH] ?: true,
            includeHiddenMedia = prefs[KEY_INCLUDE_HIDDEN_MEDIA] ?: false,
            skipRemoteVolumes = prefs[KEY_SKIP_REMOTE_VOLUMES] ?: true,
            skipFilesUnder5Mb = prefs[KEY_SKIP_FILES_UNDER_5MB] ?: false,
            networkBufferProfile = prefs[KEY_NETWORK_BUFFER_PROFILE]?.let { name ->
                NetworkBufferProfile.entries.firstOrNull { it.name == name }
            } ?: NetworkBufferProfile.Balanced,
            gestureControlsEnabled = prefs[KEY_GESTURE_CONTROLS_ENABLED] ?: true,
            hapticsEnabled = prefs[KEY_HAPTICS_ENABLED] ?: true,
            lastScanEpochMs = prefs[KEY_LAST_SCAN_EPOCH_MS]?.takeIf { it > 0L },
            volumeBoostPercent = AudioGainLimits.clampPercent(rawPercent, allowBoost),
            allowVolumeBoost400 = allowBoost,
            hearingWarningEnabled = prefs[KEY_HEARING_WARNING_ENABLED] ?: true,
            eqPreset = prefs[KEY_EQ_PRESET]?.let { name ->
                EqPreset.entries.firstOrNull { it.name == name }
            } ?: EqPreset.Flat,
            customEqBandsDb = parseEqBands(prefs[KEY_CUSTOM_EQ_BANDS]),
            superBassEnabled = prefs[KEY_SUPER_BASS_ENABLED] ?: false,
            loudnessEnhancerEnabled = prefs[KEY_LOUDNESS_ENHANCER_ENABLED] ?: false,
            speechBoosterEnabled = prefs[KEY_SPEECH_BOOSTER_ENABLED] ?: false,
            playbackSpeed = (prefs[KEY_PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.25f, 4.0f),
            resetSpeedPerVideo = prefs[KEY_RESET_SPEED_PER_VIDEO] ?: false,
            aspectRatio = prefs[KEY_ASPECT_RATIO]?.let { name ->
                AspectRatioMode.entries.firstOrNull { it.name == name }
            } ?: AspectRatioMode.Fit,
            pipEnabled = prefs[KEY_PIP_ENABLED] ?: true,
            backgroundAudioEnabled = prefs[KEY_BACKGROUND_AUDIO_ENABLED] ?: false,
            resumeFromLastPlayed = prefs[KEY_RESUME_LAST_PLAYED] ?: true,
            keepScreenOn = prefs[KEY_KEEP_SCREEN_ON] ?: true,
            subtitleDelaySec = (prefs[KEY_SUBTITLE_DELAY_SEC] ?: 0.0f).coerceIn(-1.5f, 1.5f),
            subtitleSize = prefs[KEY_SUBTITLE_SIZE]?.let { name ->
                SubtitleSizeOption.entries.firstOrNull { it.name == name }
            } ?: SubtitleSizeOption.Medium,
            subtitleColor = prefs[KEY_SUBTITLE_COLOR]?.let { name ->
                SubtitleColorOption.entries.firstOrNull { it.name == name }
            } ?: SubtitleColorOption.White,
            allowDecoderFallback = prefs[KEY_ALLOW_DECODER_FALLBACK] ?: true,
            safFolderUris = prefs[KEY_SAF_FOLDER_URIS] ?: emptySet(),
            videoSortOption = prefs[KEY_VIDEO_SORT_OPTION]?.let { name ->
                VideoSortOption.entries.firstOrNull { it.name == name }
            } ?: VideoSortOption.DateNewest,
            videoGridLayout = prefs[KEY_VIDEO_GRID_LAYOUT] ?: false,
            folderSortOption = prefs[KEY_FOLDER_SORT_OPTION]?.let { name ->
                FolderSortOption.entries.firstOrNull { it.name == name }
            } ?: FolderSortOption.SizeLargest,
            folderGridLayout = prefs[KEY_FOLDER_GRID_LAYOUT] ?: true,
            vaultConfigured = prefs[KEY_VAULT_CONFIGURED] ?: false,
            vaultBiometricEnabled = prefs[KEY_VAULT_BIOMETRIC_ENABLED] ?: false,
            vaultLockPolicy = prefs[KEY_VAULT_LOCK_POLICY]?.let { name ->
                VaultLockPolicy.entries.firstOrNull { it.name == name }
            } ?: VaultLockPolicy.Immediate,
            vaultPinHashBase64 = prefs[KEY_VAULT_PIN_HASH],
            vaultPinSaltBase64 = prefs[KEY_VAULT_PIN_SALT],
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun markVideoPermissionRequested() {
        dataStore.edit { prefs ->
            prefs[KEY_HAS_REQUESTED_VIDEO_PERMISSION] = true
        }
    }

    suspend fun setAutoScanOnColdLaunch(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_SCAN_COLD_LAUNCH] = enabled
        }
    }

    suspend fun setIncludeHiddenMedia(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_INCLUDE_HIDDEN_MEDIA] = enabled }
    }

    suspend fun setSkipRemoteVolumes(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_SKIP_REMOTE_VOLUMES] = enabled }
    }

    suspend fun setSkipFilesUnder5Mb(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_SKIP_FILES_UNDER_5MB] = enabled }
    }

    suspend fun setNetworkBufferProfile(profile: NetworkBufferProfile) {
        dataStore.edit { prefs -> prefs[KEY_NETWORK_BUFFER_PROFILE] = profile.name }
    }

    suspend fun setGestureControlsEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_GESTURE_CONTROLS_ENABLED] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_HAPTICS_ENABLED] = enabled }
    }

    suspend fun setLastScanEpochMs(epochMs: Long) {
        dataStore.edit { prefs -> prefs[KEY_LAST_SCAN_EPOCH_MS] = epochMs }
    }

    suspend fun setVolumeBoostPercent(percent: Int) {
        dataStore.edit { prefs ->
            val allowBoost = prefs[KEY_ALLOW_BOOST_400] ?: true
            prefs[KEY_VOLUME_BOOST_PERCENT] = AudioGainLimits.clampPercent(percent, allowBoost)
        }
    }

    suspend fun setAllowVolumeBoost400(allowed: Boolean, clampedPercent: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_ALLOW_BOOST_400] = allowed
            prefs[KEY_VOLUME_BOOST_PERCENT] = AudioGainLimits.clampPercent(clampedPercent, allowed)
        }
    }

    suspend fun setHearingWarningEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HEARING_WARNING_ENABLED] = enabled
        }
    }

    suspend fun setEqState(preset: EqPreset, bandsDb: List<Float>) {
        dataStore.edit { prefs ->
            prefs[KEY_EQ_PRESET] = preset.name
            if (preset == EqPreset.Custom) {
                prefs[KEY_CUSTOM_EQ_BANDS] = serializeEqBands(bandsDb)
            }
        }
    }

    suspend fun setSuperBassEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SUPER_BASS_ENABLED] = enabled
        }
    }

    suspend fun setLoudnessEnhancerEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_LOUDNESS_ENHANCER_ENABLED] = enabled
        }
    }

    suspend fun setSpeechBoosterEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SPEECH_BOOSTER_ENABLED] = enabled
        }
    }

    suspend fun resetAudioDspPreferences() {
        dataStore.edit { prefs ->
            prefs[KEY_VOLUME_BOOST_PERCENT] = AudioGainLimits.NORMAL_PERCENT
            prefs[KEY_EQ_PRESET] = EqPreset.Flat.name
            prefs[KEY_SUPER_BASS_ENABLED] = false
            prefs[KEY_LOUDNESS_ENHANCER_ENABLED] = false
            prefs[KEY_SPEECH_BOOSTER_ENABLED] = false
        }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        dataStore.edit { prefs -> prefs[KEY_PLAYBACK_SPEED] = speed.coerceIn(0.25f, 4.0f) }
    }

    suspend fun setResetSpeedPerVideo(resetPerVideo: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_RESET_SPEED_PER_VIDEO] = resetPerVideo }
    }

    suspend fun setAspectRatio(mode: AspectRatioMode) {
        dataStore.edit { prefs -> prefs[KEY_ASPECT_RATIO] = mode.name }
    }

    suspend fun setPipEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_PIP_ENABLED] = enabled }
    }

    suspend fun setBackgroundAudioEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_BACKGROUND_AUDIO_ENABLED] = enabled }
    }

    suspend fun setResumeFromLastPlayed(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_RESUME_LAST_PLAYED] = enabled }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setSubtitleDelaySec(delaySec: Float) {
        dataStore.edit { prefs -> prefs[KEY_SUBTITLE_DELAY_SEC] = delaySec.coerceIn(-1.5f, 1.5f) }
    }

    suspend fun setSubtitleSize(size: SubtitleSizeOption) {
        dataStore.edit { prefs -> prefs[KEY_SUBTITLE_SIZE] = size.name }
    }

    suspend fun setSubtitleColor(color: SubtitleColorOption) {
        dataStore.edit { prefs -> prefs[KEY_SUBTITLE_COLOR] = color.name }
    }

    suspend fun setAllowDecoderFallback(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_ALLOW_DECODER_FALLBACK] = enabled }
    }

    suspend fun addSafFolderUri(uriString: String) {
        dataStore.edit { prefs ->
            val updated = (prefs[KEY_SAF_FOLDER_URIS] ?: emptySet()) + uriString
            prefs[KEY_SAF_FOLDER_URIS] = updated
        }
    }

    suspend fun removeSafFolderUri(uriString: String) {
        dataStore.edit { prefs ->
            val updated = (prefs[KEY_SAF_FOLDER_URIS] ?: emptySet()) - uriString
            prefs[KEY_SAF_FOLDER_URIS] = updated
        }
    }

    suspend fun setVideoSortOption(option: VideoSortOption) {
        dataStore.edit { prefs -> prefs[KEY_VIDEO_SORT_OPTION] = option.name }
    }

    suspend fun setVideoGridLayout(isGrid: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_VIDEO_GRID_LAYOUT] = isGrid }
    }

    suspend fun setFolderSortOption(option: FolderSortOption) {
        dataStore.edit { prefs -> prefs[KEY_FOLDER_SORT_OPTION] = option.name }
    }

    suspend fun setFolderGridLayout(isGrid: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_FOLDER_GRID_LAYOUT] = isGrid }
    }

    suspend fun saveVaultConfiguration(
        pinHashBase64: String,
        pinSaltBase64: String,
        biometricEnabled: Boolean,
        lockPolicy: VaultLockPolicy,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_VAULT_CONFIGURED] = true
            prefs[KEY_VAULT_PIN_HASH] = pinHashBase64
            prefs[KEY_VAULT_PIN_SALT] = pinSaltBase64
            prefs[KEY_VAULT_BIOMETRIC_ENABLED] = biometricEnabled
            prefs[KEY_VAULT_LOCK_POLICY] = lockPolicy.name
        }
    }

    suspend fun setVaultLockPolicy(policy: VaultLockPolicy) {
        dataStore.edit { prefs -> prefs[KEY_VAULT_LOCK_POLICY] = policy.name }
    }

    suspend fun setVaultBiometricEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_VAULT_BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun clearVaultConfiguration() {
        dataStore.edit { prefs ->
            prefs[KEY_VAULT_CONFIGURED] = false
            prefs[KEY_VAULT_BIOMETRIC_ENABLED] = false
            prefs.remove(KEY_VAULT_PIN_HASH)
            prefs.remove(KEY_VAULT_PIN_SALT)
            prefs[KEY_VAULT_LOCK_POLICY] = VaultLockPolicy.Immediate.name
        }
    }

    companion object {
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_HAS_REQUESTED_VIDEO_PERMISSION = booleanPreferencesKey("has_requested_video_permission")
        private val KEY_AUTO_SCAN_COLD_LAUNCH = booleanPreferencesKey("auto_scan_cold_launch")
        private val KEY_INCLUDE_HIDDEN_MEDIA = booleanPreferencesKey("include_hidden_media")
        private val KEY_SKIP_REMOTE_VOLUMES = booleanPreferencesKey("skip_remote_volumes")
        private val KEY_SKIP_FILES_UNDER_5MB = booleanPreferencesKey("skip_files_under_5mb")
        private val KEY_NETWORK_BUFFER_PROFILE = stringPreferencesKey("network_buffer_profile")
        private val KEY_GESTURE_CONTROLS_ENABLED = booleanPreferencesKey("gesture_controls_enabled")
        private val KEY_HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        private val KEY_LAST_SCAN_EPOCH_MS = longPreferencesKey("last_scan_epoch_ms")
        private val KEY_VOLUME_BOOST_PERCENT = intPreferencesKey("volume_boost_percent")
        private val KEY_ALLOW_BOOST_400 = booleanPreferencesKey("allow_volume_boost_400")
        private val KEY_HEARING_WARNING_ENABLED = booleanPreferencesKey("hearing_warning_enabled")
        private val KEY_EQ_PRESET = stringPreferencesKey("eq_preset")
        private val KEY_CUSTOM_EQ_BANDS = stringPreferencesKey("custom_eq_bands_db")
        private val KEY_SUPER_BASS_ENABLED = booleanPreferencesKey("super_bass_enabled")
        private val KEY_LOUDNESS_ENHANCER_ENABLED = booleanPreferencesKey("loudness_enhancer_enabled")
        private val KEY_SPEECH_BOOSTER_ENABLED = booleanPreferencesKey("speech_booster_enabled")
        private val KEY_PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        private val KEY_RESET_SPEED_PER_VIDEO = booleanPreferencesKey("reset_speed_per_video")
        private val KEY_ASPECT_RATIO = stringPreferencesKey("aspect_ratio_mode")
        private val KEY_PIP_ENABLED = booleanPreferencesKey("pip_enabled")
        private val KEY_BACKGROUND_AUDIO_ENABLED = booleanPreferencesKey("background_audio_enabled")
        private val KEY_RESUME_LAST_PLAYED = booleanPreferencesKey("resume_from_last_played")
        private val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        private val KEY_SUBTITLE_DELAY_SEC = floatPreferencesKey("subtitle_delay_sec")
        private val KEY_SUBTITLE_SIZE = stringPreferencesKey("subtitle_size_option")
        private val KEY_SUBTITLE_COLOR = stringPreferencesKey("subtitle_color_option")
        private val KEY_ALLOW_DECODER_FALLBACK = booleanPreferencesKey("allow_decoder_fallback")
        private val KEY_SAF_FOLDER_URIS = stringSetPreferencesKey("saf_folder_uris")

        private fun serializeEqBands(bands: List<Float>): String =
            List(5) { idx ->
                val clamped = bands.getOrElse(idx) { 0f }.coerceIn(-12f, 12f)
                String.format(Locale.US, "%.2f", clamped)
            }.joinToString(",")

        private fun parseEqBands(raw: String?): List<Float> {
            if (raw.isNullOrBlank()) return EqPreset.Flat.bandGainsDb
            val parts = raw.split(",")
            if (parts.size != 5) return EqPreset.Flat.bandGainsDb
            return parts.map { part ->
                part.trim().toFloatOrNull()?.coerceIn(-12f, 12f) ?: 0f
            }
        }
        private val KEY_VIDEO_SORT_OPTION = stringPreferencesKey("video_sort_option")
        private val KEY_VIDEO_GRID_LAYOUT = booleanPreferencesKey("video_grid_layout")
        private val KEY_FOLDER_SORT_OPTION = stringPreferencesKey("folder_sort_option")
        private val KEY_FOLDER_GRID_LAYOUT = booleanPreferencesKey("folder_grid_layout")
        private val KEY_VAULT_CONFIGURED = booleanPreferencesKey("vault_configured")
        private val KEY_VAULT_BIOMETRIC_ENABLED = booleanPreferencesKey("vault_biometric_enabled")
        private val KEY_VAULT_LOCK_POLICY = stringPreferencesKey("vault_lock_policy")
        private val KEY_VAULT_PIN_HASH = stringPreferencesKey("vault_pin_hash")
        private val KEY_VAULT_PIN_SALT = stringPreferencesKey("vault_pin_salt")
    }
}
