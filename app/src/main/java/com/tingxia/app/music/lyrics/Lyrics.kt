package com.tingxia.app.music.lyrics

data class LyricLine(val timeMs: Long, val text: String)
data class Lyrics(val lines: List<LyricLine>, val plain: String, val embeddedOffsetMs: Long = 0) {
    val synced get() = lines.isNotEmpty()
    fun activeIndex(positionMs: Long, userOffsetMs: Long): Int {
        val time = positionMs - embeddedOffsetMs - userOffsetMs
        var low = 0; var high = lines.size
        while (low < high) {
            val mid = (low + high) / 2
            if (lines[mid].timeMs <= time) low = mid + 1 else high = mid
        }
        return low - 1
    }
    fun seekPosition(index: Int, userOffsetMs: Long): Long =
        (lines[index].timeMs + embeddedOffsetMs + userOffsetMs).coerceAtLeast(0)
}

object LrcParser {
    const val MAX_BYTES = 256 * 1024
    const val MAX_OFFSET = 600_000L
    private val stamp = Regex("\\[(\\d{1,4}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val offset = Regex("^\\[offset:([+-]?\\d+)]$", RegexOption.IGNORE_CASE)
    private val metadata = Regex("^\\[(?:ar|ti|al|by|re|ve|length|id|au|tool|offset):.*]$", RegexOption.IGNORE_CASE)
    fun parse(text: String): Lyrics {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "歌词文件不能超过 256 KB" }
        val rows = text.removePrefix("\uFEFF").lineSequence().toList()
        require(rows.size <= 6000) { "歌词行数过多" }
        var embedded = 0L
        val timed = mutableListOf<LyricLine>()
        val plain = mutableListOf<String>()
        for (raw in rows) {
            val line = raw.trim()
            offset.matchEntire(line)?.let { embedded = it.groupValues[1].toLongOrNull()?.coerceIn(-MAX_OFFSET, MAX_OFFSET) ?: 0 }
            if (metadata.matches(line)) continue
            val tags = stamp.findAll(line).toList()
            val content = line.replace(stamp, "").replace(Regex("<\\d{1,4}:\\d{2}(?:[.:]\\d{1,3})?>"), "").trim()
            if (content.isNotEmpty()) plain += content
            tags.forEach { match ->
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fraction = match.groupValues[3].padEnd(3, '0').toLong()
                if (seconds < 60 && minutes < 1440) timed += LyricLine(minutes * 60_000 + seconds * 1000 + fraction, content)
            }
            require(timed.size <= 12_000) { "歌词时间戳过多" }
        }
        // Original and translation sharing a timestamp stay together, with one seek target.
        val grouped = timed.groupBy { it.timeMs }.toSortedMap().map { (time, rowsAtTime) ->
            LyricLine(time, rowsAtTime.map { it.text }.distinct().filter { it.isNotEmpty() }.joinToString("\n"))
        }
        return Lyrics(grouped, plain.joinToString("\n"), embedded)
    }
}

data class LyricCandidate(val id: Long, val title: String, val artist: String, val album: String,
    val durationMs: Long, val instrumental: Boolean, val syncedLyrics: String?, val plainLyrics: String?) {
    val content get() = syncedLyrics?.takeIf { it.isNotBlank() } ?: plainLyrics?.takeIf { it.isNotBlank() }
    val source get() = "lrclib:$id"
}
data class CoverCandidate(val id: Long, val title: String, val artist: String, val album: String,
    val durationMs: Long, val url: String) { val source get() = "deezer:$id" }

/** A title match without a known artist and duration is a suggestion, never an automatic selection. */
object LyricMatcher {
    private val versions = mapOf("live" to Regex("\\blive\\b|现场", RegexOption.IGNORE_CASE),
        "cover" to Regex("\\bcover\\b|翻唱", RegexOption.IGNORE_CASE),
        "remix" to Regex("\\bremix\\b|混音", RegexOption.IGNORE_CASE),
        "instrumental" to Regex("\\binstrumental\\b|伴奏|纯音乐", RegexOption.IGNORE_CASE))
    fun cleanTitle(value: String): String = value.replace(Regex("【(?:高清|无损|4K|1080P|Hi-Res)[^】]*】", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("\\b(?:official\\s+(?:music\\s+)?video|lyrics?\\s+video|1080p|4k)\\b", RegexOption.IGNORE_CASE), " ").trim().take(150)
    private fun normalized(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
    fun score(title: String, artist: String?, durationMs: Long, candidate: LyricCandidate): Double {
        if (title.contains(Regex("串烧|合集|medley|compilation", RegexOption.IGNORE_CASE))) return 0.0
        if (versions.any { (_, regex) -> regex.containsMatchIn(title) != regex.containsMatchIn(candidate.title) }) return 0.0
        if (candidate.instrumental && versions.getValue("instrumental").containsMatchIn(title).not()) return 0.0
        val name = normalized(cleanTitle(title)); val target = normalized(cleanTitle(candidate.title))
        val titleScore = if (name == target && name.isNotEmpty()) 0.55 else 0.0
        val artistScore = if (!artist.isNullOrBlank() && normalized(artist) == normalized(candidate.artist)) 0.3 else 0.0
        val durationScore = if (durationMs > 0 && candidate.durationMs > 0 &&
            kotlin.math.abs(durationMs - candidate.durationMs) <= minOf(8000L, durationMs / 25)) 0.15 else 0.0
        return titleScore + artistScore + durationScore
    }
    fun automatic(title: String, artist: String?, durationMs: Long, candidates: List<LyricCandidate>): LyricCandidate? {
        if (artist.isNullOrBlank() || durationMs <= 0) return null
        val ranked = candidates.filter { it.content != null || it.instrumental }.map { it to score(title, artist, durationMs, it) }.sortedByDescending { it.second }
        val first = ranked.firstOrNull() ?: return null
        return first.first.takeIf { first.second >= .88 && first.second - (ranked.getOrNull(1)?.second ?: 0.0) >= .10 }
    }
    fun fromLabeledVideoTitle(title: String, durationMs: Long, candidates: List<LyricCandidate>): LyricCandidate? {
        val source = normalized(cleanTitle(title))
        val named = candidates.filter { candidate ->
            candidate.artist.isNotBlank() && candidate.title.isNotBlank() &&
                source in listOf(normalized(candidate.artist + cleanTitle(candidate.title)), normalized(cleanTitle(candidate.title) + candidate.artist))
        }
        val scored = named.filter { score(it.title, it.artist, durationMs, it) >= .99 && (it.content != null || it.instrumental) }
        return scored.singleOrNull()
    }
}
