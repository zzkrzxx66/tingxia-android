package com.tingxia.app.music

import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.provider.HttpPayload
import com.tingxia.app.music.provider.MusicHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Headers
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class MusicHttpTest {
    @Test fun requestCancellationStopsTheUnderlyingSocket() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val http = MusicHttp()
            val job = launch { http.execute(Request.Builder().url(server.url("/slow")).build()) }
            try {
                assertNotNull(withContext(Dispatchers.IO) { server.takeRequest(3, TimeUnit.SECONDS) })
                job.cancelAndJoin()
                withTimeout(3_000) {
                    while (http.client.dispatcher.runningCallsCount() != 0) delay(10)
                }
            } finally {
                job.cancelAndJoin()
                http.client.connectionPool.evictAll()
                http.client.dispatcher.executorService.shutdownNow()
            }
        }
    }

    @Test fun bodyLimitRejectsOversizedResponses() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("x".repeat(65)))
            val http = MusicHttp()
            try {
                val error = runCatching { http.execute(Request.Builder().url(server.url("/large")).build(), maxBytes = 64) }.exceptionOrNull()
                assertTrue(error is MusicException)
                assertEquals(MusicFailure.INCOMPLETE, (error as MusicException).kind)
            } finally {
                http.client.connectionPool.evictAll()
                http.client.dispatcher.executorService.shutdownNow()
            }
        }
    }

    @Test fun networkErrorsDoNotEchoAccountOrMediaResponseBodies() {
        val error = assertThrows(MusicException::class.java) {
            HttpPayload(412, "SESSDATA=secret; signed_url=private", Headers.Builder().build()).requireSuccess()
        }
        assertEquals(MusicFailure.RATE_LIMITED, error.kind)
        assertFalse(error.toString().contains("secret"))
        assertFalse(error.toString().contains("private"))
    }
}
