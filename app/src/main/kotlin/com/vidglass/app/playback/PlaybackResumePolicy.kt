package com.vidglass.app.playback

import android.content.pm.ActivityInfo

/**
 * Pure deterministic playback resume, seek clamping, and fullscreen orientation rules,
 * verified with JVM unit tests.
 */
object PlaybackResumePolicy {
    const val MIN_RESUME_POSITION_MS: Long = 1_500L
    const val NEAR_END_MARGIN_MS: Long = 2_500L
    const val NEAR_END_FRACTION: Double = 0.97

    /**
     * Normalizes raw encoded dimensions with container rotation metadata (90° / 270°) into
     * display-oriented width and height.
     */
    fun normalizeDisplayDimensions(
        width: Int,
        height: Int,
        rotationDegrees: Int,
    ): Pair<Int, Int> {
        val safeW = width.coerceAtLeast(0)
        val safeH = height.coerceAtLeast(0)
        val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
        return if (normalizedRotation == 90 || normalizedRotation == 270) {
            safeH to safeW
        } else {
            safeW to safeH
        }
    }

    /**
     * Returns true strictly when display-oriented video height exceeds width (e.g., 9:16 vertical).
     */
    fun isPortraitVideo(videoWidth: Int, videoHeight: Int): Boolean =
        videoWidth > 0 && videoHeight > 0 && videoHeight > videoWidth

    /**
     * Resolves the desired Android [ActivityInfo] orientation for PlayerScreen:
     * - Orientation Lock always locks the current orientation.
     * - Fullscreen on vertical/portrait videos stays in portrait (`SCREEN_ORIENTATION_SENSOR_PORTRAIT`)
     *   so vertical videos fill the tall screen edge-to-edge instead of rotating sideways.
     * - Fullscreen on landscape/square/unknown videos enters sensor landscape.
     * - Non-fullscreen returns to `SCREEN_ORIENTATION_UNSPECIFIED`.
     */
    fun resolveRequestedOrientation(
        isOrientationLocked: Boolean,
        isFullscreen: Boolean,
        videoWidth: Int,
        videoHeight: Int,
    ): Int = when {
        isOrientationLocked -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
        isFullscreen && isPortraitVideo(videoWidth, videoHeight) ->
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        isFullscreen -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    fun computeStartPositionMs(
        savedPositionMs: Long,
        durationMs: Long,
        resumeEnabled: Boolean,
    ): Long {
        if (!resumeEnabled || savedPositionMs < MIN_RESUME_POSITION_MS) return 0L
        if (durationMs > 0L) {
            val endCutoff = minOf(
                (durationMs - NEAR_END_MARGIN_MS).coerceAtLeast(0L),
                (durationMs * NEAR_END_FRACTION).toLong(),
            )
            if (savedPositionMs >= endCutoff) return 0L
            return savedPositionMs.coerceAtMost(durationMs)
        }
        return savedPositionMs
    }

    fun computePersistedPositionMs(
        currentPositionMs: Long,
        durationMs: Long,
    ): Long {
        val safePos = currentPositionMs.coerceAtLeast(0L)
        if (safePos < 1_000L) return 0L
        if (durationMs > 0L) {
            val endCutoff = minOf(
                (durationMs - NEAR_END_MARGIN_MS).coerceAtLeast(0L),
                (durationMs * NEAR_END_FRACTION).toLong(),
            )
            if (safePos >= endCutoff) return 0L
            return safePos.coerceAtMost(durationMs)
        }
        return safePos
    }

    fun clampSeekTarget(
        currentPositionMs: Long,
        deltaMs: Long,
        durationMs: Long,
    ): Long {
        val raw = currentPositionMs + deltaMs
        return if (durationMs > 0L) {
            raw.coerceIn(0L, durationMs)
        } else {
            raw.coerceAtLeast(0L)
        }
    }
}
