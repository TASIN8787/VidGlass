package com.vidglass.app.playback

import com.vidglass.app.domain.model.NetworkBufferProfile
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferProfileConfigTest {

    @Test
    fun bufferProfilesProduceValidMonotonicMedia3Durations() {
        val low = BufferProfileConfig.durationsFor(NetworkBufferProfile.Low)
        val balanced = BufferProfileConfig.durationsFor(NetworkBufferProfile.Balanced)
        val high = BufferProfileConfig.durationsFor(NetworkBufferProfile.High)

        for (d in listOf(low, balanced, high)) {
            assertTrue(d.bufferForPlaybackMs > 0)
            assertTrue(d.bufferForPlaybackAfterRebufferMs >= d.bufferForPlaybackMs)
            assertTrue(d.minBufferMs >= d.bufferForPlaybackAfterRebufferMs)
            assertTrue(d.maxBufferMs > d.minBufferMs)
        }

        assertTrue(low.maxBufferMs < balanced.maxBufferMs)
        assertTrue(balanced.maxBufferMs < high.maxBufferMs)
    }
}
