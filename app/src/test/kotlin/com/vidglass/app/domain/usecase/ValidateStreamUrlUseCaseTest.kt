package com.vidglass.app.domain.usecase

import com.vidglass.app.domain.model.StreamProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidateStreamUrlUseCaseTest {

    private val validator = ValidateStreamUrlUseCase()

    @Test
    fun validHlsHttpsUrl_parsesAndSanitizesQuerySecretsForDisplayAndPersistence() {
        val result = validator("https://cdn.example.com/live/master.m3u8?quality=1080p&token=secret123&sig=abc")
        assertTrue(result is StreamUrlValidationResult.Valid)
        val valid = result as StreamUrlValidationResult.Valid
        assertEquals(StreamProtocol.Hls, valid.protocol)
        assertTrue(valid.containsRedactedSecrets)
        assertEquals("https://cdn.example.com/live/master.m3u8?...", valid.displayUrl)
        assertFalse(valid.displayUrl.contains("secret123"))
        assertEquals("https://cdn.example.com/live/master.m3u8?quality=1080p", valid.safePersistUrl)
        assertFalse(valid.safePersistUrl.contains("secret123"))
        assertFalse(valid.safePersistUrl.contains("sig="))
        assertEquals("master.m3u8", valid.suggestedTitle)
    }

    @Test
    fun validDirectMp4DashAndRtspUrls_detectProtocolCorrectly() {
        val mp4 = validator("https://storage.googleapis.com/media/BigBuckBunny.mp4") as StreamUrlValidationResult.Valid
        assertEquals(StreamProtocol.Progressive, mp4.protocol)
        assertFalse(mp4.containsRedactedSecrets)
        assertEquals("BigBuckBunny.mp4", mp4.suggestedTitle)

        val dash = validator("https://media.example.org/vod/manifest.mpd") as StreamUrlValidationResult.Valid
        assertEquals(StreamProtocol.Dash, dash.protocol)

        val rtsp = validator("rtsp://192.168.1.50:554/stream1") as StreamUrlValidationResult.Valid
        assertEquals(StreamProtocol.Rtsp, rtsp.protocol)
    }

    @Test
    fun cleartextHttpUrl_isBlockedWithHttpsUpgradeSuggestion() {
        val result = validator("http://cdn.example.com/videos/demo.mp4")
        assertTrue(result is StreamUrlValidationResult.Invalid)
        val invalid = result as StreamUrlValidationResult.Invalid
        assertTrue(invalid.reason.contains("HTTPS", ignoreCase = true))
        assertEquals("https://cdn.example.com/videos/demo.mp4", invalid.httpsSuggestion)
    }

    @Test
    fun embeddedCredentialsInUrl_areRejectedForSecurity() {
        val result = validator("https://alice:supersecret@media.example.com/stream.m3u8")
        assertTrue(result is StreamUrlValidationResult.Invalid)
        val invalid = result as StreamUrlValidationResult.Invalid
        assertTrue(invalid.reason.contains("credentials", ignoreCase = true))
    }

    @Test
    fun ftpAndDrmSubscriptionPlatforms_areRejectedHonestly_whilePublicVideoPagesValidateForResolution() {
        val ftp = validator("ftp://files.example.com/movie.mp4")
        assertTrue(ftp is StreamUrlValidationResult.Invalid)
        assertTrue((ftp as StreamUrlValidationResult.Invalid).reason.contains("FTP"))

        val netflix = validator("https://www.netflix.com/watch/81234567")
        assertTrue(netflix is StreamUrlValidationResult.Invalid)
        assertTrue((netflix as StreamUrlValidationResult.Invalid).reason.contains("DRM", ignoreCase = true))

        val dm = validator("https://www.dailymotion.com/video/xby9nze")
        assertTrue(dm is StreamUrlValidationResult.Valid)
        val dmValid = dm as StreamUrlValidationResult.Valid
        assertTrue(dmValid.requiresResolution)
        assertEquals(StreamProtocol.WebPage, dmValid.protocol)
        assertEquals("DAILYMOTION", dmValid.detectedSourceBadge)

        val archive = validator("https://archive.org/details/BigBuckBunny_124") as StreamUrlValidationResult.Valid
        assertTrue(archive.requiresResolution)
        assertEquals("ARCHIVE.ORG", archive.detectedSourceBadge)

        val yt = validator("https://www.youtube.com/watch?v=aqz-KE-bpKQ") as StreamUrlValidationResult.Valid
        assertTrue(yt.requiresResolution)
        assertEquals("YOUTUBE", yt.detectedSourceBadge)
    }

    @Test
    fun partialTypingPrefixesNeverThrow() {
        val samples = listOf(
            "http://cdn.example.com/demo.mp4",
            "https://storage.googleapis.com/media/video.mp4?token=abc",
            "rtsp://192.168.1.50:554/live",
        )
        samples.forEach { full ->
            for (len in 1..full.length) {
                val res = validator(full.substring(0, len))
                assertNotNull(res)
            }
        }
    }

    @Test
    fun blankMalformedAndDangerousSchemes_returnInvalid() {
        assertTrue(validator("   ") is StreamUrlValidationResult.Invalid)
        assertTrue(validator("not a url at all") is StreamUrlValidationResult.Invalid)
        assertTrue(validator("javascript:alert(1)") is StreamUrlValidationResult.Invalid)
        assertTrue(validator("file:///etc/passwd") is StreamUrlValidationResult.Invalid)
        assertNotNull((validator("https://") as StreamUrlValidationResult.Invalid).reason)
    }
}
