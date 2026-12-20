package com.tingxia.app.music

import com.tingxia.app.music.model.*
import com.tingxia.app.music.ui.MusicSearch
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicSearchTest {
    private val song = MusicItem(MusicPlatform.BILIBILI, "BV1xx411c7mD", title = "Song")
    @Test fun newQueryCancelsOldResponseEvenWhenProviderIgnoresCancellation() = runTest {
        val old = CompletableDeferred<MusicPage>()
        val search = MusicSearch(backgroundScope) { query, _ ->
            if (query == "old") withContext(NonCancellable) { old.await() } else MusicPage(listOf(song.copy(title = "new")))
        }
        search.submit("old"); runCurrent()
        search.submit("new"); runCurrent()
        old.complete(MusicPage(listOf(song.copy(title = "old")))); runCurrent()
        assertEquals("new", search.state.value.query)
        assertEquals("new", search.state.value.items.single().title)
        assertFalse(search.state.value.loading)
    }
    @Test fun failedNextPageCanRetryWithoutLosingResultsOrDuplicates() = runTest {
        var fail = true
        val search = MusicSearch(backgroundScope) { _, page ->
            if (page == 1) MusicPage(listOf(song), 2) else {
                if (fail) throw MusicException(MusicFailure.NETWORK, "失败")
                MusicPage(listOf(song, song.copy(videoId = "BV1q4FTeBEMj")))
            }
        }
        search.submit("song"); runCurrent(); search.more(); runCurrent()
        assertEquals(listOf(song), search.state.value.items); assertNotNull(search.state.value.error)
        fail = false; search.retry(); runCurrent()
        assertEquals(2, search.state.value.items.size); assertNull(search.state.value.nextPage)
        search.submit(" "); runCurrent()
        assertFalse(search.state.value.searched); assertTrue(search.state.value.items.isEmpty())
    }

    @Test fun qualityDetailsArriveAfterResultsAndCannotOverwriteANewerQuery() = runTest {
        val first = MusicItem(MusicPlatform.MUSICFREE, "1", "Fixture", title = "First",
            pluginData = """{"id":"1","platform":"Fixture"}""")
        val delayed = CompletableDeferred<MusicItem>()
        val search = MusicSearch(backgroundScope, enrich = { item ->
            if (item.videoId == "1") withContext(NonCancellable) { delayed.await() }
            else item.copy(pluginData = """{"id":"2","platform":"Fixture","qualities":{"flac":true}}""")
        }) { query, _ -> MusicPage(listOf(if (query == "first") first else first.copy(videoId = "2", title = "Second"))) }
        search.submit("first"); runCurrent()
        assertFalse(search.state.value.loading)
        assertEquals("First", search.state.value.items.single().title)
        assertTrue(first.stableId in search.state.value.qualityLoading)
        search.submit("second"); runCurrent()
        delayed.complete(first.copy(title = "Late first")); runCurrent()
        assertEquals("Second", search.state.value.items.single().title)
        assertTrue(search.state.value.items.single().pluginData!!.contains("flac"))
        assertTrue(search.state.value.qualityLoading.isEmpty())
    }
}
