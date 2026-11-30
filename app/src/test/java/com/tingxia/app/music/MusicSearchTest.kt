package com.tingxia.app.music

import com.tingxia.app.music.model.*
import com.tingxia.app.music.ui.MusicSearch
import com.tingxia.app.music.provider.BiliSearchResults
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.json.JSONObject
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
    @Test fun searchParserCleansTitlesSkipsAdsAndRequiresPartPreview() {
        val data = JSONObject("""{"numResults":3,"numPages":2,"result":[
            {"type":"video","bvid":"BV1xx411c7mD","title":"<em>歌名</em> &amp; Test","author":"UP","duration":"04:12","pic":"//img.example/a.jpg"},
            {"type":"ketang","bvid":"BV1q4FTeBEMj","title":"ad"},
            {"title":"missing bvid"}]}""")
        val page = BiliSearchResults.parse(data, 1)
        assertEquals(1, page.items.size); assertEquals(2, page.nextPage)
        assertEquals("歌名 & Test", page.items.single().title)
        assertEquals(252_000L, page.items.single().durationMs)
        assertEquals("", page.items.single().partId)
        assertEquals("https://img.example/a.jpg", page.items.single().cover)
    }
    @Test fun incompleteSearchIsAnErrorWhileExplicitZeroIsEmpty() {
        assertThrows(MusicException::class.java) { BiliSearchResults.parse(JSONObject(), 1) }
        assertThrows(MusicException::class.java) { BiliSearchResults.parse(JSONObject("""{"numResults":20}"""), 1) }
        assertTrue(BiliSearchResults.parse(JSONObject("""{"numResults":0,"numPages":0}"""), 1).items.isEmpty())
    }
}
