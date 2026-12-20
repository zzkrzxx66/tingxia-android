package com.tingxia.app.music.lyrics

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

/** Normalize each LRC offset independently before pairing original and translation within a ±250ms window. */
fun mergePluginLyrics(original: String?, translation: String?): String? {
    if (original.isNullOrBlank()) return translation?.takeIf { it.isNotBlank() }
    if (translation.isNullOrBlank()) return original
    val main = LrcParser.parse(original)
    val translated = LrcParser.parse(translation)
    if (!main.synced || !translated.synced) return original + "\n" + translation
    fun formatLine(timeMs: Long, text: String): String =
        "[%02d:%02d.%03d]%s".format(java.util.Locale.ROOT, timeMs / 60_000, timeMs / 1000 % 60, timeMs % 1000, text)

    val mainEntries = main.lines.map { line ->
        val time = (line.timeMs - main.embeddedOffsetMs).coerceAtLeast(0)
        time to line.text
    }
    val mainTimes = mainEntries.filter { it.second.isNotBlank() }.map { it.first }
    val translatedEntries = translated.lines.map { line ->
        val rawTime = (line.timeMs - translated.embeddedOffsetMs).coerceAtLeast(0)
        val snappedTime = if (line.text.isNotBlank() && mainTimes.isNotEmpty()) {
            mainTimes.minByOrNull { abs(it - rawTime) }
                ?.takeIf { abs(it - rawTime) <= LrcParser.BILINGUAL_TOLERANCE_MS }
                ?: rawTime
        } else {
            rawTime
        }
        snappedTime to line.text
    }
    val combined = mainEntries.map { Triple(it.first, 0, formatLine(it.first, it.second)) } +
        translatedEntries.map { Triple(it.first, 1, formatLine(it.first, it.second)) }
    return combined.sortedWith(compareBy<Triple<Long, Int, String>> { it.first }.thenBy { it.second })
        .joinToString("\n") { it.third }
}

data class Lyrics(val lines: List<LyricLine>, val plain: String, val embeddedOffsetMs: Long = 0) {
    val synced get() = lines.isNotEmpty()
    fun activeIndex(positionMs: Long, userOffsetMs: Long): Int {
        // Per LRC specification, positive [offset:+500] shifts lyrics earlier by 500ms.
        val time = positionMs + embeddedOffsetMs - userOffsetMs
        var low = 0; var high = lines.size
        while (low < high) {
            val mid = (low + high) / 2
            if (lines[mid].timeMs <= time) low = mid + 1 else high = mid
        }
        return low - 1
    }
    fun seekPosition(index: Int, userOffsetMs: Long): Long =
        (lines[index].timeMs - embeddedOffsetMs + userOffsetMs).coerceAtLeast(0)
}

object LrcParser {
    const val MAX_BYTES = 1024 * 1024
    const val MAX_OFFSET = 600_000L
    const val BILINGUAL_TOLERANCE_MS = 250L
    private const val MAX_MERGED_LINES_PER_BUCKET = 3
    private val stamp = Regex("\\[(\\d{1,4}):(\\d{1,2})(?:[.:](\\d+))?]")
    private val inlineWordTag = Regex("<\\d{1,4}:\\d{1,2}(?:[.:]\\d+)?>")
    private val offset = Regex("^\\[offset:\\s*([+-]?\\d+)\\s*]$", RegexOption.IGNORE_CASE)
    private val metadata = Regex("^\\[(?:ar|ti|al|by|re|ve|length|id|au|tool|offset):.*]$", RegexOption.IGNORE_CASE)

    /** Decodes raw LRC bytes with UTF-8/UTF-16 BOM detection and strict UTF-8 -> GB18030(GBK) fallback. */
    fun decodeBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        try {
            return Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            val gbk = runCatching { Charset.forName("GB18030") }.getOrNull()
                ?: runCatching { Charset.forName("GBK") }.getOrNull()
                ?: Charsets.UTF_8
            return String(bytes, gbk)
        }
    }

    fun parse(text: String): Lyrics {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "歌词文件不能超过 1 MB" }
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
            val content = line.replace(stamp, "").replace(inlineWordTag, "").trim()
            if (content.isNotEmpty()) plain += content
            tags.forEach { match ->
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val rawFraction = match.groupValues[3]
                val fraction = when {
                    rawFraction.isEmpty() -> 0L
                    rawFraction.length >= 3 -> rawFraction.take(3).toLong()
                    else -> rawFraction.padEnd(3, '0').toLong()
                }
                if (seconds < 60 && minutes < 1440) timed += LyricLine(minutes * 60_000 + seconds * 1000 + fraction, content)
            }
            require(timed.size <= 12_000) { "歌词时间戳过多" }
        }
        // Original and translation sharing a timestamp (or within ±250ms drift) stay together with one seek target.
        val sorted = timed.sortedBy { it.timeMs }
        val buckets = mutableListOf<LyricBucket>()
        for (entry in sorted) {
            val last = buckets.lastOrNull()
            if (last != null && entry.timeMs == last.anchorTimeMs) {
                if (entry.text.isNotEmpty() && entry.text !in last.texts) last.texts += entry.text
            } else if (
                last != null &&
                entry.text.isNotEmpty() &&
                last.texts.isNotEmpty() &&
                entry.timeMs - last.anchorTimeMs <= BILINGUAL_TOLERANCE_MS &&
                last.texts.size < MAX_MERGED_LINES_PER_BUCKET
            ) {
                if (entry.text !in last.texts) last.texts += entry.text
            } else {
                val list = mutableListOf<String>()
                if (entry.text.isNotEmpty()) list += entry.text
                buckets += LyricBucket(entry.timeMs, list)
            }
        }
        val grouped = buckets.map { bucket -> LyricLine(bucket.anchorTimeMs, bucket.texts.joinToString("\n")) }
        return Lyrics(grouped, plain.joinToString("\n"), embedded)
    }
}

private class LyricBucket(val anchorTimeMs: Long, val texts: MutableList<String>)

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
