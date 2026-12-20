package com.tingxia.app.music

import com.tingxia.app.music.lyrics.*
import com.tingxia.app.music.data.entity
import com.tingxia.app.music.model.*
import org.junit.Assert.*
import org.junit.Test

class MusicLyricsTest {
    @Test fun multipleTagsTranslationAndFractionsShareOrderedSeekTargets() {
        val lyrics = LrcParser.parse("[ar:Test]\n[00:02.3][00:01.020]first\n[00:01.020]译文\n[00:02.3]first")
        assertEquals(listOf(1020L, 2300L), lyrics.lines.map { it.timeMs })
        assertEquals("first\n译文", lyrics.lines[0].text)
        assertEquals("first", lyrics.lines[1].text)
        assertEquals(-1, lyrics.activeIndex(1019, 0))
        assertEquals(0, lyrics.activeIndex(1020, 0))
        assertEquals(1, lyrics.activeIndex(5000, 0))
    }
    @Test fun embeddedAndUserOffsetUseTheSameClockForHighlightAndSeek() {
        val lyrics = LrcParser.parse("\uFEFF[offset: 250]\n[00:10.00]first\n[00:20.00]second")
        assertEquals(250L, lyrics.embeddedOffsetMs)
        for (offset in listOf(-2000L, 0L, 1500L)) {
            val target = lyrics.seekPosition(1, offset)
            assertEquals(19_750 + offset, target)
            assertEquals(1, lyrics.activeIndex(target, offset))
            assertEquals(0, lyrics.activeIndex(target - 1, offset))
        }
    }
    @Test fun bilingualLyricsPairWithinToleranceAndKeepBlankClearLinesSeparate() {
        val mixed = LrcParser.parse("[00:10.000]Hello\n[00:10.180]你好\n[00:10.220]\n[00:12.000]World\n[00:12.400]世界")
        assertEquals(listOf(10_000L, 10_220L, 12_000L, 12_400L), mixed.lines.map { it.timeMs })
        assertEquals("Hello\n你好", mixed.lines[0].text)
        assertEquals("", mixed.lines[1].text)
        assertEquals("World", mixed.lines[2].text)
        assertEquals("世界", mixed.lines[3].text)
    }
    @Test fun longFractionsAndInlineWordTagsAreParsedCleanly() {
        val lyrics = LrcParser.parse("[01:23.4567]<01:23.45>Hel<01:23.6789>lo <01:24.00>world")
        assertEquals(listOf(83_456L), lyrics.lines.map { it.timeMs })
        assertEquals("Hello world", lyrics.lines.single().text)
    }
    @Test fun decodeBytesHandlesUtf8Utf16BomAndGbkFallback() {
        val sample = "[00:01.00]你好世界"
        assertEquals(sample, LrcParser.decodeBytes(sample.toByteArray(Charsets.UTF_8)))
        assertEquals(sample, LrcParser.decodeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + sample.toByteArray(Charsets.UTF_8)))
        assertEquals(sample, LrcParser.decodeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + sample.toByteArray(Charsets.UTF_16LE)))
        assertEquals(sample, LrcParser.decodeBytes(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + sample.toByteArray(Charsets.UTF_16BE)))
        val gbkBytes = sample.toByteArray(java.nio.charset.Charset.forName("GB18030"))
        assertEquals(sample, LrcParser.decodeBytes(gbkBytes))
    }
    @Test fun plainLyricsNeverAcquireASyntheticTimeAxis() {
        val lyrics = LrcParser.parse("[ti:Sample]\none\ntwo")
        assertFalse(lyrics.synced); assertEquals("one\ntwo", lyrics.plain)
        assertEquals(-1, lyrics.activeIndex(100_000, 0))
    }
    @Test fun malformedTimesAreNotPlayableAndLongDocumentsAreRejected() {
        assertFalse(LrcParser.parse("[00:99.99]invalid").synced)
        assertFalse(LrcParser.parse("[9999:01]invalid").synced)
        assertThrows(IllegalArgumentException::class.java) { LrcParser.parse("中".repeat(400_000)) }
        assertThrows(IllegalArgumentException::class.java) { LrcParser.parse("\n".repeat(6001)) }
    }
    private val candidate = LyricCandidate(1, "Yellow", "Coldplay", "Parachutes", 269_000, false, "[00:01]test", null)
    @Test fun matchingRequiresIdentityDurationAndAnUnambiguousLead() {
        assertEquals(candidate, LyricMatcher.automatic("Yellow", "Coldplay", 270_000, listOf(candidate)))
        assertNull(LyricMatcher.automatic("Yellow", null, 270_000, listOf(candidate)))
        assertNull(LyricMatcher.automatic("Yellow", "Coldplay", 0, listOf(candidate)))
        assertNull(LyricMatcher.automatic("Yellow", "Uploader", 270_000, listOf(candidate)))
        assertNull(LyricMatcher.automatic("Yellow", "Coldplay", 300_000, listOf(candidate)))
        assertNull(LyricMatcher.automatic("Yellow", "Coldplay", 270_000, listOf(candidate, candidate.copy(id = 2))))
    }
    @Test fun versionsAndMedleysCannotSilentlyMatchStudioLyrics() {
        for (title in listOf("Yellow (Live)", "Yellow cover", "Yellow REMIX", "Yellow instrumental", "Yellow 串烧", "Yellow 现场")) {
            assertNull(LyricMatcher.automatic(title, "Coldplay", 270_000, listOf(candidate)))
        }
        assertTrue(LyricMatcher.cleanTitle("【高清4K】Yellow (Live) Official Music Video").contains("Live"))
        assertNull(LyricMatcher.automatic("Yellow", "Coldplay", 270_000, listOf(candidate.copy(instrumental = true))))
    }
    @Test fun explicitlyNamedVideoCanMatchButUploaderNameOrExtraVersionTextCannot() {
        assertEquals(candidate, LyricMatcher.fromLabeledVideoTitle("【Coldplay】Yellow", 270_000, listOf(candidate)))
        assertNull(LyricMatcher.fromLabeledVideoTitle("Yellow", 270_000, listOf(candidate)))
        assertNull(LyricMatcher.fromLabeledVideoTitle("Coldplay - Yellow (cover)", 270_000, listOf(candidate)))
        assertNull(LyricMatcher.fromLabeledVideoTitle("Coldplay - Yellow", 270_000, listOf(candidate, candidate.copy(id = 2))))
    }
    @Test fun lateAutomaticTicketRejectsEditsSourceRefreshAndNewRequests() {
        val track = MusicItem(MusicPlatform.BILIBILI, "BV1xx411c7mD", "123", title = "title").entity()
        val ticket = MetadataTicket(track.id, 0, 0, 4)
        assertTrue(ticket.accepts(track, 4))
        assertFalse(ticket.accepts(track.copy(metadataRevision = 1, manualLyrics = true), 4))
        assertFalse(ticket.accepts(track.copy(sourceRevision = 1), 4))
        assertFalse(ticket.accepts(track, 5))
        assertFalse(ticket.accepts(track.copy(id = "another"), 4))
    }
}
