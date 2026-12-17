package com.vidglass.app.playback.audio

import com.vidglass.app.domain.model.AudioGainLimits
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure-Kotlin audio DSP math primitives used by [VidGlassAudioProcessor]:
 * - Consistent 0–400% app-level linear gain mapping (100% = 1.0x / 0.0 dB, 400% = 4.0x / +12.04 dB).
 * - C1-continuous soft-knee hyperbolic-tangent limiter keeping output strictly inside [-0.995, +0.995].
 * - Robert Bristow-Johnson (RBJ) Audio EQ Cookbook 2nd-order biquad filters (peaking, low-shelf,
 *   high-shelf, and Butterworth high-pass) with Nyquist clamping and denormal flushing.
 */
object AudioDspMath {

    /** 5-band graphic EQ center frequencies matching Screen 04 UI labels. */
    val EQ_CENTER_FREQUENCIES_HZ: FloatArray = floatArrayOf(60f, 230f, 910f, 3_600f, 14_000f)

    /** Soft-knee limiter threshold: signals within [-0.85, +0.85] pass with zero harmonic coloring. */
    const val LIMITER_KNEE: Float = 0.85f

    /** Maximum peak magnitude allowed out of the soft-knee limiter (< 1.0 to avoid DAC inter-sample clipping). */
    const val LIMITER_CEILING: Float = 0.995f

    private const val LIMITER_HEADROOM: Float = LIMITER_CEILING - LIMITER_KNEE
    private const val DENORMAL_EPSILON: Float = 1e-20f

    /** Maps percentage [0..400] to linear amplitude multiplier [0.0..4.0]. */
    fun percentToLinearGain(percent: Int): Float = AudioGainLimits.toLinearGain(percent)

    /** Formats gain percentage into an honest decibel label (e.g. "Muted", "0.0 dB", "+12.0 dB"). */
    fun formatGainDb(percent: Int): String {
        val clamped = percent.coerceIn(AudioGainLimits.MIN_PERCENT, AudioGainLimits.MAX_PERCENT)
        if (clamped == 0) return "Muted"
        if (clamped == AudioGainLimits.NORMAL_PERCENT) return "0.0 dB"
        val db = 20.0 * log10(clamped / 100.0)
        return String.format(java.util.Locale.US, "%+.1f dB", db)
    }

    /**
     * C1-smooth soft-knee limiter:
     * - |x| <= 0.85 -> exact passthrough y = x (unity slope = 1.0)
     * - |x| >  0.85 -> y = sign(x) * (0.85 + 0.145 * tanh((|x| - 0.85) / 0.145))
     * Guarantees |y| <= 0.995 for all finite inputs and 0.0 for NaN/Inf.
     */
    fun softLimit(sample: Float): Float {
        if (!sample.isFinite()) return 0f
        val mag = abs(sample)
        if (mag <= LIMITER_KNEE) return sample
        val excess = mag - LIMITER_KNEE
        val compressed = LIMITER_KNEE + LIMITER_HEADROOM * tanh((excess / LIMITER_HEADROOM).toDouble()).toFloat()
        return sample.sign * compressed.coerceAtMost(LIMITER_CEILING)
    }

    /** Immutable normalized biquad coefficients (Direct Form II Transposed). */
    data class BiquadCoefficients(
        val b0: Float = 1f,
        val b1: Float = 0f,
        val b2: Float = 0f,
        val a1: Float = 0f,
        val a2: Float = 0f,
        val isBypass: Boolean = true,
    ) {
        companion object {
            val IDENTITY = BiquadCoefficients()
        }
    }

    /** Stateful multi-channel Direct Form II Transposed biquad filter. */
    class BiquadFilter(channelCount: Int) {
        private var coeffs: BiquadCoefficients = BiquadCoefficients.IDENTITY
        private val z1 = FloatArray(channelCount.coerceAtLeast(1))
        private val z2 = FloatArray(channelCount.coerceAtLeast(1))

        fun setCoefficients(newCoeffs: BiquadCoefficients) {
            coeffs = newCoeffs
        }

        val isBypass: Boolean
            get() = coeffs.isBypass

        fun reset() {
            z1.fill(0f)
            z2.fill(0f)
        }

        fun processSample(channel: Int, input: Float): Float {
            val c = coeffs
            if (c.isBypass) return input
            val x = if (input.isFinite()) input else 0f
            val y = c.b0 * x + z1[channel]
            var nextZ1 = c.b1 * x - c.a1 * y + z2[channel]
            var nextZ2 = c.b2 * x - c.a2 * y
            if (abs(nextZ1) < DENORMAL_EPSILON) nextZ1 = 0f
            if (abs(nextZ2) < DENORMAL_EPSILON) nextZ2 = 0f
            z1[channel] = if (nextZ1.isFinite()) nextZ1 else 0f
            z2[channel] = if (nextZ2.isFinite()) nextZ2 else 0f
            return if (y.isFinite()) y else 0f
        }
    }

