package com.tingxia.app.music

import android.app.Application
import com.tingxia.app.music.account.BiliAccountStore
import com.tingxia.app.music.model.*
import com.tingxia.app.music.provider.BiliMusicProvider
import com.tingxia.app.music.provider.MusicHttp
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class BiliDetailsRequestTest {
    private val id = "BV15dnc6jETr"
    private val nav = """{"code":-101,"data":{"wbi_img":{"img_url":"https://img.example/${"a".repeat(32)}.png","sub_url":"https://img.example/${"b".repeat(32)}.png"}}}"""

    private fun requestCase(status: Int, body: String = "", changeAccount: Boolean = false): Pair<Result<List<MusicItem>>, List<Request>> {
        val requests = mutableListOf<Request>()
        val accounts = BiliAccountStore(RuntimeEnvironment.getApplication())
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests.add(request)
            val (code, response) = when (request.url.encodedPath) {
                "/x/web-interface/nav" -> 200 to nav
                "/x/web-interface/wbi/view" -> {
                    if (changeAccount) accounts.logout()
                    status to body
                }
                "/x/player/pagelist" -> 200 to """{"code":0,"data":[{"cid":103,"page":3,"part":"第三首","duration":224}]}"""
                else -> error("Unexpected request")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("test")
                .body(response.toResponseBody()).build()
        }.build()
        try {
            val provider = BiliMusicProvider(MusicHttp(client), accounts)
            return runCatching { runBlocking { provider.details(id) } } to requests
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdownNow()
        }
    }

    @Test fun http412UsesOneUnsignedPublicPartRequest() {
        val (result, requests) = requestCase(412)
        assertEquals("103", result.getOrThrow().single().partId)
        assertEquals(listOf("/x/web-interface/nav", "/x/web-interface/wbi/view", "/x/player/pagelist"), requests.map { it.url.encodedPath })
        assertEquals(id, requests.last().url.queryParameter("bvid"))
        assertNull(requests.last().url.queryParameter("w_rid"))
    }

    @Test fun otherHttpFailuresDoNotGenerateAlternateRequests() {
        for (status in listOf(401, 403, 404, 429, 503)) {
            val (result, requests) = requestCase(status)
            assertTrue(result.exceptionOrNull() is MusicException)
            assertEquals(2, requests.size)
        }
    }

    @Test fun unavailablePlatformResultDoesNotFallBack() {
        val (result, requests) = requestCase(200, """{"code":-404}""")
        assertEquals(MusicFailure.UNAVAILABLE, (result.exceptionOrNull() as MusicException).kind)
        assertEquals(2, requests.size)
    }

    @Test fun accountChangeDuringFailureStopsTheFallback() {
        val (result, requests) = requestCase(412, changeAccount = true)
        assertEquals(MusicFailure.CHANGED, (result.exceptionOrNull() as MusicException).kind)
        assertEquals(2, requests.size)
    }
}
