package com.vidglass.app.playback.stream

import com.vidglass.app.domain.model.StreamProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class PublicStreamResolverTest {

    @Test
    fun dailymotionExtractor_extractsIdsAndParsesAutoHlsManifest() {
        assertEquals("xby9nze", PublicStreamResolver.extractDailymotionVideoId(URI("https://www.dailymotion.com/video/xby9nze")))
        assertEquals("xby9nze", PublicStreamResolver.extractDailymotionVideoId(URI("https://dai.ly/xby9nze")))
        assertEquals("xby9nze", PublicStreamResolver.extractDailymotionVideoId(URI("https://geo.dailymotion.com/player.html?video=xby9nze")))

        val sampleJson = """
            {
              "title": "Empty Parachute, Empty Love(DUBBED)",
              "qualities": {
                "auto": [
                  {
                    "type": "application/x-mpegURL",
                    "url": "https://cdndirector.dailymotion.com/cdn/manifest/video/xby9nze.m3u8?sec=demo"
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed = PublicStreamResolver.parseDailymotionMetadataJson(sampleJson)
        assertNotNull(parsed)
        assertEquals("Empty Parachute, Empty Love(DUBBED)", parsed!!.title)
        assertEquals(StreamProtocol.Hls, parsed.protocol)
        assertTrue(parsed.playbackUrl!!.contains("xby9nze.m3u8"))
        assertNull(parsed.errorMessage)
    }

    @Test
    fun dailymotionExtractor_surfacesGeoOrDeletedErrorHonestly() {
        val errorJson = """{"error":{"type":"geo_restriction","raw_message":"This video is not available in your region."}}"""
        val parsed = PublicStreamResolver.parseDailymotionMetadataJson(errorJson)
        assertNotNull(parsed)
        assertNull(parsed!!.playbackUrl)
        assertTrue(parsed.errorMessage!!.contains("region", ignoreCase = true))
    }

    @Test
    fun archiveAndStreamableParsers_selectBestDirectMp4() {
        assertEquals("BigBuckBunny_124", PublicStreamResolver.extractArchiveIdentifier(URI("https://archive.org/details/BigBuckBunny_124")))
        val archiveJson = """
            {
              "metadata": { "title": "Big Buck Bunny" },
              "files": [
                { "name": "thumb.jpg", "size": "12000" },
                { "name": "Content/big buck bunny.mp4", "size": "45000000", "source": "original" }
              ]
            }
        """.trimIndent()
        val archiveRes = PublicStreamResolver.parseArchiveMetadataJson("BigBuckBunny_124", archiveJson)
        assertNotNull(archiveRes)
        assertEquals("Big Buck Bunny", archiveRes!!.resolvedTitle)
        assertEquals("https://archive.org/download/BigBuckBunny_124/Content/big%20buck%20bunny.mp4", archiveRes.playbackUrl)

        assertEquals("abc123", PublicStreamResolver.extractStreamableCode(URI("https://streamable.com/abc123")))
        val streamableJson = """{"title":"Demo Clip","files":{"mp4":{"url":"//cdn.streamable.com/video/mp4/abc123.mp4"}}}"""
        val streamableRes = PublicStreamResolver.parseStreamableJson(streamableJson)
        assertNotNull(streamableRes)
        assertEquals("https://cdn.streamable.com/video/mp4/abc123.mp4", streamableRes!!.playbackUrl)
    }

    @Test
    fun youtubeParser_handlesDirectHlsAndRejectsLoginOrCipheredHonestly() {
        assertEquals("aqz-KE-bpKQ", PublicStreamResolver.extractYouTubeVideoId(URI("https://www.youtube.com/watch?v=aqz-KE-bpKQ")))
        assertEquals("aqz-KE-bpKQ", PublicStreamResolver.extractYouTubeVideoId(URI("https://youtu.be/aqz-KE-bpKQ")))
        assertEquals("aqz-KE-bpKQ", PublicStreamResolver.extractYouTubeVideoId(URI("https://youtube.com/shorts/aqz-KE-bpKQ")))

        val okHls = """
            {
              "playabilityStatus": { "status": "OK" },
              "videoDetails": { "title": "Live Test" },
              "streamingData": { "hlsManifestUrl": "https://manifest.googlevideo.com/api/manifest/hls_variant/live.m3u8" }
            }
        """.trimIndent()
        val okRes = PublicStreamResolver.parseYouTubePlayerJson(okHls)
        assertTrue(okRes is StreamResolutionResult.Success)
        assertEquals(StreamProtocol.Hls, (okRes as StreamResolutionResult.Success).resolvedProtocol)

        val botBlocked = """{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you're not a bot"}}"""
        val blockedRes = PublicStreamResolver.parseYouTubePlayerJson(botBlocked)
        assertTrue(blockedRes is StreamResolutionResult.Failure)
        assertTrue((blockedRes as StreamResolutionResult.Failure).userMessage.contains("not a bot", ignoreCase = true))
    }

    @Test
    fun genericHtmlExtractor_findsVideoSourceOpenGraphJsonLdAndEmbeds() {
        val htmlVideo = """<html><head><title>Ocean Clip</title></head><body><video><source src="/media/ocean.mp4" type="video/mp4"></video></body></html>"""
        val res1 = PublicStreamResolver.extractDirectStreamsFromHtml(htmlVideo, "https://videos.example.org/watch/1")
        assertNotNull(res1)
        assertEquals("https://videos.example.org/media/ocean.mp4", res1!!.first)
        assertEquals(StreamProtocol.Progressive, res1.second)
        assertEquals("Ocean Clip", PublicStreamResolver.extractHtmlTitle(htmlVideo))

        val ogHtml = """<meta property="og:video:secure_url" content="https://cdn.example.org/hls/live.m3u8?q=hd" />"""
        val res2 = PublicStreamResolver.extractDirectStreamsFromHtml(ogHtml, "https://example.org/post")
        assertNotNull(res2)
        assertEquals(StreamProtocol.Hls, res2!!.second)

        val iframeHtml = """<iframe src="https://geo.dailymotion.com/player.html?video=xby9nze"></iframe>"""
        assertEquals(
            "https://geo.dailymotion.com/player.html?video=xby9nze",
            PublicStreamResolver.extractEmbedIframeUrl(iframeHtml, "https://blog.example.org/article"),
        )
    }

    @Test
    fun hlsMasterPlaylist_selectsHighestBandwidthVariant() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=460560,RESOLUTION=360x640,NAME="380"
            https://vod3.cf.dmcdn.net/low.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2149280,RESOLUTION=720x1280,NAME="720"
            https://vod3.cf.dmcdn.net/high.m3u8
        """.trimIndent()
        val chosen = PublicStreamResolver.selectBestHlsVariantUrl(
            masterPlaylist = master,
            masterUrl = "https://cdndirector.dailymotion.com/cdn/manifest/video/xby9nze.m3u8",
        )
        assertEquals("https://vod3.cf.dmcdn.net/high.m3u8", chosen)
    }
}
