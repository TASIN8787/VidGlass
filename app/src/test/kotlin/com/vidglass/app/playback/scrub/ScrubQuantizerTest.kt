package com.vidglass.app.playback.scrub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubQuantizerTest {

    @Test
    fun bucketInterval_adaptsToDurationAnd4KResolution() {
        assertEquals(500L, ScrubQuantizer.bucketIntervalMs(durationMs = 35_000L, videoWidth = 1280, videoHeight = 720))
        assertEquals(1_000L, ScrubQuantizer.bucketIntervalMs(durationMs = 300_000L, videoWidth = 1920, videoHeight = 1080))
        assertEquals(2_000L, ScrubQuantizer.bucketIntervalMs(durationMs = 1_200_000L, videoWidth = 1920, videoHeight = 1080))
        assertEquals(5_000L, ScrubQuantizer.bucketIntervalMs(durationMs = 5_400_000L, videoWidth = 1920, videoHeight = 1080))
        // 4K short video enforces >= 1s buckets to reduce codec contention
        assertEquals(1_000L, ScrubQuantizer.bucketIntervalMs(durationMs = 35_000L, videoWidth = 3840, videoHeight = 2160))
    }

    @Test
    fun quantizePosition_snapsToNearestBucketAndClampsSafeEof() {
        assertEquals(0L, ScrubQuantizer.quantizePositionMs(-500L, 35_000L, 1280, 720))
        assertEquals(10_000L, ScrubQuantizer.quantizePositionMs(10_200L, 35_000L, 1280, 720))
        assertEquals(10_500L, ScrubQuantizer.quantizePositionMs(10_300L, 35_000L, 1280, 720))
        // Near EOF stays inside safe decode range (< durationMs)
        assertEquals(34_900L, ScrubQuantizer.quantizePositionMs(35_000L, 35_000L, 1280, 720))
    }

    @Test
    fun cacheKey_isDeterministicFilesystemSafeAndOpaque() {
        val k1 = ScrubQuantizer.cacheKey("content://media/external/video/media/49@1234", 10_000L)
        val k2 = ScrubQuantizer.cacheKey("content://media/external/video/media/49@1234", 10_000L)
        val k3 = ScrubQuantizer.cacheKey("content://media/external/video/media/49@1234", 10_500L)

        assertEquals(k1, k2)
        assertNotEquals(k1, k3)
        assertEquals(32, k1.length)
        assertTrue(k1.all { it in '0'..'9' || it in 'a'..'f' })
        assertFalse(k1.contains("/"))
    }

    @Test
    fun floatingCardOffset_clampsStrictlyWithinLeftAndRightEdges() {
        val trackW = 1000f
        val cardW = 300f
        val margin = 12f

        // Far left -> clamped to margin
        assertEquals(12, ScrubQuantizer.computeFloatingCardOffsetPx(0f, trackW, cardW, margin))
        assertEquals(12, ScrubQuantizer.computeFloatingCardOffsetPx(0.05f, trackW, cardW, margin))

        // Center -> centered exactly above thumb (500 - 150 = 350)
        assertEquals(350, ScrubQuantizer.computeFloatingCardOffsetPx(0.5f, trackW, cardW, margin))

        // Far right -> clamped to 1000 - 300 - 12 = 688
        assertEquals(688, ScrubQuantizer.computeFloatingCardOffsetPx(0.95f, trackW, cardW, margin))
        assertEquals(688, ScrubQuantizer.computeFloatingCardOffsetPx(1.0f, trackW, cardW, margin))
    }
}
