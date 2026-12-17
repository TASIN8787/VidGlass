package com.vidglass.app.playback

import android.content.pm.ActivityInfo
import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun displayDimensions_swapsWidthAndHeightFor90And270RotationMetadata() {
        assertEquals(2160 to 3840, PlaybackResumePolicy.normalizeDisplayDimensions(3840, 2160, 90))
        assertEquals(2160 to 3840, PlaybackResumePolicy.normalizeDisplayDimensions(3840, 2160, 270))
        assertEquals(3840 to 2160, PlaybackResumePolicy.normalizeDisplayDimensions(3840, 2160, 0))
        assertEquals(3840 to 2160, PlaybackResumePolicy.normalizeDisplayDimensions(3840, 2160, 180))
        assertEquals(1080 to 1920, PlaybackResumePolicy.normalizeDisplayDimensions(1080, 1920, 0))
    }

    @Test
    fun fullscreenOrientation_keepsPortraitVideosVerticalAndLandscapeVideosHorizontal() {
        assertTrue(PlaybackResumePolicy.isPortraitVideo(1080, 1920))
        assertTrue(PlaybackResumePolicy.isPortraitVideo(2160, 3840))
        assertFalse(PlaybackResumePolicy.isPortraitVideo(1920, 1080))
        assertFalse(PlaybackResumePolicy.isPortraitVideo(1080, 1080))
        assertFalse(PlaybackResumePolicy.isPortraitVideo(0, 0))

        // Vertical video fullscreen stays in sensor portrait
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            PlaybackResumePolicy.resolveRequestedOrientation(
                isOrientationLocked = false,
                isFullscreen = true,
                videoWidth = 1080,
                videoHeight = 1920,
            ),
        )
        // Landscape video fullscreen rotates to sensor landscape
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            PlaybackResumePolicy.resolveRequestedOrientation(
                isOrientationLocked = false,
                isFullscreen = true,
                videoWidth = 1920,
                videoHeight = 1080,
            ),
        )
        // Orientation lock always wins
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_LOCKED,
            PlaybackResumePolicy.resolveRequestedOrientation(
                isOrientationLocked = true,
                isFullscreen = true,
                videoWidth = 1080,
                videoHeight = 1920,
            ),
        )
        // Non-fullscreen leaves orientation unspecified
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            PlaybackResumePolicy.resolveRequestedOrientation(
                isOrientationLocked = false,
                isFullscreen = false,
                videoWidth = 1080,
                videoHeight = 1920,
            ),
        )
    }
}
