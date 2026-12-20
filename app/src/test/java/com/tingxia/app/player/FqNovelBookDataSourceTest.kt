package com.tingxia.app.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import com.tingxia.app.data.remote.FqEndpoints
import com.tingxia.app.data.remote.FqMp4CencDecryptor
import com.tingxia.app.data.remote.FqMp4CencDecryptorTest
import com.tingxia.app.data.remote.FqNovelApi
import com.tingxia.app.data.remote.FqSpadeADecoder
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class FqNovelBookDataSourceTest {

    private lateinit var apiServer: MockWebServer
    private lateinit var cdnServer: MockWebServer

    @Before
    fun setUp() {
        apiServer = MockWebServer().apply { start() }
        cdnServer = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        runCatching { apiServer.shutdown() }
        runCatching { cdnServer.shutdown() }
    }

    @Test
    fun streamsDecryptsSeeksRefreshesExpiredCdnAndNeverLeaksApiKey() {
        val spadeAKey = "krwcxGS+GO5UpQToSq8G0XytBf1LhTDJe7Ir41adG9RmrS6ysg=="
        val aesKey = FqSpadeADecoder.decode(spadeAKey)
        val plainSamples = List(12) { idx -> ByteArray(180 + idx * 17) { b -> ((idx * 23 + b) and 0xFF).toByte() } }
        val built = FqMp4CencDecryptorTest.buildSyntheticEncryptedMp4(
            origFmt = "mp4a",
            key = aesKey,
            plainSamples = plainSamples,
            faststart = true,
        )
        val expectedFull = FqMp4CencDecryptor.decryptWhole(built.encryptedMp4, aesKey)

        val playCalls = AtomicInteger(0)
        val cdnApiKeys = mutableListOf<String?>()
        val apiToken = "secret-test-token"

        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                assertEquals(apiToken, request.getHeader("X-Api-Key"))
                val callNo = playCalls.incrementAndGet()
                val mainPath = if (callNo == 1) "/expired.m4a" else "/good.m4a"
                val backupPath = if (callNo == 1) "/expired-backup.m4a" else "/backup.m4a"
                val body = """
                    {
                      "code": 0,
                      "message": "success",
                      "data": [{
                        "main_url": "${cdnServer.url(mainPath)}",
                        "backup_url": "${cdnServer.url(backupPath)}",
                        "is_encrypt": true,
                        "encryption_key": "$spadeAKey",
                        "indate": 3600,
                        "video_model": "{\"video_duration\": 123.45, \"video_list\": [{\"volume\": {\"loudness\": -19.9, \"peak\": 0.85}}]}"
                      }]
                    }
                """.trimIndent()
                return MockResponse().setResponseCode(200).setBody(body)
            }
        }

        cdnServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                cdnApiKeys += request.getHeader("X-Api-Key")
                if (request.path?.startsWith("/expired") == true) {
                    return MockResponse().setResponseCode(403)
                }
                val bytes = built.encryptedMp4
                val range = request.getHeader("Range")
                if (range != null && range.startsWith("bytes=")) {
                    val spec = range.removePrefix("bytes=").split('-')
                    val start = spec[0].toInt()
                    val end = spec.getOrNull(1)?.takeIf { it.isNotBlank() }?.toInt()?.coerceAtMost(bytes.lastIndex)
                        ?: bytes.lastIndex
                    val slice = bytes.copyOfRange(start, end + 1)
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Range", "bytes $start-$end/${bytes.size}")
                        .addHeader("Content-Length", slice.size.toString())
                        .setBody(Buffer().write(slice))
                }
                return MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Length", bytes.size.toString())
                    .setBody(Buffer().write(bytes))
            }
        }

        val api = FqNovelApi(
            baseUrl = apiServer.url("").toString().trimEnd('/'),
            apiToken = apiToken,
        )
        val resolver = FqPlayInfoResolver(api)
        val factory = FqNovelBookDataSource.Factory(
            fallbackUpstreamFactory = DefaultHttpDataSource.Factory(),
            playInfoResolver = resolver,
            urlValidator = { it },
        )

        val uri = Uri.parse(FqEndpoints.streamUrl("7088215107158690853", "7088605907067915278", "0"))

        // 1. Full progressive read: first call hits 403 -> auto-invalidates -> second call succeeds!
        val ds1 = factory.createDataSource()
        val openedLen = ds1.open(DataSpec(uri))
        assertEquals(expectedFull.size.toLong(), openedLen)
        val actualFull = readAll(ds1, chunkSize = 73)
        ds1.close()
        assertArrayEquals(expectedFull, actualFull)
        assertEquals(2, playCalls.get())
        assertEquals(123_450L, resolver.cachedDurationMs("7088215107158690853", "7088605907067915278", "0"))
        // Quiet -19.9 LUFS track gets +5.9 dB (~1.972x) loudness compensation, and voice-level cache
        // carries over to sibling chapters of the same (book, tone) even offline.
        assertEquals(1.972f, resolver.recommendedGain("7088215107158690853", "7088605907067915278", "0"), 0.01f)
        assertEquals(1.972f, resolver.recommendedGain("7088215107158690853", "9999999999999999999", "0"), 0.01f)

        // 2. Mid-sample seek read: reuses cached playInfo + PreparedMp4 header (no extra /audio/play call).
        val seekPos = built.mdatPayloadOffset + 237L
        val seekLen = 411L
        val ds2 = factory.createDataSource()
        val seekOpened = ds2.open(DataSpec.Builder().setUri(uri).setPosition(seekPos).setLength(seekLen).build())
        assertEquals(seekLen, seekOpened)
        val actualSlice = readAll(ds2, chunkSize = 29)
        ds2.close()
        assertArrayEquals(
            expectedFull.copyOfRange(seekPos.toInt(), (seekPos + seekLen).toInt()),
            actualSlice,
        )
        assertEquals(2, playCalls.get())

        // 3. Verify X-Api-Key was NEVER leaked to CDN requests.
        assertEquals(true, cdnApiKeys.isNotEmpty())
        cdnApiKeys.forEach { assertNull(it) }
    }

    @Test
    fun supportsBackupUrlFallbackAndNonFaststartTailMoov() {
        val spadeAKey = "lLwa8WCNHcdgii7FUokr92GOLsBQuhzBVrkvxWCKKvBRiBmgoA=="
        val aesKey = FqSpadeADecoder.decode(spadeAKey)
        val plainSamples = List(8) { idx -> ByteArray(220 + idx * 13) { b -> ((idx * 19 + b * 3) and 0xFF).toByte() } }
        val built = FqMp4CencDecryptorTest.buildSyntheticEncryptedMp4(
            origFmt = "Opus",
            key = aesKey,
            plainSamples = plainSamples,
            faststart = false,
            ivSize = 8,
        )
        val expectedFull = FqMp4CencDecryptor.decryptWhole(built.encryptedMp4, aesKey)

        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = """
                    {
                      "code": 0,
                      "message": "success",
                      "data": {
                        "main_url": "${cdnServer.url("/broken-main.m4a")}",
                        "backup_url": "${cdnServer.url("/good-backup.m4a")}",
                        "is_encrypt": true,
                        "encryption_key": "$spadeAKey",
                        "indate": 3600
                      }
                    }
                """.trimIndent()
                return MockResponse().setResponseCode(200).setBody(body)
            }
        }

        cdnServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/broken-main.m4a") {
                    return MockResponse().setResponseCode(502)
                }
                val bytes = built.encryptedMp4
                val range = request.getHeader("Range")
                if (range != null && range.startsWith("bytes=")) {
                    val spec = range.removePrefix("bytes=").split('-')
                    val start = spec[0].toInt()
                    val end = spec.getOrNull(1)?.takeIf { it.isNotBlank() }?.toInt()?.coerceAtMost(bytes.lastIndex)
                        ?: bytes.lastIndex
                    val slice = bytes.copyOfRange(start, end + 1)
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Range", "bytes $start-$end/${bytes.size}")
                        .addHeader("Content-Length", slice.size.toString())
                        .setBody(Buffer().write(slice))
                }
                return MockResponse().setResponseCode(200).setBody(Buffer().write(bytes))
            }
        }

        val api = FqNovelApi(baseUrl = apiServer.url("").toString().trimEnd('/'), apiToken = "")
        val resolver = FqPlayInfoResolver(api)
        val factory = FqNovelBookDataSource.Factory(
            fallbackUpstreamFactory = DefaultHttpDataSource.Factory(),
            playInfoResolver = resolver,
            urlValidator = { it },
        )
        val uri = Uri.parse(FqEndpoints.streamUrl("6982529841564224526", "6982735801973113351", "96"))
        val ds = factory.createDataSource()
        assertEquals(expectedFull.size.toLong(), ds.open(DataSpec(uri)))
        val actual = readAll(ds, chunkSize = 53)
        ds.close()
        assertArrayEquals(expectedFull, actual)
    }

    @Test
    fun passesThroughPlainAudioAndNonFqNovelUris() {
        val plainAudio = ByteArray(1024) { (it * 7).toByte() }
        val otherAudio = ByteArray(512) { (it * 11).toByte() }

        apiServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = """
                    {
                      "code": 0,
                      "message": "success",
                      "data": [{
                        "main_url": "${cdnServer.url("/plain.m4a")}",
                        "is_encrypt": false
                      }]
                    }
                """.trimIndent()
                return MockResponse().setResponseCode(200).setBody(body)
            }
        }
        cdnServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val payload = if (request.path == "/plain.m4a") plainAudio else otherAudio
                return MockResponse().setResponseCode(200).setBody(Buffer().write(payload))
            }
        }

        val api = FqNovelApi(baseUrl = apiServer.url("").toString().trimEnd('/'), apiToken = "")
        val factory = FqNovelBookDataSource.Factory(
            fallbackUpstreamFactory = DefaultHttpDataSource.Factory(),
            playInfoResolver = FqPlayInfoResolver(api),
            urlValidator = { it },
        )

        // 1. Plain (unencrypted) fqnovel stream
        val dsPlain = factory.createDataSource()
        val fqUri = Uri.parse(FqEndpoints.streamUrl("100", "200", "0"))
        assertEquals(plainAudio.size.toLong(), dsPlain.open(DataSpec(fqUri)))
        assertArrayEquals(plainAudio, readAll(dsPlain, 128))
        dsPlain.close()

        // 2. Non-fqnovel HTTP URI goes straight to fallbackDelegate
        val dsOther = factory.createDataSource()
        val httpUri = Uri.parse(cdnServer.url("/other.mp3").toString())
        assertEquals(otherAudio.size.toLong(), dsOther.open(DataSpec(httpUri)))
        assertArrayEquals(otherAudio, readAll(dsOther, 128))
        dsOther.close()
    }

    private fun readAll(ds: androidx.media3.datasource.DataSource, chunkSize: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(chunkSize)
        while (true) {
            val n = ds.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
