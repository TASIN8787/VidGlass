package com.vidglass.app.playback.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.vidglass.app.domain.model.AudioGainLimits
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Immutable thread-safe parameter snapshot transferred lock-free from UI/ViewModel thread
 * to ExoPlayer's audio rendering thread.
 */
data class AudioDspParameters(
    val volumePercent: Int = AudioGainLimits.NORMAL_PERCENT,
    val eqBandsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val superBassEnabled: Boolean = false,
    val speechBoosterEnabled: Boolean = false,
    val revision: Long = 0L,
) {
    val targetLinearGain: Float
        get() = AudioDspMath.percentToLinearGain(volumePercent)

    val hasActiveFilter: Boolean
        get() = superBassEnabled ||
            speechBoosterEnabled ||
            eqBandsDb.any { abs(it) >= 0.05f }

    val isUnityPassthrough: Boolean
        get() = volumePercent == AudioGainLimits.NORMAL_PERCENT && !hasActiveFilter
}

/**
 * Real-time AndroidX Media3 [BaseAudioProcessor] powering VidGlass's in-app audio amplifier
 * and tone-shaping pipeline:
 *
 * - Supports both [C.ENCODING_PCM_16BIT] and [C.ENCODING_PCM_FLOAT] across mono/stereo/multichannel.
 * - Amplifies decoded PCM signal from 0% (digital silence) to 400% (4.0x / +12.04 dB) with a
 *   20 ms click-free linear gain ramp to prevent sudden loudness jumps.
 * - Applies C1-continuous soft-knee limiting ([AudioDspMath.softLimit]) above 0.85 full-scale so
 *   heavily amplified audio never hard-clips or wraps 16-bit PCM.
 * - Executes 5-band RBJ biquad EQ (60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz), Super Bass (30 Hz HPF
 *   + 85 Hz +4.5 dB low-shelf), and Speech Booster (110 Hz HPF + 2.2 kHz +4.0 dB vocal presence).
 * - Zero blocking locks and zero heap allocations in [queueInput].
 */
