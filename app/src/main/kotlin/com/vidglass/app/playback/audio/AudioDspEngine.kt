package com.vidglass.app.playback.audio

import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.data.local.prefs.SettingsDataStore
import com.vidglass.app.domain.model.AudioDspState
import com.vidglass.app.domain.model.AudioGainLimits
import com.vidglass.app.domain.model.EqPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Process-scoped audio DSP coordinator shared by [com.vidglass.app.playback.VidGlassPlaybackService],
 * [com.vidglass.app.playback.Media3PlaybackController], PlayerScreen, VolumeAmplifierScreen, and
 * SettingsScreen.
 *
 * Ensures one source of truth for 0–400% app-level digital gain, 5-band EQ, Super Bass, Speech
 * Booster, session-scoped Android LoudnessEnhancer, and DataStore persistence across app restarts.
 */
class AudioDspEngine(
    private val settingsDataStore: SettingsDataStore,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) {
    val audioProcessor: VidGlassAudioProcessor = VidGlassAudioProcessor()

    private val _state = MutableStateFlow(AudioDspState())
    val state: StateFlow<AudioDspState> = _state.asStateFlow()

    @Volatile
    private var savedCustomBandsDb: List<Float> = EqPreset.Flat.bandGainsDb

    private var volumePersistJob: Job? = null
    private var eqPersistJob: Job? = null

    private val effectController = AudioEffectController(
        onAvailabilityChanged = { available, _ ->
            _state.update { current ->
                current.copy(
                    audioEffectAvailable = available,
                    loudnessEnhancerEnabled = if (available) current.loudnessEnhancerEnabled else false,
                )
            }
            if (!available) {
                applicationScope.launch(dispatchers.io) {
                    settingsDataStore.setLoudnessEnhancerEnabled(false)
                }
            }
        },
    )

    init {
        val frameworkAvailable = effectController.isFrameworkSupported
        _state.update { it.copy(audioEffectAvailable = frameworkAvailable) }

        // Hydrate persisted audio preferences once on startup off the main thread
        applicationScope.launch(dispatchers.io) {
            val prefs = settingsDataStore.preferencesFlow.first()
            val clampedPercent = AudioGainLimits.clampPercent(
                percent = prefs.volumeBoostPercent,
                allowBoostAboveNormal = prefs.allowVolumeBoost400,
            )
            val bands = if (prefs.eqPreset == EqPreset.Custom) {
                prefs.customEqBandsDb
            } else {
                prefs.eqPreset.bandGainsDb
            }
            savedCustomBandsDb = prefs.customEqBandsDb
            val loudnessEnabled = prefs.loudnessEnhancerEnabled && frameworkAvailable
            _state.value = AudioDspState(
                volumePercent = clampedPercent,
                allowBoostTo400 = prefs.allowVolumeBoost400,
                hearingWarningEnabled = prefs.hearingWarningEnabled,
                eqPreset = prefs.eqPreset,
                eqBandsDb = bands,
                superBassEnabled = prefs.superBassEnabled,
                loudnessEnhancerEnabled = loudnessEnabled,
                speechBoosterEnabled = prefs.speechBoosterEnabled,
                audioEffectAvailable = frameworkAvailable,
            )
            pushToNativePipeline(_state.value)
        }
    }

    fun onAudioSessionIdChanged(audioSessionId: Int) {
        effectController.onAudioSessionIdChanged(audioSessionId)
        pushToNativePipeline(_state.value)
    }

    fun onPlaybackServiceDestroyed() {
        effectController.release()
    }

    fun setVolumePercent(percent: Int) {
        val prevPercent = _state.value.volumePercent
        val updated = _state.updateAndGetCompat { current ->
            val clamped = AudioGainLimits.clampPercent(percent, current.allowBoostTo400)
            if (clamped == current.volumePercent) current else current.copy(volumePercent = clamped)
        }
        if (updated.volumePercent == prevPercent) return
        pushToNativePipeline(updated)
        volumePersistJob?.cancel()
        val targetPercent = updated.volumePercent
        volumePersistJob = applicationScope.launch(dispatchers.io) {
            delay(PERSIST_DEBOUNCE_MS)
            settingsDataStore.setVolumeBoostPercent(targetPercent)
        }
    }

    fun setAllowBoostTo400(allowed: Boolean) {
        volumePersistJob?.cancel()
        val updated = _state.updateAndGetCompat { current ->
            val clamped = AudioGainLimits.clampPercent(current.volumePercent, allowed)
            current.copy(allowBoostTo400 = allowed, volumePercent = clamped)
        }
        pushToNativePipeline(updated)
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setAllowVolumeBoost400(allowed, updated.volumePercent)
        }
    }

    fun setHearingWarningEnabled(enabled: Boolean) {
        _state.update { it.copy(hearingWarningEnabled = enabled) }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setHearingWarningEnabled(enabled)
        }
    }

    fun setEqPreset(preset: EqPreset) {
        eqPersistJob?.cancel()
        val updated = _state.updateAndGetCompat { current ->
            val bands = if (preset == EqPreset.Custom) savedCustomBandsDb else preset.bandGainsDb
            current.copy(eqPreset = preset, eqBandsDb = bands)
        }
        pushToNativePipeline(updated)
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setEqState(updated.eqPreset, updated.eqBandsDb)
        }
    }

    fun setEqBandGain(bandIndex: Int, gainDb: Float) {
        val clampedGain = gainDb.coerceIn(-12f, 12f)
        val prevState = _state.value
        if (bandIndex !in prevState.eqBandsDb.indices) return
        if (prevState.eqPreset == EqPreset.Custom && prevState.eqBandsDb[bandIndex] == clampedGain) return

        val updated = _state.updateAndGetCompat { current ->
            if (bandIndex !in current.eqBandsDb.indices) return@updateAndGetCompat current
            val nextBands = current.eqBandsDb.toMutableList()
            nextBands[bandIndex] = clampedGain
            savedCustomBandsDb = nextBands
            current.copy(eqPreset = EqPreset.Custom, eqBandsDb = nextBands)
        }
        pushToNativePipeline(updated)
        eqPersistJob?.cancel()
        val targetPreset = updated.eqPreset
        val targetBands = updated.eqBandsDb
        eqPersistJob = applicationScope.launch(dispatchers.io) {
            delay(PERSIST_DEBOUNCE_MS)
            settingsDataStore.setEqState(targetPreset, targetBands)
        }
    }

    fun setSuperBass(enabled: Boolean) {
        val updated = _state.updateAndGetCompat { it.copy(superBassEnabled = enabled) }
        pushToNativePipeline(updated)
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setSuperBassEnabled(enabled)
        }
    }

    fun setLoudnessEnhancer(enabled: Boolean) {
        val applied = effectController.setLoudnessEnhancerEnabled(enabled)
        val effectiveEnabled = enabled && applied && effectController.isFrameworkSupported
        val updated = _state.updateAndGetCompat {
            it.copy(
                loudnessEnhancerEnabled = effectiveEnabled,
                audioEffectAvailable = effectController.isFrameworkSupported,
            )
        }
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setLoudnessEnhancerEnabled(updated.loudnessEnhancerEnabled)
        }
    }

    fun setSpeechBooster(enabled: Boolean) {
        val updated = _state.updateAndGetCompat { it.copy(speechBoosterEnabled = enabled) }
        pushToNativePipeline(updated)
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.setSpeechBoosterEnabled(enabled)
        }
    }

    fun resetAudioToNormal() {
        volumePersistJob?.cancel()
        eqPersistJob?.cancel()
        effectController.setLoudnessEnhancerEnabled(false)
        val updated = _state.updateAndGetCompat {
            it.copy(
                volumePercent = AudioGainLimits.NORMAL_PERCENT,
                eqPreset = EqPreset.Flat,
                eqBandsDb = EqPreset.Flat.bandGainsDb,
                superBassEnabled = false,
                loudnessEnhancerEnabled = false,
                speechBoosterEnabled = false,
            )
        }
        pushToNativePipeline(updated)
        applicationScope.launch(dispatchers.io) {
            settingsDataStore.resetAudioDspPreferences()
        }
    }

    private fun pushToNativePipeline(snapshot: AudioDspState) {
        audioProcessor.updateParameters(
            volumePercent = snapshot.volumePercent,
            eqBandsDb = snapshot.eqBandsDb,
            superBassEnabled = snapshot.superBassEnabled,
            speechBoosterEnabled = snapshot.speechBoosterEnabled,
        )
        effectController.setLoudnessEnhancerEnabled(snapshot.loudnessEnhancerEnabled)
    }

    private inline fun MutableStateFlow<AudioDspState>.updateAndGetCompat(
        transform: (AudioDspState) -> AudioDspState,
    ): AudioDspState {
        while (true) {
            val prev = value
            val next = transform(prev)
            if (compareAndSet(prev, next)) return next
        }
    }

    companion object {
        private const val PERSIST_DEBOUNCE_MS = 250L
    }
}
