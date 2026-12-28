package com.dragon.floral.data

data class LyricLine(
    val timeMs: Long?,
    val text: String,
)

data class ParsedLyrics(
    val lines: List<LyricLine>,
    val synced: Boolean,
)

object LrcParser {

    private val timestampRegex = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val wordTimingRegex = Regex("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>")
    private val metadataRegex = Regex("^\\[[a-zA-Z#]+:[^]]*]$")
    private val offsetRegex = Regex("\\[offset:\\s*([+-]?\\d+)\\s*]", RegexOption.IGNORE_CASE)

    fun parse(raw: String): ParsedLyrics? {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF")
        if (text.isBlank()) return null

        val offsetMs = offsetRegex.find(text)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val synced = ArrayList<LyricLine>()
        val plain = ArrayList<LyricLine>()

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            val stamps = timestampRegex.findAll(line).toList()
            if (stamps.isNotEmpty()) {
                val lyric = timestampRegex.replace(line, "")
                    .replace(wordTimingRegex, "")
                    .trim()
                if (lyric.isNotEmpty()) {
                    for (stamp in stamps) {
                        val time = parseTimestamp(stamp)
                        synced += LyricLine((time - offsetMs).coerceAtLeast(0L), lyric)
                    }
                }
                continue
            }

            if (metadataRegex.matches(line)) continue
            val plainLine = line.replace(wordTimingRegex, "").trim()
            if (plainLine.isNotEmpty()) plain += LyricLine(null, plainLine)
        }

        return when {
            synced.isNotEmpty() -> ParsedLyrics(synced.sortedBy { it.timeMs }, synced = true)
            plain.isNotEmpty() -> ParsedLyrics(plain, synced = false)
            else -> null
        }
    }

    /** Returns the index of the active synced line, or -1 when nothing is active. */
    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || lines.first().timeMs == null) return -1
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val time = lines[mid].timeMs
            if (time != null && time <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    private fun parseTimestamp(match: MatchResult): Long {
        val minutes = match.groupValues[1].toLongOrNull() ?: 0L
        val seconds = match.groupValues[2].toLongOrNull() ?: 0L
        val fraction = match.groupValues[3]
        val millis = when (fraction.length) {
            0 -> 0L
            1 -> (fraction.toLongOrNull() ?: 0L) * 100L
            2 -> (fraction.toLongOrNull() ?: 0L) * 10L
            else -> (fraction.take(3).toLongOrNull() ?: 0L)
        }
        return (minutes * 60_000L) + (seconds * 1000L) + millis
    }
}
