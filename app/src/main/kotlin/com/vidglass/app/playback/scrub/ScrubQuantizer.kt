package com.vidglass.app.playback.scrub

import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * Pure deterministic quantization, cache key, and floating preview card layout math for smooth
 * timeline scrubbing. Verified with JVM unit tests.
 */
object ScrubQuantizer {

    const val PREVIEW_MAX_WIDTH_PX = 240
    const val PREVIEW_MAX_HEIGHT_PX = 135

    /**
     * Selects a bucket interval proportional to duration and resolution so short clips feel
     * frame-responsive while very long or 4K videos never flood the video decoder.
     */
    fun bucketIntervalMs(durationMs: Long, videoWidth: Int = 0, videoHeight: Int = 0): Long {
        val base = when {
            durationMs <= 0L -> 1_000L
            durationMs < 120_000L -> 500L        // < 2 min: 0.5s buckets
            durationMs < 600_000L -> 1_000L      // 2–10 min: 1s buckets
            durationMs < 2_700_000L -> 2_000L    // 10–45 min: 2s buckets
            else -> 5_000L                       // > 45 min: 5s buckets
        }
        val is4K = maxOf(videoWidth, videoHeight) >= 2160
        return if (is4K) maxOf(base, 1_000L) else base
    }

    /**
     * Snaps [positionMs] to its quantized preview bucket strictly clamped inside `[0, durationMs]`.
     */
    fun quantizePositionMs(
        positionMs: Long,
        durationMs: Long,
        videoWidth: Int = 0,
        videoHeight: Int = 0,
    ): Long {
        if (durationMs <= 0L) return positionMs.coerceAtLeast(0L)
        val clamped = positionMs.coerceIn(0L, durationMs)
        val step = bucketIntervalMs(durationMs, videoWidth, videoHeight)
        val bucketIndex = (clamped + (step / 2L)) / step
        val quantized = bucketIndex * step
        // Keep slightly before absolute EOF so decoders always return a valid final frame
        val safeMax = (durationMs - 100L).coerceAtLeast(0L)
        return quantized.coerceIn(0L, safeMax)
    }

    /**
     * Produces a filesystem-safe deterministic cache key (SHA-256 hex prefix) so raw URIs or
     * filenames never appear on disk in cache directories.
     */
    fun cacheKey(mediaSignature: String, bucketMs: Long): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$mediaSignature::$bucketMs".toByteArray(Charsets.UTF_8))
        return buildString(32) {
            for (i in 0 until 16) {
                val b = digest[i].toInt() and 0xFF
                append(HEX_CHARS[b ushr 4])
                append(HEX_CHARS[b and 0x0F])
            }
        }
    }

    /**
     * Computes horizontal pixel offset for a floating preview card centered above the scrub thumb
     * while clamping strictly inside `[edgeMarginPx, trackWidthPx - cardWidthPx - edgeMarginPx]`.
     */
    fun computeFloatingCardOffsetPx(
        fraction: Float,
        trackWidthPx: Float,
        cardWidthPx: Float,
        edgeMarginPx: Float = 0f,
    ): Int {
        if (trackWidthPx <= 0f) return 0
        val f = fraction.coerceIn(0f, 1f)
        val thumbCenterX = f * trackWidthPx
        val desiredLeft = thumbCenterX - (cardWidthPx / 2f)
        val maxLeft = (trackWidthPx - cardWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        return desiredLeft.coerceIn(edgeMarginPx, maxLeft).roundToInt()
    }

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
}
