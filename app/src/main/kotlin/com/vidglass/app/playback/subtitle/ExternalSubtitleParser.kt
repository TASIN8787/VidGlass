package com.vidglass.app.playback.subtitle

import androidx.compose.runtime.Immutable

@Immutable
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/**
 * Lightweight, pure-Kotlin parser for external SubRip (`.srt`) and WebVTT (`.vtt`) subtitle files.
 * Runs off the main thread and supports exact millisecond lookup with user-configured subtitle delay.
 */
object ExternalSubtitleParser {

    private val TIME_LINE_REGEX = Regex(
        """(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{3})""",
    )
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val ASS_TAG_REGEX = Regex("""\{\\[^}]*\}""")

    fun parse(rawContent: String): List<SubtitleCue> {
        if (rawContent.isBlank()) return emptyList()
        val normalized = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val blocks = normalized.split(Regex("""\n{2,}"""))
        val cues = ArrayList<SubtitleCue>(blocks.size)

        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val header = lines.first().trim()
            if (header.startsWith("WEBVTT", ignoreCase = true) ||
                header.startsWith("NOTE", ignoreCase = true) ||
                header.startsWith("STYLE", ignoreCase = true) ||
                header.startsWith("REGION", ignoreCase = true)
            ) {
                continue
            }

            var timingLineIndex = -1
            var match: MatchResult? = null
            for (i in lines.indices) {
                val m = TIME_LINE_REGEX.find(lines[i])
                if (m != null) {
                    timingLineIndex = i
                    match = m
                    break
                }
            }
            if (timingLineIndex < 0 || match == null) continue

            val startMs = parseTimestampMs(
                hoursGroup = match.groupValues[1],
                minutes = match.groupValues[2],
                seconds = match.groupValues[3],
                millis = match.groupValues[4],
            )
            val endMs = parseTimestampMs(
                hoursGroup = match.groupValues[5],
                minutes = match.groupValues[6],
                seconds = match.groupValues[7],
                millis = match.groupValues[8],
            )
            if (endMs <= startMs) continue

            val textLines = lines.drop(timingLineIndex + 1)
                .map { cleanMarkup(it) }
                .filter { it.isNotBlank() }
            if (textLines.isEmpty()) continue

            cues.add(
                SubtitleCue(
                    startMs = startMs,
                    endMs = endMs,
                    text = textLines.joinToString("\n"),
                ),
            )
        }

        return cues.sortedBy { it.startMs }
    }

    /**
     * Finds all active subtitle lines at [playbackPositionMs] shifted by [delaySec].
     * Positive [delaySec] delays subtitles (shows them later), negative [delaySec] shows them earlier.
     */
    fun findActiveText(
        cues: List<SubtitleCue>,
        playbackPositionMs: Long,
        delaySec: Float,
    ): String? {
        if (cues.isEmpty()) return null
        val effectiveMs = playbackPositionMs - (delaySec * 1_000f).toLong()
        if (effectiveMs < 0L) return null

        // Binary search to locate first candidate whose startMs <= effectiveMs
        var lo = 0
        var hi = cues.lastIndex
        var candidateIdx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].startMs <= effectiveMs) {
                candidateIdx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        if (candidateIdx < 0) return null

        // Collect overlapping cues around candidateIdx (handles simultaneous multi-speaker lines)
        val active = ArrayList<String>(2)
        var i = candidateIdx
        while (i >= 0 && cues[i].startMs <= effectiveMs) {
            val cue = cues[i]
            if (effectiveMs in cue.startMs..cue.endMs) {
                active.add(cue.text)
            }
            // Stop scanning far backwards once cues ended > 15s earlier
            if (effectiveMs - cue.startMs > 15_000L && effectiveMs > cue.endMs) break
            i--
        }
        return if (active.isEmpty()) null else active.asReversed().joinToString("\n")
    }

    private fun parseTimestampMs(
        hoursGroup: String,
        minutes: String,
        seconds: String,
        millis: String,
    ): Long {
        val h = hoursGroup.removeSuffix(":").toLongOrNull() ?: 0L
        val m = minutes.toLongOrNull() ?: 0L
        val s = seconds.toLongOrNull() ?: 0L
        val ms = millis.toLongOrNull() ?: 0L
        return ((h * 3600L) + (m * 60L) + s) * 1000L + ms
    }

    private fun cleanMarkup(rawLine: String): String =
        rawLine
            .replace(HTML_TAG_REGEX, "")
            .replace(ASS_TAG_REGEX, "")
            .trim()
}
