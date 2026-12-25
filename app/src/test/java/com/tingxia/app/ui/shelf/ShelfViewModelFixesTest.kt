package com.tingxia.app.ui.shelf

import com.tingxia.app.data.db.ChapterTiming
import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.BookSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfViewModelFixesTest {

    private fun book(
        id: Long,
        lastPlayedAt: Long = 0L,
        totalDurationMs: Long = 0L,
        currentChapterId: Long? = null,
        currentPositionMs: Long = 0L,
        skipIntroMs: Long = 0L,
        skipOutroMs: Long = 0L,
        playbackSpeed: Float? = null,
        sourceType: BookSourceType = BookSourceType.LOCAL,
    ) = Book(
        id = id,
        title = "Book $id",
        author = null,
        coverPath = null,
        rootUri = "content://book/$id",
        totalDurationMs = totalDurationMs,
        lastPlayedAt = lastPlayedAt,
        currentChapterId = currentChapterId,
        currentPositionMs = currentPositionMs,
        linearPositionMs = currentPositionMs,
        createdAt = 1L,
        needsReauth = false,
        playbackSpeed = playbackSpeed,
        skipIntroMs = skipIntroMs,
        skipOutroMs = skipOutroMs,
        sourceType = sourceType,
    )

    @Test
    fun queryDebounceMs_isZeroWhenBlankAnd250WhenTyping() {
        assertEquals(0L, ShelfViewModel.queryDebounceMs(""))
        assertEquals(0L, ShelfViewModel.queryDebounceMs("   "))
        assertEquals(ShelfViewModel.QUERY_DEBOUNCE_MS, ShelfViewModel.queryDebounceMs("三体"))
    }

    @Test
    fun remainingIndexCache_decouplesProgressUpdatesFromIndexRebuilds() {
        val cache = ShelfViewModel.RemainingIndexCache()
        val timings = listOf(
            ChapterTiming(id = 10L, bookId = 1L, index = 0, durationMs = 60_000L, clipStartMs = null, clipEndMs = null),
            ChapterTiming(id = 11L, bookId = 1L, index = 1, durationMs = 90_000L, clipStartMs = null, clipEndMs = null),
            ChapterTiming(id = 20L, bookId = 2L, index = 0, durationMs = 120_000L, clipStartMs = null, clipEndMs = null),
        )
        val book1Start = book(id = 1L, totalDurationMs = 150_000L, currentChapterId = 10L, currentPositionMs = 5_000L)
        val book2 = book(id = 2L, totalDurationMs = 120_000L, currentChapterId = 20L, currentPositionMs = 0L)

        val configs1 = ShelfViewModel.extractBookClipConfigs(listOf(book1Start, book2), null)
        val indices1 = cache.update(configs1, timings)
        assertEquals(2, cache.rebuildCount)

        // High-frequency playback progress update does NOT change BookClipConfig -> zero rebuilds.
        val book1Progressed = book1Start.copy(currentPositionMs = 30_000L, lastPlayedAt = 999L, playbackSpeed = 2.0f)
        val configs2 = ShelfViewModel.extractBookClipConfigs(listOf(book1Progressed, book2), null)
        assertEquals(configs1, configs2)
        val indices2 = cache.update(configs2, timings)
        assertEquals(2, cache.rebuildCount)

        val remaining = ShelfViewModel.computeRemainingByBook(
            books = listOf(book1Progressed, book2),
            recent = null,
            indices = indices2,
            globalSpeed = 1.0f,
        )
        // Book 1: (60s - 30s) + 90s = 120s at 2.0x speed = 60s
        assertEquals(60_000L, remaining[1L])
        // Book 2: 120s at 1.0x speed = 120s
        assertEquals(120_000L, remaining[2L])

        // Changing skipIntroMs on book 1 ONLY rebuilds book 1's index, keeping book 2 cached.
        val book1Skip = book1Progressed.copy(skipIntroMs = 10_000L)
        val configs3 = ShelfViewModel.extractBookClipConfigs(listOf(book1Skip, book2), null)
        cache.update(configs3, timings)
        assertEquals(3, cache.rebuildCount)
    }

    @Test
    fun classifyBookListProgress_unplayedTtsWithZeroDurationIsNotShownAsContinue() {
        val unplayedTts = book(
            id = 1L,
            lastPlayedAt = 0L,
            totalDurationMs = 0L,
            sourceType = BookSourceType.FQNOVEL,
        )
        val playedTtsUnknownDur = unplayedTts.copy(lastPlayedAt = 1_000L)
        val unplayedLocal = book(id = 2L, lastPlayedAt = 0L, totalDurationMs = 300_000L)
        val playedLocal = book(id = 3L, lastPlayedAt = 1_000L, totalDurationMs = 300_000L)

        assertEquals(BookListProgressKind.UNPLAYED_UNKNOWN_DURATION, classifyBookListProgress(unplayedTts))
        assertEquals(BookListProgressKind.PLAYED_UNKNOWN_DURATION, classifyBookListProgress(playedTtsUnknownDur))
        assertEquals(BookListProgressKind.UNPLAYED_WITH_DURATION, classifyBookListProgress(unplayedLocal))
        assertEquals(BookListProgressKind.PLAYED_WITH_DURATION, classifyBookListProgress(playedLocal))
    }

    @Test
    fun importSessionGuard_preventsCancelledImportFromOverwritingNewImport() {
        val guard = ShelfViewModel.ImportSessionGuard()
        val firstToken = guard.begin()
        assertTrue(guard.isCurrent(firstToken))

        // Cancelling invalidates the in-flight first import immediately.
        guard.invalidate()
        assertFalse(guard.isCurrent(firstToken))

        // Starting a second import assigns a strictly newer token; first import's delayed finally cannot match it.
        val secondToken = guard.begin()
        assertTrue(secondToken > firstToken)
        assertFalse(guard.isCurrent(firstToken))
        assertTrue(guard.isCurrent(secondToken))
    }
}
