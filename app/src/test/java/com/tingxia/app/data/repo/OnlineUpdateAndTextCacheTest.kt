package com.tingxia.app.data.repo

import io.github.marckuku.listentime.core.model.Page
import io.github.marckuku.listentime.core.model.Track
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineUpdateAndTextCacheTest {
    @Test fun twoBoundedSweepsFillADeepGapAndPreserveExistingIds() = runTest {
        val known = mutableSetOf("1")
        val episodes = (2002 downTo 1).map { Track(id = it.toString(), orderNo = it) }
        var cursor = 0
        repeat(2) {
            var calls = 0
            val batch = OnlineUpdateChecker.collectXimalayaUpdateTracks(known, resumePage = cursor, onPending = { cursor = it }) { page ->
                calls++
                Page(episodes.drop((page - 1) * 200).take(200), page, 200, episodes.size)
            }
            assertTrue(calls <= 10)
            known += batch.map { it.id }
        }
        assertEquals(2002, known.size)
        assertEquals(0, cursor)
        val rows = listOf("1", "3", "4", "2").mapIndexed { index, id ->
            com.tingxia.app.data.db.ChapterEntity(id = index + 10L, bookId = 1, title = id, uri = id, fileName = id, index = index, remoteItemId = id)
        }
        assertEquals(listOf(10L, 13L, 11L, 12L), mergeEpisodeOrder(rows, mapOf("1" to 1, "2" to 2, "4" to 4)).map { it.id })
    }


    @Test
    fun collectXimalayaUpdateTracks_pagesUntilKnownTrackEncountered() = runTest {
        val pages = mapOf(
            1 to Page(
                items = listOf(Track(id = "105", orderNo = 105), Track(id = "104", orderNo = 104)),
                page = 1,
                pageSize = 2,
                total = 6,
            ),
            2 to Page(
                items = listOf(Track(id = "103", orderNo = 103), Track(id = "102", orderNo = 102)),
                page = 2,
                pageSize = 2,
                total = 6,
            ),
            3 to Page(
                items = listOf(Track(id = "101", orderNo = 101), Track(id = "100", orderNo = 100)),
                page = 3,
                pageSize = 2,
                total = 6,
            ),
        )
        var requestedPages = 0
        val collected = OnlineUpdateChecker.collectXimalayaUpdateTracks(
            knownTrackIds = setOf("102", "101", "100"),
            maxPages = 10,
        ) { page ->
            requestedPages++
            pages.getValue(page)
        }
        assertEquals(2, requestedPages)
        assertEquals(listOf("105", "104", "103", "102"), collected.map { it.id })
    }

    @Test
    fun collectXimalayaUpdateTracks_respectsMaxPagesLimit() = runTest {
        var requestedPages = 0
        val collected = OnlineUpdateChecker.collectXimalayaUpdateTracks(
            knownTrackIds = setOf("1"),
            maxPages = 3,
        ) { page ->
            requestedPages++
            Page(
                items = listOf(Track(id = "${1000 - page}", orderNo = 1000 - page)),
                page = page,
                pageSize = 1,
                total = 100,
            )
        }
        assertEquals(3, requestedPages)
        assertEquals(3, collected.size)
    }

    @Test
    fun shouldAdvanceSweepTimestamp_isolatesSingleBookFailures() {
        assertTrue(OnlineUpdateChecker.shouldAdvanceSweepTimestamp(totalBooks = 0, succeededCount = 0))
        assertTrue(OnlineUpdateChecker.shouldAdvanceSweepTimestamp(totalBooks = 5, succeededCount = 4))
        assertTrue(OnlineUpdateChecker.shouldAdvanceSweepTimestamp(totalBooks = 5, succeededCount = 1))
        assertFalse(OnlineUpdateChecker.shouldAdvanceSweepTimestamp(totalBooks = 5, succeededCount = 0))
    }

    @Test
    fun parseXimalayaManuscript_supportsThreeAndFourDigitMinutes() {
        val lrc = """
            [99:59.50]百分钟之前
            [120:05.25]两小时整的台词
            [1024:30.125]超长有声书台词
        """.trimIndent()
        val parsed = ChapterTextRepository.parseXimalayaManuscript("长音频", lrc)
        assertNotNull(parsed)
        assertTrue(parsed!!.synced)
        assertEquals(3, parsed.sentences.size)
        assertEquals((99L * 60 + 59) * 1000L + 500L, parsed.sentences[0].startMs)
        assertEquals((120L * 60 + 5) * 1000L + 250L, parsed.sentences[1].startMs)
        assertEquals((1024L * 60 + 30) * 1000L + 125L, parsed.sentences[2].startMs)
    }

    @Test
    fun boundedLruCache_evictsOnlyLeastRecentlyUsedEntry() {
        val cache = ChapterTextRepository.BoundedLruCache<String, Int>(maxEntries = 3)
        cache["a"] = 1
        cache["b"] = 2
        cache["c"] = 3
        // Touch "a" so "b" becomes least recently used.
        assertEquals(1, cache["a"])
        cache["d"] = 4
        assertEquals(3, cache.size())
        assertNull(cache["b"])
        assertEquals(1, cache["a"])
        assertEquals(3, cache["c"])
        assertEquals(4, cache["d"])
    }

    @Test
    fun shouldCachePlainTextFallback_skipsCachingAfterTransientTimelineFailure() {
        assertTrue(ChapterTextRepository.shouldCachePlainTextFallback(timelineFailed = false))
        assertFalse(ChapterTextRepository.shouldCachePlainTextFallback(timelineFailed = true))
    }
}
