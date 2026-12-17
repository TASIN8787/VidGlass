package com.vidglass.app.playback.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalSubtitleParserTest {

    @Test
    fun parsesStandardSrtWithMarkupStrippingAndExactDelayShift() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            <i>Welcome to</i> <b>VidGlass</b>

            2
            00:00:05,000 --> 00:00:08,200
            {\an8}Second cue line one
            Second cue line two
        """.trimIndent()

        val cues = ExternalSubtitleParser.parse(srt)
        assertEquals(2, cues.size)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(3_500L, cues[0].endMs)
        assertEquals("Welcome to VidGlass", cues[0].text)
        assertEquals("Second cue line one\nSecond cue line two", cues[1].text)

        // Zero delay lookup
        assertNull(ExternalSubtitleParser.findActiveText(cues, 500L, 0.0f))
        assertEquals("Welcome to VidGlass", ExternalSubtitleParser.findActiveText(cues, 2_000L, 0.0f))
        assertNull(ExternalSubtitleParser.findActiveText(cues, 4_000L, 0.0f))

        // Positive delay (+1.0s): cue originally at 1.0..3.5s now appears at 2.0..4.5s
        assertNull(ExternalSubtitleParser.findActiveText(cues, 1_500L, 1.0f))
        assertEquals("Welcome to VidGlass", ExternalSubtitleParser.findActiveText(cues, 4_000L, 1.0f))

        // Negative delay (-1.0s): cue originally at 5.0..8.2s now appears at 4.0..7.2s
        assertEquals("Second cue line one\nSecond cue line two", ExternalSubtitleParser.findActiveText(cues, 4_200L, -1.0f))
    }

    @Test
    fun parsesWebVttShortAndLongTimestampsAndIgnoresHeaderNotes() {
        val vtt = """
            WEBVTT

            NOTE This is a comment block that must be ignored

            00:02.500 --> 00:05.000 align:center
            Short MM:SS WebVTT cue

            01:00:10.100 --> 01:00:12.900
            Long HH:MM:SS WebVTT cue
        """.trimIndent()

        val cues = ExternalSubtitleParser.parse(vtt)
        assertEquals(2, cues.size)
        assertEquals(2_500L, cues[0].startMs)
        assertEquals("Short MM:SS WebVTT cue", cues[0].text)
        assertEquals(3_610_100L, cues[1].startMs)
        assertEquals("Long HH:MM:SS WebVTT cue", ExternalSubtitleParser.findActiveText(cues, 3_611_000L, 0f))
    }

    @Test
    fun blankOrMalformedSubtitleInputReturnsEmptySafely() {
        assertTrue(ExternalSubtitleParser.parse("").isEmpty())
        assertTrue(ExternalSubtitleParser.parse("not a subtitle file").isEmpty())
        assertNull(ExternalSubtitleParser.findActiveText(emptyList(), 1_000L, 0f))
    }
}
