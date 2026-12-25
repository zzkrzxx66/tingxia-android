package com.tingxia.app.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalSortTest {
    @Test
    fun chapterOrder_numericAware() {
        val files = listOf("第10章.mp3", "第2章.mp3", "第1章.mp3", "前言.mp3")
        val sorted = files.sortedWith { a, b -> FolderScanner.naturalCompare(a, b) }
        assertEquals(listOf("前言.mp3", "第1章.mp3", "第2章.mp3", "第10章.mp3"), sorted)
    }

    @Test
    fun isAudio_byExtension() {
        assertTrue(FolderScanner.isAudio("a.mp3", null))
        assertTrue(FolderScanner.isAudio("b.m4b", null))
        assertTrue(FolderScanner.isAudio("c.flac", "application/octet-stream"))
        assertTrue(FolderScanner.isAudio("x.bin", "audio/mpeg"))
    }

    @Test
    fun stripExtension() {
        assertEquals("第1章", FolderScanner.stripExtension("第1章.mp3"))
        assertEquals("noext", FolderScanner.stripExtension("noext"))
    }


    @Test
    fun numericTiesHaveDeterministicRawPathFallback() {
        val input = listOf("02.mp3", "2.mp3", "002.mp3")
        val sorted = input.sortedWith(FolderScanner::naturalCompare)
        assertEquals(listOf("002.mp3", "02.mp3", "2.mp3"), sorted)
    }

    @Test
    fun sortedNaturallyBy_matchesNaturalCompareOrder() {
        val input = listOf("第100章.mp3", "第2章.mp3", "02.mp3", "002.mp3", "2.mp3", "第10章.mp3", "前言.mp3")
        val expected = input.sortedWith(FolderScanner::naturalCompare)
        val actual = FolderScanner.sortedNaturallyBy(input) { it }
        assertEquals(expected, actual)
    }

    @Test
    fun clampEmbeddedIntervals_filtersStartsPastEofAndClampsTailDuration() {
        val raw = listOf(
            EmbeddedChapterReader.EmbeddedChapter("Ch 1", 0L, 60_000L),
            EmbeddedChapterReader.EmbeddedChapter("Ch 2", 60_000L, 140_000L),
            EmbeddedChapterReader.EmbeddedChapter("Past EOF", 120_000L, 180_000L),
            EmbeddedChapterReader.EmbeddedChapter("Exact EOF", 100_000L, 120_000L),
        )
        val clamped = FolderScanner.clampEmbeddedIntervals(raw, fileDurationMs = 100_000L)
        assertEquals(2, clamped.size)
        assertEquals(0L to 60_000L, clamped[0].startMs to clamped[0].endMs)
        assertEquals(60_000L to 100_000L, clamped[1].startMs to clamped[1].endMs)
        assertTrue(clamped.all { it.endMs > it.startMs })
    }

    @Test
    fun clampEmbeddedIntervals_dropsZeroAndNegativeDurationIntervals() {
        val raw = listOf(
            EmbeddedChapterReader.EmbeddedChapter("Valid 1", 0L, 30_000L),
            EmbeddedChapterReader.EmbeddedChapter("Zero", 30_000L, 30_000L),
            EmbeddedChapterReader.EmbeddedChapter("Reversed", 50_000L, 40_000L),
            EmbeddedChapterReader.EmbeddedChapter("Valid 2", 30_000L, 60_000L),
        )
        val clamped = FolderScanner.clampEmbeddedIntervals(raw, fileDurationMs = 0L)
        assertEquals(listOf("Valid 1", "Valid 2"), clamped.map { it.title })
    }
}