    /** RBJ Peaking EQ biquad coefficients. */
    fun peakingEq(sampleRateHz: Int, freqHz: Float, gainDb: Float, q: Float = 1.1f): BiquadCoefficients {
        if (abs(gainDb) < 0.05f || sampleRateHz <= 0) return BiquadCoefficients.IDENTITY
        val safeFreq = clampFrequency(freqHz, sampleRateHz)
        val a = 10.0.pow(gainDb.coerceIn(-12f, 12f) / 40.0)
        val w0 = 2.0 * PI * safeFreq / sampleRateHz
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q.coerceAtLeast(0.2f))

        val b0 = 1.0 + alpha * a
        val b1 = -2.0 * cosW0
        val b2 = 1.0 - alpha * a
        val a0 = 1.0 + alpha / a
        val a1 = -2.0 * cosW0
        val a2 = 1.0 - alpha / a
        return normalize(b0, b1, b2, a0, a1, a2)
    }

    /** RBJ Low-Shelf biquad coefficients (used for 60 Hz band & Super Bass). */
    fun lowShelf(sampleRateHz: Int, freqHz: Float, gainDb: Float, q: Float = 0.707f): BiquadCoefficients {
        if (abs(gainDb) < 0.05f || sampleRateHz <= 0) return BiquadCoefficients.IDENTITY
        val safeFreq = clampFrequency(freqHz, sampleRateHz)
        val a = 10.0.pow(gainDb.coerceIn(-12f, 12f) / 40.0)
        val w0 = 2.0 * PI * safeFreq / sampleRateHz
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q.coerceAtLeast(0.2f))
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        val b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
        val b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
        val b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
        val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
        val a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
        val a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
        return normalize(b0, b1, b2, a0, a1, a2)
    }

    /** RBJ High-Shelf biquad coefficients (used for 14 kHz band). */
    fun highShelf(sampleRateHz: Int, freqHz: Float, gainDb: Float, q: Float = 0.707f): BiquadCoefficients {
        if (abs(gainDb) < 0.05f || sampleRateHz <= 0) return BiquadCoefficients.IDENTITY
        val safeFreq = clampFrequency(freqHz, sampleRateHz)
        val a = 10.0.pow(gainDb.coerceIn(-12f, 12f) / 40.0)
        val w0 = 2.0 * PI * safeFreq / sampleRateHz
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q.coerceAtLeast(0.2f))
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        val b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
        val b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
        val b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
        val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
        val a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
        val a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
        return normalize(b0, b1, b2, a0, a1, a2)
    }

    /** RBJ 2nd-order High-Pass filter (sub-sonic protection for Super Bass & rumble cut for Speech). */
    fun highPass(sampleRateHz: Int, cutoffHz: Float, q: Float = 0.707f): BiquadCoefficients {
        if (sampleRateHz <= 0) return BiquadCoefficients.IDENTITY
        val safeFreq = clampFrequency(cutoffHz, sampleRateHz)
        val w0 = 2.0 * PI * safeFreq / sampleRateHz
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q.coerceAtLeast(0.2f))

        val b0 = (1.0 + cosW0) / 2.0
        val b1 = -(1.0 + cosW0)
        val b2 = (1.0 + cosW0) / 2.0
        val a0 = 1.0 + alpha
        val a1 = -2.0 * cosW0
        val a2 = 1.0 - alpha
        return normalize(b0, b1, b2, a0, a1, a2)
    }

    private fun clampFrequency(freqHz: Float, sampleRateHz: Int): Double {
        val nyquistSafe = (sampleRateHz * 0.45).coerceAtLeast(100.0)
        return freqHz.toDouble().coerceIn(20.0, nyquistSafe)
    }

    private fun normalize(
        b0: Double,
        b1: Double,
        b2: Double,
        a0: Double,
        a1: Double,
        a2: Double,
    ): BiquadCoefficients {
        if (!a0.isFinite() || abs(a0) < 1e-12) return BiquadCoefficients.IDENTITY
        return BiquadCoefficients(
            b0 = (b0 / a0).toFloat(),
            b1 = (b1 / a0).toFloat(),
            b2 = (b2 / a0).toFloat(),
            a1 = (a1 / a0).toFloat(),
            a2 = (a2 / a0).toFloat(),
            isBypass = false,
        )
    }
}
