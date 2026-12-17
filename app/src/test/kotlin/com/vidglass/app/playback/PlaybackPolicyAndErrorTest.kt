package com.vidglass.app.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPolicyAndErrorTest {

    @Test
    fun resumePolicy_startsAtSavedPositionWhenMiddleOfVideo() {
        val start = PlaybackResumePolicy.computeStartPositionMs(
            savedPositionMs = 45_000L,
            durationMs = 120_000L,
            resumeEnabled = true,
        )
        assertEquals(45_000L, start)
    }

    @Test
    fun resumePolicy_startsAtZeroWhenDisabledOrNearStartOrNearEnd() {
        assertEquals(
            0L,
            PlaybackResumePolicy.computeStartPositionMs(
                savedPositionMs = 45_000L,
                durationMs = 120_000L,
                resumeEnabled = false,
            ),
        )
        assertEquals(
            0L,
            PlaybackResumePolicy.computeStartPositionMs(
                savedPositionMs = 900L,
                durationMs = 120_000L,
                resumeEnabled = true,
            ),
        )
        // Near end (within 2.5s or >=97%) restarts cleanly from beginning
        assertEquals(
            0L,
            PlaybackResumePolicy.computeStartPositionMs(
                savedPositionMs = 118_500L,
                durationMs = 120_000L,
                resumeEnabled = true,
            ),
        )
    }

    @Test
    fun resumePolicy_persistedPositionClearsNearEndAndClampsSeek() {
        assertEquals(0L, PlaybackResumePolicy.computePersistedPositionMs(500L, 60_000L))
        assertEquals(25_000L, PlaybackResumePolicy.computePersistedPositionMs(25_000L, 60_000L))
        assertEquals(0L, PlaybackResumePolicy.computePersistedPositionMs(58_800L, 60_000L))

        assertEquals(0L, PlaybackResumePolicy.clampSeekTarget(5_000L, -10_000L, 60_000L))
        assertEquals(60_000L, PlaybackResumePolicy.clampSeekTarget(55_000L, 10_000L, 60_000L))
        assertEquals(32_000L, PlaybackResumePolicy.clampSeekTarget(22_000L, 10_000L, 60_000L))
    }

    @Test
    fun errorMapper_producesActionableMessagesForCommonMedia3Errors() {
        val permMsg = PlaybackErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_IO_NO_PERMISSION)
        assertTrue(permMsg.contains("Permission", ignoreCase = true))

        val missingMsg = PlaybackErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
        assertTrue(missingMsg.contains("Scan Now", ignoreCase = true))

        val codecMsg = PlaybackErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_DECODING_FAILED)
        assertTrue(codecMsg.contains("decoder", ignoreCase = true))

        val drmMsg = PlaybackErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED)
        assertTrue(drmMsg.contains("DRM", ignoreCase = true))
    }
}
