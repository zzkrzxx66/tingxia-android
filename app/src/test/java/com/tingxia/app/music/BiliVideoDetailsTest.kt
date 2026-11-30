package com.tingxia.app.music

import com.tingxia.app.music.model.*
import com.tingxia.app.music.provider.BiliVideoDetails
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BiliVideoDetailsTest {
    private val id = "BV15dnc6jETr"
    private val pages = """[{"cid":101,"page":1,"part":"第一首","duration":180},
        {"cid":103,"page":3,"part":"第三首","duration":224,"first_frame":"http://img.example/third.jpg"}]"""

    @Test fun partialMetadataUsesRealPartIdentityAndKeepsMatchingSearchMetadata() {
        val hint = MusicItem(MusicPlatform.BILIBILI, id, aid = 1234, title = "合集", artist = "UP 主", cover = "https://img.example/cover.jpg")
        val result = BiliVideoDetails.parts(id, JSONArray(pages), hint)
        assertNotNull(result.notice)
        assertEquals(listOf(1, 3), result.items.map { it.partIndex })
        assertEquals("103", result.items[1].partId)
        assertEquals("第三首", result.items[1].title)
        assertEquals(224000L, result.items[1].durationMs)
        assertEquals(hint.artist, result.items[1].artist)
        assertEquals(hint.cover, result.items[1].cover)
        assertEquals(hint.aid, result.items[1].aid)
    }

    @Test fun unrelatedHintCannotSupplyAnotherVideosMetadata() {
        val hint = MusicItem(MusicPlatform.BILIBILI, "BV1A3sf6TEwx", title = "其他歌曲", artist = "错误作者")
        val result = BiliVideoDetails.parts(id, JSONArray(pages), hint)
        assertEquals("", result.items[1].artist)
        assertEquals("https://img.example/third.jpg", result.items[1].cover)
        assertEquals(id, result.items[1].videoId)
    }

    @Test fun fullViewKeepsSingleVideoTitleAndCanonicalIdentity() {
        val result = BiliVideoDetails.view(JSONObject("""{"bvid":"$id","aid":123,"title":"原视频标题",
            "pic":"//img.example/cover.jpg","owner":{"mid":42,"name":"作者"},
            "pages":[{"cid":101,"page":1,"part":"默认分P","duration":180}]}"""))
        assertNull(result.notice)
        assertEquals("原视频标题", result.items.single().title)
        assertEquals("42", result.items.single().creatorId)
        assertEquals("BILIBILI:$id:101", result.items.single().stableId)
    }

    @Test fun incompleteOrDuplicatePartsNeverBecomePlayableTracks() {
        for (bad in listOf("[{}]", "[null]", "[{\"cid\":101,\"page\":1,\"part\":\"歌\"}]",
            "[{\"cid\":101,\"page\":1,\"part\":\"歌\",\"duration\":10},{\"cid\":101,\"page\":2,\"part\":\"歌\",\"duration\":10}]")) {
            val error = assertThrows(MusicException::class.java) { BiliVideoDetails.parts(id, JSONArray(bad), null) }
            assertEquals(MusicFailure.INCOMPLETE, error.kind)
        }
        assertThrows(MusicException::class.java) { BiliVideoDetails.parts(id, null, null) }
        assertThrows(MusicException::class.java) { BiliVideoDetails.parts(id, JSONArray(), null) }
    }
}
