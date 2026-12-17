package com.vidglass.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import com.vidglass.app.domain.model.NetworkBufferProfile

data class BufferProfileDurations(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
)

/**
 * Translates VidGlass's user-configured [NetworkBufferProfile] into concrete AndroidX Media3
 * [DefaultLoadControl] durations applied inside [VidGlassPlaybackService].
 */
object BufferProfileConfig {

    fun durationsFor(profile: NetworkBufferProfile): BufferProfileDurations = when (profile) {
        NetworkBufferProfile.Low -> BufferProfileDurations(
            minBufferMs = 5_000,
            maxBufferMs = 15_000,
            bufferForPlaybackMs = 1_500,
            bufferForPlaybackAfterRebufferMs = 2_500,
        )
        NetworkBufferProfile.Balanced -> BufferProfileDurations(
            minBufferMs = 15_000,
            maxBufferMs = 50_000,
            bufferForPlaybackMs = 2_500,
            bufferForPlaybackAfterRebufferMs = 5_000,
        )
        NetworkBufferProfile.High -> BufferProfileDurations(
            minBufferMs = 30_000,
            maxBufferMs = 120_000,
            bufferForPlaybackMs = 3_000,
            bufferForPlaybackAfterRebufferMs = 6_000,
        )
    }

    @OptIn(UnstableApi::class)
    fun buildLoadControl(profile: NetworkBufferProfile): LoadControl {
        val d = durationsFor(profile)
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                d.minBufferMs,
                d.maxBufferMs,
                d.bufferForPlaybackMs,
                d.bufferForPlaybackAfterRebufferMs,
            )
            .build()
    }
}
