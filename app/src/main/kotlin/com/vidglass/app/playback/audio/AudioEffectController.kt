package com.vidglass.app.playback.audio

import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi

/**
 * Manages the Android session-scoped [LoudnessEnhancer] effect bound strictly to ExoPlayer's
 * active `audioSessionId`.
 *
 * Guarantees:
 * - Never attaches to global session `0` or [C.AUDIO_SESSION_ID_UNSET].
 * - Safely releases and re-attaches when ExoPlayer reports a new `audioSessionId`.
 * - Probes hardware/framework effect availability honestly and reports runtime attach failures
 *   without throwing or falsely showing the effect as active.
 */
@OptIn(UnstableApi::class)
class AudioEffectController(
    private val onAvailabilityChanged: (available: Boolean, statusNote: String?) -> Unit,
) {
    private var activeSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var desiredEnabled: Boolean = false
    private var effectSupportedByFramework: Boolean = probeFrameworkSupport()

    val isFrameworkSupported: Boolean
        get() = effectSupportedByFramework

    @Synchronized
    fun onAudioSessionIdChanged(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) {
            releaseCurrentEffectOnly()
            activeSessionId = C.AUDIO_SESSION_ID_UNSET
            return
        }
        if (audioSessionId == activeSessionId && loudnessEnhancer != null) {
            applyDesiredStateToAttachedEffect()
            return
        }
        releaseCurrentEffectOnly()
        activeSessionId = audioSessionId
        if (desiredEnabled) {
            attachAndApplyLocked()
        }
    }

    @Synchronized
    fun setLoudnessEnhancerEnabled(enabled: Boolean): Boolean {
        desiredEnabled = enabled
        if (!effectSupportedByFramework) {
            onAvailabilityChanged(false, "Loudness Enhancer is not supported on this device")
            return false
        }
        if (!enabled) {
            runCatching {
                loudnessEnhancer?.setTargetGain(0)
                loudnessEnhancer?.enabled = false
            }
            return true
        }

        // If playback hasn't allocated an audio session yet, keep preference armed until session attaches
        if (activeSessionId == C.AUDIO_SESSION_ID_UNSET || activeSessionId == 0) {
            return true
        }
        return attachAndApplyLocked()
    }

    @Synchronized
    fun release() {
        releaseCurrentEffectOnly()
        activeSessionId = C.AUDIO_SESSION_ID_UNSET
    }

    private fun attachAndApplyLocked(): Boolean {
        if (!effectSupportedByFramework || activeSessionId == C.AUDIO_SESSION_ID_UNSET || activeSessionId == 0) {
            return false
        }
        return runCatching {
            val effect = loudnessEnhancer ?: LoudnessEnhancer(activeSessionId).also {
                loudnessEnhancer = it
            }
            effect.setTargetGain(if (desiredEnabled) TARGET_LOUDNESS_GAIN_MB else 0)
            effect.enabled = desiredEnabled
            Log.d(TAG, "LoudnessEnhancer attached to session=$activeSessionId enabled=$desiredEnabled gainMb=${if (desiredEnabled) TARGET_LOUDNESS_GAIN_MB else 0}")
            onAvailabilityChanged(true, null)
            true
        }.getOrElse { err ->
            Log.w(TAG, "LoudnessEnhancer unavailable on session=$activeSessionId: ${err.message}")
            releaseCurrentEffectOnly()
            desiredEnabled = false
            effectSupportedByFramework = false
            onAvailabilityChanged(false, "Loudness Enhancer unavailable on this device")
            false
        }
    }

    private fun applyDesiredStateToAttachedEffect() {
        val effect = loudnessEnhancer ?: return
        runCatching {
            effect.setTargetGain(if (desiredEnabled) TARGET_LOUDNESS_GAIN_MB else 0)
            effect.enabled = desiredEnabled
        }.onFailure { err ->
            Log.w(TAG, "Failed updating LoudnessEnhancer state: ${err.message}")
            releaseCurrentEffectOnly()
            desiredEnabled = false
            effectSupportedByFramework = false
            onAvailabilityChanged(false, "Loudness Enhancer unavailable on this device")
        }
    }

    private fun releaseCurrentEffectOnly() {
        val current = loudnessEnhancer ?: return
        loudnessEnhancer = null
        runCatching {
            current.enabled = false
            current.release()
        }.onFailure { err ->
            Log.d(TAG, "Ignoring LoudnessEnhancer release error: ${err.message}")
        }
    }

    private fun probeFrameworkSupport(): Boolean = runCatching {
        val descriptors = AudioEffect.queryEffects() ?: return@runCatching true
        descriptors.any { it.type == AudioEffect.EFFECT_TYPE_LOUDNESS_ENHANCER }
    }.getOrDefault(false)

    companion object {
        private const val TAG = "VidGlassAudioFx"

        /** Gentle +3.5 dB (350 mB) psychoacoustic boost complementing the primary PCM DSP limiter. */
        private const val TARGET_LOUDNESS_GAIN_MB = 350
    }
}
