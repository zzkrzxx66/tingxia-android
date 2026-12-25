package com.tingxia.app.ui.book

import com.tingxia.app.data.model.Chapter
import org.junit.Assert.assertEquals
import org.junit.Test

class BookDetailHelpersTest {

    private fun chapter(
        id: Long,
        index: Int,
        durationMs: Long = 600_000L,
        completionState: Int = 0,
    ) = Chapter(
        id = id,
        bookId = 1L,
        title = "第 ${index + 1} 章",
        uri = "content://book/ch/$id",
        index = index,
        durationMs = durationMs,
        fileName = "ch_$id.mp3",
        completionState = completionState,
    )

    @Test
    fun resolveNextDownloadStartIndex_prefersCurrentChapterOverFirstUnfinished() {
        val list = listOf(
            chapter(id = 10L, index = 0, completionState = 0),
            chapter(id = 11L, index = 1, completionState = 2),
            chapter(id = 12L, index = 2, completionState = 1),
            chapter(id = 13L, index = 3, completionState = 0),
        )
        assertEquals(2, resolveNextDownloadStartIndex(list, currentChapterId = 12L))
        assertEquals(0, resolveNextDownloadStartIndex(list, currentChapterId = null))
        assertEquals(0, resolveNextDownloadStartIndex(list, currentChapterId = 999L))
    }

    @Test
    fun resolveNextDownloadStartIndex_fallsBackToFirstUnfinishedOrZero() {
        val partial = listOf(
            chapter(id = 1L, index = 0, completionState = 2),
            chapter(id = 2L, index = 1, completionState = 2),
            chapter(id = 3L, index = 2, completionState = 0),
        )
        assertEquals(2, resolveNextDownloadStartIndex(partial, currentChapterId = null))

        val allDone = listOf(
            chapter(id = 1L, index = 0, completionState = 2),
            chapter(id = 2L, index = 1, completionState = 2),
        )
        assertEquals(0, resolveNextDownloadStartIndex(allDone, currentChapterId = null))
        assertEquals(0, resolveNextDownloadStartIndex(emptyList(), currentChapterId = 1L))
    }

    @Test
    fun typicalChapterDurationMs_prefersActiveChapterElseMedianPositive() {
        val list = listOf(
            chapter(id = 1L, index = 0, durationMs = 0L),
            chapter(id = 2L, index = 1, durationMs = 300_000L),
            chapter(id = 3L, index = 2, durationMs = 900_000L),
            chapter(id = 4L, index = 3, durationMs = 600_000L),
        )
        assertEquals(900_000L, typicalChapterDurationMs(list, activeChapterId = 3L))
        // Active chapter has unknown duration -> fall back to median of positive durations (300k, 600k, 900k -> 600k).
        assertEquals(600_000L, typicalChapterDurationMs(list, activeChapterId = 1L))
        assertEquals(600_000L, typicalChapterDurationMs(list, activeChapterId = null))
        assertEquals(0L, typicalChapterDurationMs(listOf(chapter(1L, 0, durationMs = 0L)), activeChapterId = 1L))
    }
}
