package com.vidglass.app.playback

/**
 * Pure deterministic playback resume and seek clamping rules, verified with JVM unit tests.
 */
object PlaybackResumePolicy {
    const val MIN_RESUME_POSITION_MS: Long = 1_500L
    const val NEAR_END_MARGIN_MS: Long = 2_500L
    const val NEAR_END_FRACTION: Double = 0.97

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
