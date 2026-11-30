package com.tingxia.app.download

import org.junit.Assert.*
import org.junit.Test

class BookDownloadSummaryTest {
    private fun row(book: Long, chapter: Long, voice: String, state: String) =
        OfflineDownload("$book/$voice/$chapter", book, chapter, "book", "chapter", "$book", "$chapter", voice, state)

    @Test fun queuedBookRemainsActionableWhileAnotherBookIsRunning() {
        val running = row(1, 10, "1", OfflineDownload.RUNNING)
        val queued = row(2, 20, "1", OfflineDownload.QUEUED)
        val summary = summarizeBookDownloads(listOf(running, queued), 2, "1")
        assertEquals(1, summary.queued)
        assertEquals(0, summary.running)
        assertEquals(setOf(queued.key), summary.activeKeys)
        assertEquals(setOf(20L), summary.activeChapterIds)
    }

    @Test fun oldVoiceAndOtherBooksCannotEnterCurrentVoiceProgressOrActions() {
        val old = row(1, 10, "1", OfflineDownload.COMPLETED)
        val current = row(1, 10, "2", OfflineDownload.FAILED)
        val other = row(2, 20, "2", OfflineDownload.PAUSED)
        val summary = summarizeBookDownloads(listOf(old, current, other), 1, "2")
        assertEquals(0, summary.completed)
        assertEquals(1, summary.failed)
        assertEquals(setOf(current.key), summary.retryKeys)
        assertTrue(summary.activeKeys.isEmpty())
    }

    @Test fun completedAudioWithFailedTextCanBeRetriedWithoutLookingLikeRunningAudio() {
        val row = row(1, 10, "0", OfflineDownload.COMPLETED).copy(textError = "正文未保存")
        val summary = summarizeBookDownloads(listOf(row), 1, null)
        assertEquals(1, summary.completed)
        assertEquals(setOf(row.key), summary.retryKeys)
        assertTrue(summary.activeChapterIds.isEmpty())
        assertEquals("正文待重试", summary.label)
    }

    @Test fun queuedRowWithDeferredErrorRemainsRetryable() {
        val deferred = row(1, 10, "0", OfflineDownload.QUEUED).copy(error = "等待系统允许后台下载")
        val summary = summarizeBookDownloads(listOf(deferred), 1, "0")
        assertEquals(setOf(deferred.key), summary.retryKeys)
    }
}
