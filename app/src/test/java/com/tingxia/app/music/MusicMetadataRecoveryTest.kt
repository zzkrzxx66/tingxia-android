package com.tingxia.app.music

import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.provider.MusicHttp
import com.tingxia.app.music.provider.MusicMetadataProvider
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Synthetic responses exercise the real HTTP/cancellation path without contacting a provider. */
class MusicMetadataRecoveryTest {
    private lateinit var client: OkHttpClient
    private val requests = AtomicInteger()
    private val requestTimes = CopyOnWriteArrayList<Long>()

    private fun provider(vararg replies: Pair<Int, String?>): MusicMetadataProvider {
        client = OkHttpClient.Builder().addInterceptor { chain ->
            requestTimes += System.nanoTime()
            val (code, retryAfter) = replies.getOrElse(requests.getAndIncrement()) { 200 to null }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(code).message("test response")
                .apply { retryAfter?.let { header("Retry-After", it) } }
                .body((if (chain.request().url.host == "lrclib.net") "[]" else "{\"data\":[]}").toResponseBody())
                .build()
        }.build()
        return MusicMetadataProvider(MusicHttp(client))
    }

    @After fun close() {
        if (::client.isInitialized) {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdownNow()
        }
    }

    @Test(timeout = 10_000) fun shortOverloadRecoversAfterTheRequestedWait() = runBlocking {
        val service = provider(503 to "1", 200 to null)
        assertTrue(service.lyrics("Song").isEmpty())
        assertEquals(2, requests.get())
        assertTrue("Retry-After must be respected", requestTimes[1] - requestTimes[0] >= 1_000_000_000L)
    }

    @Test(timeout = 10_000) fun persistentOverloadStopsAfterTwoRetriesAndPreservesCooldown() = runBlocking {
        val service = provider(503 to "1", 503 to "1", 503 to "1")
        val failure = runCatching { service.lyrics("Song") }.exceptionOrNull() as MusicException
        assertEquals(MusicFailure.NETWORK, failure.kind)
        assertTrue(failure.message.orEmpty().contains("繁忙"))
        assertEquals(3, requests.get())
        assertTrue(runCatching { service.lyrics("Another song") }.exceptionOrNull() is MusicException)
        assertEquals("An immediate new query must not bypass the cooldown", 3, requests.get())
    }

    @Test(timeout = 10_000) fun rateLimitIsNotRetriedAndDoesNotBlockTheCoverHost() = runBlocking {
        val service = provider(429 to "60", 200 to null)
        val failure = runCatching { service.lyrics("Song") }.exceptionOrNull() as MusicException
        assertEquals(MusicFailure.RATE_LIMITED, failure.kind)
        assertTrue(failure.message.orEmpty().contains("过于频繁"))
        assertEquals(1, requests.get())
        assertTrue(service.covers("Song").isEmpty())
        assertEquals(2, requests.get())
    }

    @Test(timeout = 10_000) fun longServerWaitReturnsWithoutHoldingTheSearchOpen() = runBlocking {
        val service = provider(503 to "60")
        val failure = runCatching { withTimeout(2_000) { service.lyrics("Song") } }.exceptionOrNull()
        assertTrue("Long waits should report overload, not hit the UI timeout", failure is MusicException)
        assertEquals(1, requests.get())
    }

    @Test(timeout = 10_000) fun cancellingDuringBackoffDoesNotSendAnotherRequest() = runBlocking {
        val service = provider(503 to "1", 200 to null)
        val search = async { service.lyrics("Song") }
        withTimeout(2_000) { while (requests.get() == 0) delay(10) }
        delay(100)
        search.cancelAndJoin()
        delay(1_100)
        assertTrue(search.isCancelled)
        assertEquals(1, requests.get())
    }
}
