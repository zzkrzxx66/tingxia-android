package com.tingxia.app.music

import android.app.Application
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import com.tingxia.app.music.account.BiliAccountStore
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.model.ResolvedMusicAudio
import com.tingxia.app.music.playback.ResolvingMusicDataSource
import com.tingxia.app.music.provider.BiliMusicProvider
import com.tingxia.app.music.provider.MusicHttp
import com.tingxia.app.music.provider.BiliRequestHeaders
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

/** Opt-in probe of the reported video through the real provider and Media3 data source. */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class BiliPlaybackLiveProbeTest {
    @Test fun previewReportedVideoWithoutSeededMetadata() = kotlinx.coroutines.runBlocking {
        assumeTrue("Set TINGXIA_BILI_LIVE=1 to run", System.getenv("TINGXIA_BILI_LIVE") == "1")
        val http = MusicHttp()
        try {
            val provider = BiliMusicProvider(http, BiliAccountStore(RuntimeEnvironment.getApplication()))
            val id = System.getenv("TINGXIA_BILI_BVID") ?: "BV15dnc6jETr"
            val part = System.getenv("TINGXIA_BILI_PART")?.toIntOrNull() ?: 3
            val result = provider.previewDetails(id)
            val item = result.items.single { it.partIndex == part }
            assertEquals(id, item.videoId)
            assertTrue(item.partId.toLong() > 0)
            assertTrue(item.durationMs > 0)
            println("Bili preview: video=$id parts=${result.items.size} selected=$part cid=${item.partId} partial=${result.notice != null}")
        } finally {
            http.client.connectionPool.evictAll()
            http.client.dispatcher.executorService.shutdownNow()
        }
    }

    @Test fun readReportedVideoUsingThePlaybackDataSource() {
        assumeTrue("Set TINGXIA_BILI_LIVE=1 to run", System.getenv("TINGXIA_BILI_LIVE") == "1")
        val http = MusicHttp()
        val provider = BiliMusicProvider(http, BiliAccountStore(RuntimeEnvironment.getApplication()))
        val item = MusicItem(MusicPlatform.BILIBILI,
            System.getenv("TINGXIA_BILI_BVID") ?: "BV1A3sf6TEwx",
            System.getenv("TINGXIA_BILI_CID") ?: "43157554427",
            title = "联网播放验证",
            partIndex = System.getenv("TINGXIA_BILI_PART")?.toIntOrNull() ?: 1)
        val delegate = DefaultHttpDataSource.Factory().setUserAgent(BiliRequestHeaders.USER_AGENT)
            .setDefaultRequestProperties(BiliRequestHeaders.audio)
            .setConnectTimeoutMs(15_000).setReadTimeoutMs(25_000).createDataSource()
        val source = ResolvingMusicDataSource(delegate, item, trace = ::println) { target ->
            val audio = provider.resolve(target)
            if (System.getenv("TINGXIA_BILI_DOMESTIC_ONLY") == "1") {
                // Exercise an API-supplied domestic mirror; an Akamai success must not mask this regression.
                val urls = (listOf(audio.url) + audio.backupUrls).filter {
                    android.net.Uri.parse(it).host.orEmpty().endsWith(".bilivideo.com")
                }
                check(urls.isNotEmpty()) { "API did not supply a domestic mirror" }
                ResolvedMusicAudio(urls.first(), audio.mimeType, audio.headers, urls.drop(1))
            } else audio
        }
        try {
            for (position in listOf(0L, 65_536L)) {
                try {
                    source.open(DataSpec.Builder().setUri("tingxia-music://queue/live-probe").setPosition(position).build())
                    val bytes = source.read(ByteArray(1024), 0, 1024)
                    assertTrue("Media response was empty", bytes > 0)
                    println("Bili Media3 read: position=$position bytes=$bytes host=${source.uri?.host}")
                } finally { source.close() }
            }
        } catch (error: Exception) {
            // Exception causes/data specs can contain signed URLs; never attach the original.
            val status = (error as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            val kind = (error as? MusicException)?.kind
            throw AssertionError("Bili Media3 probe failed: ${error.javaClass.simpleName}; HTTP=$status; kind=$kind")
        } finally {
            http.client.connectionPool.evictAll()
            http.client.dispatcher.executorService.shutdownNow()
        }
    }
}
