package com.tingxia.app.music

import android.app.Application
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.ResolvingMusicDataSource
import com.tingxia.app.music.playback.musicPlaybackErrorMessage
import com.tingxia.app.music.provider.BiliAudioStreams
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.json.JSONObject
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MusicAudioRecoveryTest {
    private val song = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "28139389900", title = "song")
    private fun spec() = DataSpec.Builder().setUri("tingxia-music://queue/song").setPosition(2).setLength(2)
        .setHttpRequestHeaders(mapOf("X-Request" to "retained")).build()
    private fun delegate() = DefaultHttpDataSource.Factory().setConnectTimeoutMs(2_000).setReadTimeoutMs(2_000).createDataSource()
    private fun success() = MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 2-3/4").setBody("cd")
    private fun audio(server: MockWebServer, path: String = "/primary") = ResolvedMusicAudio(
        server.url(path).toString(), "audio/mp4", mapOf("Referer" to "https://www.bilibili.com/", "User-Agent" to "music-test"),
        listOf(server.url("/backup").toString()),
    )

    @Test fun biliInitialRequestUsesRangeAndSeekingOverridesIt() {
        // Use the production stream parser's headers, then exercise Media3's actual HTTP requests.
        val parsed = BiliAudioStreams.parse(JSONObject("""{"dash":{"audio":[{
            "baseUrl":"https://edge.bilivideo.com/audio", "codecs":"mp4a.40.2"
        }]}}"""))
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 0-3/4").setBody("abcd"))
            server.enqueue(success())
            var resolutions = 0
            val source = ResolvingMusicDataSource(delegate(), song) {
                resolutions++
                ResolvedMusicAudio(server.url("/audio").toString(), parsed.mimeType, parsed.headers)
            }
            try {
                source.open(DataSpec.Builder().setUri("tingxia-music://queue/song").build())
                assertEquals(4, source.read(ByteArray(4), 0, 4))
                source.close()
                assertEquals(2L, source.open(spec()))
                val bytes = ByteArray(2)
                assertEquals(2, source.read(bytes, 0, 2))
                assertEquals("cd", String(bytes))
                // Seeking reuses the already-resolved URL without hitting provider APIs again.
                assertEquals(1, resolutions)
                for (range in listOf("bytes=0-", "bytes=2-3")) {
                    val request = requireNotNull(server.takeRequest(2, TimeUnit.SECONDS))
                    assertEquals(range, request.getHeader("Range"))
                    assertTrue(request.getHeader("User-Agent").orEmpty().contains("Windows NT 10.0"))
                    assertEquals("https://www.bilibili.com/", request.getHeader("Referer"))
                }
            } finally { source.close() }
        }
    }

    @Test fun primary403FallsBackWithTheSameRangeAndHeaders() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403)); server.enqueue(success())
            var resolutions = 0
            val source = ResolvingMusicDataSource(delegate(), song) { resolutions++; audio(server) }
            try {
                assertEquals(2L, source.open(spec()))
                val bytes = ByteArray(2)
                assertEquals(2, source.read(bytes, 0, 2))
                assertEquals("cd", String(bytes))
                assertEquals(server.url("/backup").toString(), source.uri.toString())
                assertEquals(1, resolutions)
                for (path in listOf("/primary", "/backup")) {
                    val request = requireNotNull(server.takeRequest(2, TimeUnit.SECONDS))
                    assertEquals(path, request.path)
                    assertEquals("bytes=2-3", request.getHeader("Range"))
                    assertEquals("https://www.bilibili.com/", request.getHeader("Referer"))
                    assertEquals("music-test", request.getHeader("User-Agent"))
                    assertEquals("retained", request.getHeader("X-Request"))
                }
            } finally { source.close() }
        }
    }

    @Test fun expiredPrimaryAndBackupRefreshOnceAtTheOriginalPosition() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404)); server.enqueue(MockResponse().setResponseCode(410)); server.enqueue(success())
            var resolutions = 0
            val source = ResolvingMusicDataSource(delegate(), song) { audio(server, if (++resolutions == 1) "/primary" else "/fresh") }
            try {
                assertEquals(2L, source.open(spec()))
                assertEquals(2, resolutions)
                assertEquals(3, server.requestCount)
                repeat(2) { server.takeRequest(2, TimeUnit.SECONDS) }
                val request = requireNotNull(server.takeRequest(2, TimeUnit.SECONDS))
                assertEquals("/fresh", request.path)
                assertEquals("bytes=2-3", request.getHeader("Range"))
            } finally { source.close() }
        }
    }

    @Test fun exhaustedMirrorsStopAndRetainTheLastHttpStatusWithoutSecrets() {
        MockWebServer().use { server ->
            listOf(403, 404, 410, 503).forEach { server.enqueue(MockResponse().setResponseCode(it).setBody("private-response")) }
            var resolutions = 0
            val traces = mutableListOf<String>()
            val source = ResolvingMusicDataSource(delegate(), song, trace = { traces += it }) {
                resolutions++; audio(server, "/primary?sign=secret")
            }
            try {
                val error = assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { source.open(spec()) }
                assertEquals(503, error.responseCode)
                assertEquals(2, resolutions)
                assertEquals(4, server.requestCount)
                val message = musicPlaybackErrorMessage(PlaybackException("source failed", error, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
                assertTrue(message.contains("HTTP 503"))
                assertTrue(traces.any { it.contains("HTTP 403") })
                assertTrue(traces.any { it.contains("重新解析") })
                assertFalse((traces + message).any { it.contains("secret") || it.contains("private-response") || it.contains("/primary") })
            } finally { source.close() }
        }
    }

    @Test fun authenticationRateLimitAndInvalidRangeDoNotTryMoreUrls() {
        for (status in listOf(401, 412, 429, 416)) {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setResponseCode(status))
                var resolutions = 0
                val source = ResolvingMusicDataSource(delegate(), song) { resolutions++; audio(server) }
                try {
                    val error = assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { source.open(spec()) }
                    assertEquals(status, error.responseCode)
                    assertEquals(1, resolutions)
                    assertEquals(1, server.requestCount)
                    val message = musicPlaybackErrorMessage(PlaybackException("source failed", error, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
                    assertTrue(message.contains("HTTP $status"))
                } finally { source.close() }
            }
        }
    }

    @Test fun cancellationAfterAFailedRequestPreventsFallbackAndRefresh() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403))
            var resolutions = 0
            val source = ResolvingMusicDataSource(delegate(), song, trace = {
                if (it.startsWith("媒体请求失败")) Thread.currentThread().interrupt()
            }) { resolutions++; audio(server) }
            val error = AtomicReference<Throwable?>()
            val loader = Thread {
                try { source.open(spec()) } catch (failure: Throwable) { error.set(failure) } finally { source.close() }
            }
            loader.start(); loader.join(5_000)
            try {
                assertFalse(loader.isAlive)
                assertTrue(error.get() is InterruptedIOException)
                assertEquals(1, resolutions)
                assertEquals(1, server.requestCount)
            } finally { loader.interrupt() }
        }
    }

    @Test fun providerFailureKeepsItsControlledMessage() {
        val failure = MusicException(MusicFailure.LOGIN, "B 站登录已失效，请重新登录")
        assertEquals(failure.message, musicPlaybackErrorMessage(PlaybackException("source failed", failure, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)))
    }
}