@OptIn(UnstableApi::class)
class VidGlassAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var latestParams: AudioDspParameters = AudioDspParameters()

    @Volatile
    private var configuredActiveFormat: Boolean = false

    val isPcmPipelineActive: Boolean
        get() = configuredActiveFormat

    private var appliedRevision: Long = -1L
    private var currentLinearGain: Float = 1f
    private var rampTargetGain: Float = 1f
    private var rampStepPerFrame: Float = 0f
    private var rampRemainingFrames: Int = 0

    // Audio-thread-only biquad filter stages (allocated only inside onConfigure)
    private var eqFilters: Array<AudioDspMath.BiquadFilter> = emptyArray()
    private var superBassHpf: AudioDspMath.BiquadFilter? = null
    private var superBassShelf: AudioDspMath.BiquadFilter? = null
    private var speechHpf: AudioDspMath.BiquadFilter? = null
    private var speechPresence: AudioDspMath.BiquadFilter? = null
    private var hasAnyActiveFilter: Boolean = false

    fun updateParameters(
        volumePercent: Int,
        eqBandsDb: List<Float>,
        superBassEnabled: Boolean,
        speechBoosterEnabled: Boolean,
    ) {
        val nextRev = latestParams.revision + 1L
        val normalizedBands = List(5) { idx -> eqBandsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f) }
        latestParams = AudioDspParameters(
            volumePercent = volumePercent.coerceIn(AudioGainLimits.MIN_PERCENT, AudioGainLimits.MAX_PERCENT),
            eqBandsDb = normalizedBands,
            superBassEnabled = superBassEnabled,
            speechBoosterEnabled = speechBoosterEnabled,
            revision = nextRev,
        )
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encodingSupported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!encodingSupported || inputAudioFormat.channelCount <= 0 || inputAudioFormat.sampleRate <= 0) {
            configuredActiveFormat = false
            return AudioFormat.NOT_SET
        }

        val ch = inputAudioFormat.channelCount
        eqFilters = Array(5) { AudioDspMath.BiquadFilter(ch) }
        superBassHpf = AudioDspMath.BiquadFilter(ch)
        superBassShelf = AudioDspMath.BiquadFilter(ch)
        speechHpf = AudioDspMath.BiquadFilter(ch)
        speechPresence = AudioDspMath.BiquadFilter(ch)

        val params = latestParams
        currentLinearGain = params.targetLinearGain
        rampTargetGain = currentLinearGain
        rampRemainingFrames = 0
        rampStepPerFrame = 0f
        appliedRevision = -1L
        recomputeFilterCoefficients(params, inputAudioFormat.sampleRate)
        configuredActiveFormat = true
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        eqFilters.forEach { it.reset() }
        superBassHpf?.reset()
        superBassShelf?.reset()
        speechHpf?.reset()
        speechPresence?.reset()

        val params = latestParams
        currentLinearGain = params.targetLinearGain
        rampTargetGain = currentLinearGain
        rampRemainingFrames = 0
        rampStepPerFrame = 0f
        if (inputAudioFormat.sampleRate > 0) {
            recomputeFilterCoefficients(params, inputAudioFormat.sampleRate)
        }
    }

    override fun onReset() {
        configuredActiveFormat = false
        eqFilters = emptyArray()
        superBassHpf = null
        superBassShelf = null
        speechHpf = null
        speechPresence = null
        hasAnyActiveFilter = false
        appliedRevision = -1L
        rampRemainingFrames = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val params = latestParams
        val format = inputAudioFormat
        if (params.revision != appliedRevision) {
            syncParametersOnAudioThread(params, format.sampleRate)
        }

        val out = replaceOutputBuffer(remaining)

        // Zero-math fast path when at exact 100% unity gain, flat EQ, no effects, and no active ramp
        if (params.isUnityPassthrough && rampRemainingFrames == 0 && abs(currentLinearGain - 1f) < 1e-5f) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        // Exact digital silence fast path when muted at 0% and ramp has settled
        if (params.volumePercent == 0 && rampRemainingFrames == 0 && currentLinearGain <= 1e-6f) {
            repeat(remaining) { out.put(0.toByte()) }
            inputBuffer.position(inputBuffer.limit())
            out.flip()
            return
        }

        val channels = format.channelCount
        when (format.encoding) {
            C.ENCODING_PCM_16BIT -> processPcm16(inputBuffer, out, channels)
            C.ENCODING_PCM_FLOAT -> processPcmFloat(inputBuffer, out, channels)
            else -> out.put(inputBuffer)
        }
        out.flip()
    }

    private fun processPcm16(input: ByteBuffer, output: ByteBuffer, channels: Int) {
        val frameBytes = channels * 2
        val frameCount = input.remaining() / frameBytes
        for (frame in 0 until frameCount) {
            val gain = advanceGainForFrame()
            for (ch in 0 until channels) {
                val rawSample = input.short.toFloat() * INV_PCM_16_SCALE
                val processed = processNormalizedSample(ch, rawSample, gain)
                val quantized = (processed * PCM_16_MAX_FLOAT)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                output.putShort(quantized)
            }
        }
        // Consume any stray trailing bytes safely
        if (input.hasRemaining()) {
            output.put(input)
        }
    }

    private fun processPcmFloat(input: ByteBuffer, output: ByteBuffer, channels: Int) {
        val frameBytes = channels * 4
        val frameCount = input.remaining() / frameBytes
        for (frame in 0 until frameCount) {
            val gain = advanceGainForFrame()
            for (ch in 0 until channels) {
                val rawSample = input.float
                val processed = processNormalizedSample(ch, rawSample, gain)
                output.putFloat(processed)
            }
        }
        if (input.hasRemaining()) {
            output.put(input)
        }
    }

    private fun processNormalizedSample(channel: Int, sample: Float, gain: Float): Float {
        if (gain <= 0f) return 0f
        var x = if (sample.isFinite()) sample else 0f

        if (hasAnyActiveFilter) {
            val sbHpf = superBassHpf
            if (sbHpf != null && !sbHpf.isBypass) {
                x = sbHpf.processSample(channel, x)
            }
            val sbShelf = superBassShelf
            if (sbShelf != null && !sbShelf.isBypass) {
                x = sbShelf.processSample(channel, x)
            }
            val spHpf = speechHpf
            if (spHpf != null && !spHpf.isBypass) {
                x = spHpf.processSample(channel, x)
            }
            val spPres = speechPresence
            if (spPres != null && !spPres.isBypass) {
                x = spPres.processSample(channel, x)
            }
            val bands = eqFilters
            for (i in bands.indices) {
                val filter = bands[i]
                if (!filter.isBypass) {
                    x = filter.processSample(channel, x)
                }
            }
        }

        val amplified = x * gain
        return if (gain > 1f || hasAnyActiveFilter) {
            AudioDspMath.softLimit(amplified)
        } else {
            amplified.coerceIn(-1f, 1f)
        }
    }

    private fun advanceGainForFrame(): Float {
        if (rampRemainingFrames > 0) {
            currentLinearGain += rampStepPerFrame
            rampRemainingFrames--
            if (rampRemainingFrames == 0) {
                currentLinearGain = rampTargetGain
            }
        }
        return currentLinearGain
    }

    private fun syncParametersOnAudioThread(params: AudioDspParameters, sampleRateHz: Int) {
        recomputeFilterCoefficients(params, sampleRateHz)

        val desiredGain = params.targetLinearGain
        if (abs(desiredGain - currentLinearGain) > 1e-4f) {
            val rampFrames = ((sampleRateHz * GAIN_RAMP_MS) / 1_000).coerceAtLeast(1)
            rampTargetGain = desiredGain
            rampStepPerFrame = (desiredGain - currentLinearGain) / rampFrames.toFloat()
            rampRemainingFrames = rampFrames
        } else {
            currentLinearGain = desiredGain
            rampTargetGain = desiredGain
            rampRemainingFrames = 0
            rampStepPerFrame = 0f
        }
        appliedRevision = params.revision
    }

    private fun recomputeFilterCoefficients(params: AudioDspParameters, sampleRateHz: Int) {
        if (sampleRateHz <= 0 || eqFilters.size != 5) {
            hasAnyActiveFilter = false
            return
        }

        val freqs = AudioDspMath.EQ_CENTER_FREQUENCIES_HZ
        eqFilters[0].setCoefficients(AudioDspMath.lowShelf(sampleRateHz, freqs[0], params.eqBandsDb[0], q = 0.707f))
        eqFilters[1].setCoefficients(AudioDspMath.peakingEq(sampleRateHz, freqs[1], params.eqBandsDb[1], q = 1.1f))
        eqFilters[2].setCoefficients(AudioDspMath.peakingEq(sampleRateHz, freqs[2], params.eqBandsDb[2], q = 1.1f))
        eqFilters[3].setCoefficients(AudioDspMath.peakingEq(sampleRateHz, freqs[3], params.eqBandsDb[3], q = 1.1f))
        eqFilters[4].setCoefficients(AudioDspMath.highShelf(sampleRateHz, freqs[4], params.eqBandsDb[4], q = 0.707f))

        if (params.superBassEnabled) {
            superBassHpf?.setCoefficients(AudioDspMath.highPass(sampleRateHz, SUPER_BASS_HPF_HZ, q = 0.707f))
            superBassShelf?.setCoefficients(
                AudioDspMath.lowShelf(sampleRateHz, SUPER_BASS_SHELF_HZ, SUPER_BASS_GAIN_DB, q = 0.75f),
            )
        } else {
            superBassHpf?.setCoefficients(AudioDspMath.BiquadCoefficients.IDENTITY)
            superBassShelf?.setCoefficients(AudioDspMath.BiquadCoefficients.IDENTITY)
        }

        if (params.speechBoosterEnabled) {
            speechHpf?.setCoefficients(AudioDspMath.highPass(sampleRateHz, SPEECH_HPF_HZ, q = 0.707f))
            speechPresence?.setCoefficients(
                AudioDspMath.peakingEq(sampleRateHz, SPEECH_PRESENCE_HZ, SPEECH_PRESENCE_GAIN_DB, q = 0.9f),
            )
        } else {
            speechHpf?.setCoefficients(AudioDspMath.BiquadCoefficients.IDENTITY)
            speechPresence?.setCoefficients(AudioDspMath.BiquadCoefficients.IDENTITY)
        }

        hasAnyActiveFilter = params.hasActiveFilter
    }

    companion object {
        private const val GAIN_RAMP_MS = 20
        private const val INV_PCM_16_SCALE = 1f / 32768f
        private const val PCM_16_MAX_FLOAT = 32767f

        private const val SUPER_BASS_HPF_HZ = 30f
        private const val SUPER_BASS_SHELF_HZ = 85f
        private const val SUPER_BASS_GAIN_DB = 4.5f

        private const val SPEECH_HPF_HZ = 110f
        private const val SPEECH_PRESENCE_HZ = 2_200f
        private const val SPEECH_PRESENCE_GAIN_DB = 4.0f
    }
}
