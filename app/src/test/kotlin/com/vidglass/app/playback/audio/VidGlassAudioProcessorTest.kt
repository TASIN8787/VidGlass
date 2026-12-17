package com.vidglass.app.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class VidGlassAudioProcessorTest {

    @Test
    fun gainMappingAndDecibelLabelsMatchLinearSpecification() {
        assertEquals(0.0f, AudioDspMath.percentToLinearGain(0), 1e-6f)
        assertEquals(0.5f, AudioDspMath.percentToLinearGain(50), 1e-6f)
        assertEquals(1.0f, AudioDspMath.percentToLinearGain(100), 1e-6f)
        assertEquals(1.5f, AudioDspMath.percentToLinearGain(150), 1e-6f)
        assertEquals(2.0f, AudioDspMath.percentToLinearGain(200), 1e-6f)
        assertEquals(3.0f, AudioDspMath.percentToLinearGain(300), 1e-6f)
        assertEquals(4.0f, AudioDspMath.percentToLinearGain(400), 1e-6f)

        assertEquals("Muted", AudioDspMath.formatGainDb(0))
        assertEquals("-6.0 dB", AudioDspMath.formatGainDb(50))
        assertEquals("0.0 dB", AudioDspMath.formatGainDb(100))
        assertEquals("+6.0 dB", AudioDspMath.formatGainDb(200))
        assertEquals("+12.0 dB", AudioDspMath.formatGainDb(400))
    }

    @Test
    fun softLimiterIsTransparentBelowKneeAndBoundedAboveKnee() {
        // Below knee (0.85): 100% transparent passthrough
        val belowKneeValues = floatArrayOf(-0.85f, -0.5f, -0.1f, 0f, 0.25f, 0.85f)
        for (v in belowKneeValues) {
            assertEquals(v, AudioDspMath.softLimit(v), 1e-6f)
        }

        // Extreme overload (400% + EQ boost): strictly monotonic and bounded inside [-0.995, +0.995]
        val extremePositive = AudioDspMath.softLimit(12.0f)
        val extremeNegative = AudioDspMath.softLimit(-12.0f)
        assertTrue(extremePositive > 0.99f && extremePositive <= AudioDspMath.LIMITER_CEILING)
        assertTrue(extremeNegative < -0.99f && extremeNegative >= -AudioDspMath.LIMITER_CEILING)
        assertTrue(AudioDspMath.softLimit(2.0f) > AudioDspMath.softLimit(1.2f))

        // NaN / Infinity safety
        assertEquals(0f, AudioDspMath.softLimit(Float.NaN), 1e-6f)
        assertEquals(0f, AudioDspMath.softLimit(Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(0f, AudioDspMath.softLimit(Float.NEGATIVE_INFINITY), 1e-6f)
    }

    @Test
    fun muteZeroPercentProducesExactDigitalSilencePcm16AndFloat() {
        // PCM 16-bit
        val proc16 = VidGlassAudioProcessor()
        proc16.updateParameters(volumePercent = 0, eqBandsDb = flatBands(), superBassEnabled = false, speechBoosterEnabled = false)
        proc16.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        proc16.flush(StreamMetadata.DEFAULT)

        val input16 = makeSinePcm16Buffer(frames = 256, channels = 2, sampleRate = 48_000, freqHz = 440f, amplitude = 0.5f)
        proc16.queueInput(input16)
        val out16 = readShorts(proc16.output)
        assertEquals(512, out16.size)
        assertTrue("All PCM_16BIT samples at 0% must be exact 0", out16.all { it == 0.toShort() })

        // PCM Float
        val procFloat = VidGlassAudioProcessor()
        procFloat.updateParameters(volumePercent = 0, eqBandsDb = flatBands(), superBassEnabled = false, speechBoosterEnabled = false)
        procFloat.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        procFloat.flush(StreamMetadata.DEFAULT)

        val inputFloat = makeSinePcmFloatBuffer(frames = 256, channels = 2, sampleRate = 48_000, freqHz = 440f, amplitude = 0.5f)
        procFloat.queueInput(inputFloat)
        val outFloat = readFloats(procFloat.output)
        assertEquals(512, outFloat.size)
        assertTrue("All PCM_FLOAT samples at 0% must be exact 0f", outFloat.all { it == 0f })
    }

    @Test
    fun unity50Percent200PercentAnd400PercentGainScalingPcm16() {
        val sampleRate = 48_000
        val baseAmplitude = 0.10f // Small enough that 4.0x (=0.40) stays below 0.85 limiter knee for exact linear check

        val rms50 = processAndMeasureRms(50, baseAmplitude, sampleRate)
        val rms100 = processAndMeasureRms(100, baseAmplitude, sampleRate)
        val rms200 = processAndMeasureRms(200, baseAmplitude, sampleRate)
        val rms400 = processAndMeasureRms(400, baseAmplitude, sampleRate)

        assertEquals(0.5, rms50 / rms100, 0.02)
        assertEquals(2.0, rms200 / rms100, 0.02)
        assertEquals(4.0, rms400 / rms100, 0.02)
    }

    @Test
    fun fourHundredPercentFullScaleSineNeverClipsOrWrapsPcm16() {
        val proc = VidGlassAudioProcessor()
        proc.updateParameters(
            volumePercent = 400,
            eqBandsDb = listOf(12f, 6f, 0f, 6f, 12f),
            superBassEnabled = true,
            speechBoosterEnabled = true,
        )
        proc.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        proc.flush(StreamMetadata.DEFAULT)

        val input = makeSinePcm16Buffer(frames = 2048, channels = 2, sampleRate = 48_000, freqHz = 440f, amplitude = 0.90f)
        proc.queueInput(input)
        val out = readShorts(proc.output)
        assertEquals(4096, out.size)

        // Verify peak magnitude stays strictly inside soft limiter ceiling (<= 0.995 * 32767 = 32603)
        val maxAbs = out.maxOf { abs(it.toInt()) }
        assertTrue("Expected boosted high-level output > 29000, got $maxAbs", maxAbs > 29_000)
        assertTrue("Soft limiter must cap peaks <= 32610 (no hard clipping), got $maxAbs", maxAbs <= 32_610)
    }

    @Test
    fun midPlaybackGainJumpRampsSmoothlyOver20MsWithoutDiscontinuity() {
        val sampleRate = 48_000 // 20 ms = 960 frames
        val proc = VidGlassAudioProcessor()
        proc.updateParameters(volumePercent = 100, eqBandsDb = flatBands(), superBassEnabled = false, speechBoosterEnabled = false)
        proc.configure(AudioFormat(sampleRate, 1, C.ENCODING_PCM_FLOAT))
        proc.flush(StreamMetadata.DEFAULT)

        // Prime at 100%
        proc.queueInput(makeConstantFloatBuffer(frames = 64, channels = 1, value = 0.1f))
        readFloats(proc.output)

        // Now jump to 400% mid-stream (without flush!)
        proc.updateParameters(volumePercent = 400, eqBandsDb = flatBands(), superBassEnabled = false, speechBoosterEnabled = false)
        proc.queueInput(makeConstantFloatBuffer(frames = 1_200, channels = 1, value = 0.1f))
        val ramped = readFloats(proc.output)

        // First sample must start right near 0.10 (unity), NOT jump immediately to 0.40
        assertTrue("First sample should ramp smoothly from 0.10, got ${ramped.first()}", ramped.first() < 0.11f)
        // Mid-ramp (~frame 480) should be right around 0.25
        assertEquals(0.25f, ramped[480], 0.015f)
        // After 20ms (frame 1000+), should have converged exactly to 0.40 (4.0x)
        assertEquals(0.40f, ramped[1_050], 0.005f)

        // Verify monotonic non-decreasing ramp with tiny max step between adjacent frames
        var maxStep = 0f
        for (i in 1 until ramped.size) {
            assertTrue(ramped[i] >= ramped[i - 1] - 1e-5f)
            maxStep = maxOf(maxStep, abs(ramped[i] - ramped[i - 1]))
        }
        assertTrue("Max frame-to-frame step should be tiny (< 0.001), got $maxStep", maxStep < 0.001f)
    }

    @Test
    fun fiveBandEqSuperBassAndSpeechBoosterShapeExpectedFrequenciesAndStayStable() {
        val sampleRate = 48_000

        // 1. 60 Hz low-shelf +10 dB: ~+5 dB (~1.78x) at 60 Hz corner, >2.4x at 35 Hz, ~1.0x at 3.6 kHz
        val bassBoost60 = measureFilteredToneRms(
            freqHz = 60f,
            eqBands = listOf(10f, 0f, 0f, 0f, 0f),
            superBass = false,
            speech = false,
            sampleRate = sampleRate,
        )
        val flat60 = measureFilteredToneRms(60f, flatBands(), false, false, sampleRate)
        val bassBoost35 = measureFilteredToneRms(35f, listOf(10f, 0f, 0f, 0f, 0f), false, false, sampleRate)
        val flat35 = measureFilteredToneRms(35f, flatBands(), false, false, sampleRate)
        val bassBoostHigh = measureFilteredToneRms(3_600f, listOf(10f, 0f, 0f, 0f, 0f), false, false, sampleRate)
        val flatHigh = measureFilteredToneRms(3_600f, flatBands(), false, false, sampleRate)
        assertTrue("60Hz +10dB shelf should boost 60Hz midpoint > 1.65x (was ${bassBoost60 / flat60})", bassBoost60 / flat60 > 1.65)
        assertTrue("60Hz +10dB shelf should boost 35Hz sub-bass > 2.4x (was ${bassBoost35 / flat35})", bassBoost35 / flat35 > 2.4)
        assertEquals(1.0, bassBoostHigh / flatHigh, 0.05)

        // 2. Speech Booster (+4 dB @ 2.2 kHz, 110 Hz HPF) boosts 2.2 kHz and attenuates 50 Hz rumble
        val speechAt2200 = measureFilteredToneRms(2_200f, flatBands(), false, true, sampleRate)
        val flatAt2200 = measureFilteredToneRms(2_200f, flatBands(), false, false, sampleRate)
        val speechAt50 = measureFilteredToneRms(50f, flatBands(), false, true, sampleRate)
        val flatAt50 = measureFilteredToneRms(50f, flatBands(), false, false, sampleRate)
        assertTrue("Speech booster should lift 2.2kHz (>1.35x), got ${speechAt2200 / flatAt2200}", speechAt2200 / flatAt2200 > 1.35)
        assertTrue("Speech booster HPF should cut 50Hz rumble (<0.45x), got ${speechAt50 / flatAt50}", speechAt50 / flatAt50 < 0.45)

        // 3. Super Bass boosts 80 Hz punch while protecting against 15 Hz sub-sonic rumble
        val superBass80 = measureFilteredToneRms(80f, flatBands(), true, false, sampleRate)
        val flat80 = measureFilteredToneRms(80f, flatBands(), false, false, sampleRate)
        assertTrue("Super Bass should lift 80Hz (>1.3x), got ${superBass80 / flat80}", superBass80 / flat80 > 1.3)
    }

    @Test
    fun unsupportedEncodingReturnsNotSetSafely() {
        val proc = VidGlassAudioProcessor()
        val format = proc.configure(AudioFormat(48_000, 2, C.ENCODING_AC3))
        assertEquals(AudioFormat.NOT_SET, format)
        assertFalse(proc.isPcmPipelineActive)
    }

    private fun processAndMeasureRms(volumePercent: Int, amplitude: Float, sampleRate: Int): Double {
        val proc = VidGlassAudioProcessor()
        proc.updateParameters(volumePercent, flatBands(), superBassEnabled = false, speechBoosterEnabled = false)
        proc.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        proc.flush(StreamMetadata.DEFAULT)

        val input = makeSinePcm16Buffer(frames = 2048, channels = 2, sampleRate = sampleRate, freqHz = 440f, amplitude = amplitude)
        proc.queueInput(input)
        val out = readShorts(proc.output)
        var sumSq = 0.0
        for (s in out) {
            val v = s / 32768.0
            sumSq += v * v
        }
        return sqrt(sumSq / out.size)
    }

    private fun measureFilteredToneRms(
        freqHz: Float,
        eqBands: List<Float>,
        superBass: Boolean,
        speech: Boolean,
        sampleRate: Int,
    ): Double {
        val proc = VidGlassAudioProcessor()
        proc.updateParameters(100, eqBands, superBass, speech)
        proc.configure(AudioFormat(sampleRate, 1, C.ENCODING_PCM_FLOAT))
        proc.flush(StreamMetadata.DEFAULT)

        val totalFrames = 12_000 // 250ms so low-frequency biquads reach steady state
        val input = makeSinePcmFloatBuffer(totalFrames, 1, sampleRate, freqHz, amplitude = 0.15f)
        proc.queueInput(input)
        val out = readFloats(proc.output)
        assertTrue("Filter output must remain strictly finite", out.all { it.isFinite() })

        // Measure steady-state second half
        var sumSq = 0.0
        val start = totalFrames / 2
        for (i in start until totalFrames) {
            val v = out[i].toDouble()
            sumSq += v * v
        }
        return sqrt(sumSq / (totalFrames - start))
    }

    private fun makeSinePcm16Buffer(
        frames: Int,
        channels: Int,
        sampleRate: Int,
        freqHz: Float,
        amplitude: Float,
    ): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * channels * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val sample = (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude * 32767.0)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            repeat(channels) { buf.putShort(sample) }
        }
        buf.flip()
        return buf
    }

    private fun makeSinePcmFloatBuffer(
        frames: Int,
        channels: Int,
        sampleRate: Int,
        freqHz: Float,
        amplitude: Float,
    ): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * channels * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val sample = (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude).toFloat()
            repeat(channels) { buf.putFloat(sample) }
        }
        buf.flip()
        return buf
    }

    private fun makeConstantFloatBuffer(frames: Int, channels: Int, value: Float): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * channels * 4).order(ByteOrder.nativeOrder())
        repeat(frames * channels) { buf.putFloat(value) }
        buf.flip()
        return buf
    }

    private fun readShorts(buffer: ByteBuffer): ShortArray {
        val count = buffer.remaining() / 2
        val result = ShortArray(count)
        for (i in 0 until count) {
            result[i] = buffer.short
        }
        return result
    }

    private fun readFloats(buffer: ByteBuffer): FloatArray {
        val count = buffer.remaining() / 4
        val result = FloatArray(count)
        for (i in 0 until count) {
            result[i] = buffer.float
        }
        return result
    }

    private fun flatBands() = listOf(0f, 0f, 0f, 0f, 0f)
}
