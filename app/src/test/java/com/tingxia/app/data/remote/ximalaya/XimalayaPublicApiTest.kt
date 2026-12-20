package com.tingxia.app.data.remote.ximalaya

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XimalayaPublicApiTest {

    @Test
    fun endpoints_roundTripKeysAndValidateFreeMediaUrls() {
        assertEquals("ximalaya://12345", XimalayaEndpoints.rootUri("12345"))
        assertEquals("ximalaya://track/999?albumId=12345", XimalayaEndpoints.streamUri("12345", "999"))
        assertEquals("ximalaya_12345_999", XimalayaEndpoints.cacheKey("12345", "999"))
        assertEquals("12345" to "999", XimalayaEndpoints.parseCacheKey("ximalaya_12345_999"))
        assertNull(XimalayaEndpoints.parseCacheKey("fq_12345_999"))
        assertEquals("999", XimalayaEndpoints.parseTrackIdFromUri("ximalaya://track/999?albumId=12345"))
        assertNull(XimalayaEndpoints.parseTrackIdFromUri("https://example.com/999"))

        // Valid xmcdn URL upgrades http -> https
        val upgraded = XimalayaEndpoints.validateFreeMediaUrl(
            "http://aod.cos.tx.xmcdn.com/storages/ab12/track.m4a",
        )
        assertEquals("https://aod.cos.tx.xmcdn.com/storages/ab12/track.m4a", upgraded.toString())

        // Valid free redirect URL accepted
        val redirect = XimalayaEndpoints.validateFreeMediaUrl(
            "https://mobile.ximalaya.com/mobile/redirect/free/play/999/0",
        )
        assertEquals("https://mobile.ximalaya.com/mobile/redirect/free/play/999/0", redirect.toString())

        // Preview URL rejected as XimalayaPaidTrackException
        val previewErr = runCatching {
            XimalayaEndpoints.validateFreeMediaUrl("https://aod.cos.tx.xmcdn.com/storages/track_preview_123.m4a")
        }.exceptionOrNull()
        assertTrue(previewErr is XimalayaPaidTrackException)

        // Untrusted host rejected
        val untrustedErr = runCatching {
            XimalayaEndpoints.validateFreeMediaUrl("https://evil.example.com/audio.mp3")
        }.exceptionOrNull()
        assertTrue(untrustedErr is XimalayaException)

        // Credentials & custom port rejected
        val credsErr = runCatching {
            XimalayaEndpoints.validateFreeMediaUrl("https://user:pass@aod.xmcdn.com/track.m4a")
        }.exceptionOrNull()
        assertTrue(credsErr is XimalayaException)

        val portErr = runCatching {
            XimalayaEndpoints.validateFreeMediaUrl("https://aod.xmcdn.com:8443/track.m4a")
        }.exceptionOrNull()
        assertTrue(portErr is XimalayaException)
    }

    @Test
    fun hotWords_and_search_parseAlbumsAndAnchors() = runBlocking {
        val api = XimalayaPublicApi(
            executeHttp = { req ->
                val url = req.url.toString()
                when {
                    url.contains("hotWordBillboard") -> XimalayaPublicApi.RawHttpReply(
                        status = 200,
                        body = """
                            {
                              "ret": 0,
                              "hotWordResultList": [
                                {"word": "凡人修仙传", "display_word": "凡人修仙传（热播）"},
                                {"word": "郭德纲相声"}
                              ]
                            }
                        """.trimIndent(),
                    )
                    url.contains("/revision/search") -> XimalayaPublicApi.RawHttpReply(
                        status = 200,
                        body = """
                            {
                              "ret": 200,
                              "data": {
                                "result": {
                                  "album": {
                                    "numFound": 12,
                                    "docs": [
                                      {
                                        "id": 4756811,
                                        "title": "三体广播剧",
                                        "nickname": "729声工场",
                                        "uid": 88001,
                                        "cover_path": "//imagev2.xmcdn.com/santi.jpg",
                                        "tracks": 86,
                                        "play": 12000000,
                                        "is_paid": false
                                      }
                                    ]
                                  },
                                  "user": {
                                    "numFound": 3,
                                    "docs": [
                                      {
                                        "uid": 88001,
                                        "nickname": "729声工场",
                                        "smallPic": "//imagev2.xmcdn.com/avatar.jpg",
                                        "personDescribe": "知名配音团队",
                                        "followers_counts": 560000,
                                        "albums_counts": 42,
                                        "isVerified": true
                                      }
                                    ]
                                  }
                                }
                              }
                            }
                        """.trimIndent(),
                    )
                    else -> error("Unexpected request: $url")
                }
            },
        )

        val words = api.hotWords()
        assertEquals(2, words.size)
        assertEquals("凡人修仙传", words[0].word)
        assertEquals("凡人修仙传（热播）", words[0].displayWord)
        assertEquals("郭德纲相声", words[1].displayWord)

        val search = api.search("三体")
        assertEquals(12, search.albumTotal)
        assertEquals(1, search.albums.size)
        assertEquals("4756811", search.albums[0].id)
        assertEquals("https://imagev2.xmcdn.com/santi.jpg", search.albums[0].coverUrl)
        assertEquals(false, search.albums[0].paid)
        assertEquals(3, search.anchorTotal)
        assertEquals("88001", search.anchors[0].uid)
        assertTrue(search.anchors[0].verified)
    }

    @Test
    fun albumDetail_and_albumTracks_parseMetadataAndPaidFlags() = runBlocking {
        val api = XimalayaPublicApi(
            executeHttp = { req ->
                val url = req.url.toString()
                when {
                    url.contains("/mobile/v1/album/info") -> XimalayaPublicApi.RawHttpReply(
                        status = 200,
                        body = """
                            {
                              "ret": 0,
                              "albumId": 123456,
                              "title": "明朝那些事儿",
                              "nickname": "王更新",
                              "uid": 5566,
                              "intro": "通俗历史名著有声演播",
                              "coverLarge": "http://imagev2.xmcdn.com/ming.jpg",
                              "tracks": 320,
                              "playTimes": 98000000,
                              "isFinished": 2,
                              "isPaid": false,
                              "isVerified": true,
                              "isRecordDesc": false,
                              "tags": "历史,明朝,有声书"
                            }
                        """.trimIndent(),
                    )
                    url.contains("/mobile/v1/album/track/v2") -> XimalayaPublicApi.RawHttpReply(
                        status = 200,
                        body = """
                            {
                              "ret": 0,
                              "data": {
                                "totalCount": 2,
                                "list": [
                                  {
                                    "trackId": 1001,
                                    "title": "第1集 朱元璋登场",
                                    "duration": 945,
                                    "orderNo": 0,
                                    "isPaid": false,
                                    "playtimes": 52000
                                  },
                                  {
                                    "trackId": 1002,
                                    "title": "第2集 番外篇（会员专享）",
                                    "duration": 620,
                                    "orderNo": 1,
                                    "isPaid": true
                                  }
                                ]
                              }
                            }
                        """.trimIndent(),
                    )
                    else -> error("Unexpected request: $url")
                }
            },
            clock = { 1700000000000L },
        )

        val detail = api.albumDetail("123456")
        assertEquals("明朝那些事儿", detail.album.title)
        assertEquals("王更新", detail.album.artist)
        assertEquals("https://imagev2.xmcdn.com/ming.jpg", detail.album.coverUrl)
        assertEquals(true, detail.album.finished)
        assertEquals(listOf("历史", "明朝", "有声书"), detail.tags)
        assertTrue(detail.anchorVerified)

        val page = api.albumTracks("123456", page = 1, pageSize = 200)
        assertEquals(2, page.total)
        assertEquals(2, page.items.size)
        assertEquals("1001", page.items[0].id)
        assertEquals(945_000L, page.items[0].durationMs)
        assertFalse(page.items[0].paid)
        assertTrue(page.items[1].paid)
    }

    @Test
    fun resolveFreeTrackUrl_cachesValidFreeTrack_andRejectsPaidOrPreview() = runBlocking {
        var nowMs = 1_000_000L
        var requestCount = 0
        val api = XimalayaPublicApi(
            executeHttp = { req ->
                requestCount++
                when (req.url.pathSegments.last()) {
                    "7001" -> XimalayaPublicApi.RawHttpReply(
                        status = 200,
                        body = """
                            {
                              "ret": 0,
                              "trackId": 7001,
                              "albumId": 123456,
                              "title": "第1集 免费章节",
                              "duration": 600,
                              "isPaid": false,
                              "playPathAacv224": "http://aod.cos.tx.xmcdn.com/group1/7001.m4a"
                            }
                        """.trimIndent(),
                    )
                    "7002" -> XimalayaPublicApi.RawHttpReply(
                        status = 200,
                        body = """
                            {
                              "ret": 0,
                              "trackId": 7002,
                              "albumId": 123456,
                              "title": "第2集 VIP 章节",
                              "isPaid": true,
                              "playUrl64": "https://aod.cos.tx.xmcdn.com/group1/7002_preview_1.mp3"
                            }
                        """.trimIndent(),
                    )
                    "7003" -> XimalayaPublicApi.RawHttpReply(
                        status = 200,
                        body = """
                            {
                              "ret": 0,
                              "trackId": 7003,
                              "albumId": 123456,
                              "title": "第3集 仅试听",
                              "isPaid": false,
                              "playUrl64": "https://aod.cos.tx.xmcdn.com/group1/7003_preview_clip.m4a"
                            }
                        """.trimIndent(),
                    )
                    else -> error("Unexpected request: ${req.url}")
                }
            },
            clock = { nowMs },
            wait = {},
        )

        // First call resolves and caches
        val url1 = api.resolveFreeTrackUrl("7001")
        assertEquals("https://aod.cos.tx.xmcdn.com/group1/7001.m4a", url1)
        assertEquals(1, requestCount)

        // Second call within TTL hits cache
        nowMs += 60_000L
        val url2 = api.resolveFreeTrackUrl("7001")
        assertEquals(url1, url2)
        assertEquals(1, requestCount)

        // Invalidate forces refresh
        api.invalidateTrackUrlCache("7001")
        api.resolveFreeTrackUrl("7001")
        assertEquals(2, requestCount)

        // Paid track throws XimalayaPaidTrackException
        val paidErr = runCatching { api.resolveFreeTrackUrl("7002") }.exceptionOrNull()
        assertTrue(paidErr is XimalayaPaidTrackException)

        // Preview-only URL throws XimalayaPaidTrackException
        val previewErr = runCatching { api.resolveFreeTrackUrl("7003") }.exceptionOrNull()
        assertTrue(previewErr is XimalayaPaidTrackException)
    }

    @Test
    fun albumTracks_gapTolerantSplitRecoversMissingRows() = runBlocking {
        val requests = mutableListOf<Pair<Int, Int>>()
        val api = XimalayaPublicApi(
            executeHttp = { req ->
                val pageId = req.url.queryParameter("pageId")!!.toInt()
                val pageSize = req.url.queryParameter("pageSize")!!.toInt()
                requests += pageId to pageSize
                val listJson = when (pageSize) {
                    4 -> """[{"trackId": 1, "title": "Ep 1"}, {"trackId": 2, "title": "Ep 2"}]"""
                    2 -> if (pageId == 1) {
                        """[{"trackId": 1, "title": "Ep 1"}, {"trackId": 2, "title": "Ep 2"}]"""
                    } else {
                        """[{"trackId": 3, "title": "Ep 3"}, {"trackId": 4, "title": "Ep 4"}]"""
                    }
                    else -> "[]"
                }
                XimalayaPublicApi.RawHttpReply(
                    status = 200,
                    body = """{"ret": 0, "data": {"totalCount": 4, "list": $listJson}}""",
                )
            },
        )

        val page = api.albumTracks("123456", page = 1, pageSize = 4)
        assertEquals(listOf("1", "2", "3", "4"), page.items.map { it.id })
        assertEquals(listOf(1 to 4, 1 to 2, 2 to 2), requests)
    }
}
