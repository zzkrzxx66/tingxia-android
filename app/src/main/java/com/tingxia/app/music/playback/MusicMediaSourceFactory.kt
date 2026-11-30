package com.tingxia.app.music.playback

import android.net.Uri
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.ResolvedMusicAudio
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.InterruptedIOException
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.provider.MusicHttp
import com.tingxia.app.music.provider.BiliRequestHeaders
import com.tingxia.app.player.isMusicMediaId
import java.util.concurrent.atomic.AtomicBoolean

/** Book sources keep their cache policy; music uses platform headers and no persistent media cache. */
@UnstableApi
class MusicMediaSourceFactory(private val books: MediaSource.Factory, private val store: MusicPlaybackStore,
    private val resolve: suspend (MusicItem) -> ResolvedMusicAudio,
) : MediaSource.Factory {
    private val handler = Handler(Looper.getMainLooper())
    private var drm: DrmSessionManagerProvider? = null
    private var errors: LoadErrorHandlingPolicy? = null

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        if (!isMusicMediaId(mediaItem.mediaId)) return books.createMediaSource(mediaItem)
        val item = requireNotNull(MusicMediaItems.item(mediaItem)) { "Invalid music identity" }
        val started = AtomicBoolean(); val response = AtomicBoolean(); val bytes = AtomicBoolean()
        fun trace(message: String) {
            val at = SystemClock.elapsedRealtime()
            handler.post { store.trace(mediaItem.mediaId, message, at) }
        }
        val http = DefaultHttpDataSource.Factory().setUserAgent(
            if (item.platform == MusicPlatform.BILIBILI) BiliRequestHeaders.USER_AGENT else MusicHttp.USER_AGENT)
            .setConnectTimeoutMs(15_000).setReadTimeoutMs(25_000)
            .setDefaultRequestProperties(if (item.platform == MusicPlatform.BILIBILI)
                BiliRequestHeaders.audio else emptyMap())
            .setTransferListener(object : TransferListener {
                override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                    if (isNetwork && started.compareAndSet(false, true)) trace("开始媒体请求")
                }
                override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                    if (isNetwork && response.compareAndSet(false, true)) trace("收到媒体响应")
                }
                override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
                    if (isNetwork && bytesTransferred > 0 && bytes.compareAndSet(false, true)) trace("收到首批媒体数据")
                }
                override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
            })
        val sourceFactory = if (mediaItem.localConfiguration?.uri?.scheme == "tingxia-music") {
            DataSource.Factory { ResolvingMusicDataSource(http.createDataSource(), item, trace = ::trace, resolve = resolve) }
        } else http
        val factory = DefaultMediaSourceFactory(sourceFactory)
        drm?.let(factory::setDrmSessionManagerProvider)
        errors?.let(factory::setLoadErrorHandlingPolicy)
        return factory.createMediaSource(mediaItem)
    }

    override fun getSupportedTypes(): IntArray = books.supportedTypes
    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory {
        drm = provider; books.setDrmSessionManagerProvider(provider); return this
    }
    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory {
        errors = policy; books.setLoadErrorHandlingPolicy(policy); return this
    }
}

/** Media3 invokes open on its loader thread. Interrupting a replaced load cancels provider I/O. */
@UnstableApi
internal class ResolvingMusicDataSource(
    private val delegate: DataSource,
    private val item: MusicItem,
    private val trace: (String) -> Unit = {},
    private val resolve: suspend (MusicItem) -> ResolvedMusicAudio,
) : DataSource {
    @Volatile private var cachedAudio: ResolvedMusicAudio? = null

    override fun addTransferListener(listener: TransferListener) = delegate.addTransferListener(listener)
    override fun open(dataSpec: DataSpec): Long {
        trace("加载音频 · ${item.stableId} · 字节位置 ${dataSpec.position}")
        // Reuse resolved stream URLs across seeks; try mirrors first, then refresh signed URLs once.
        repeat(2) { attempt ->
            checkInterrupted()
            val audio = if (attempt == 0) {
                cachedAudio ?: resolveAudio().also { cachedAudio = it }
            } else {
                resolveAudio().also { cachedAudio = it }
            }
            val urls = (listOf(audio.url) + audio.backupUrls).distinct()
            trace("音源解析完成 · 第 ${attempt + 1} 轮 · ${urls.size} 个候选")
            urls.forEachIndexed { index, url ->
                checkInterrupted()
                // Hosts identify the failing CDN without exposing paths, signatures or IP query fields.
                val host = Uri.parse(url).host.orEmpty()
                trace("请求音源 ${index + 1}/${urls.size} · $host")
                try {
                    val length = delegate.open(dataSpec.buildUpon().setUri(url)
                        .setHttpRequestHeaders(dataSpec.httpRequestHeaders + audio.headers).build())
                    trace("音源已打开 · $host")
                    return length
                } catch (error: HttpDataSource.InvalidResponseCodeException) {
                    // DataSource requires close even when open fails, before trying another URL.
                    try { delegate.close() } catch (closeError: java.io.IOException) { error.addSuppressed(closeError) }
                    trace("媒体请求失败 · HTTP ${error.responseCode} · $host")
                    val recoverable = error.responseCode in setOf(403, 404, 410) || error.responseCode in 500..599
                    if (!recoverable || (attempt == 1 && index == urls.lastIndex)) {
                        cachedAudio = null
                        throw error
                    }
                    if (index < urls.lastIndex) trace("尝试备用音源 ${index + 1}")
                } catch (error: HttpDataSource.HttpDataSourceException) {
                    try { delegate.close() } catch (closeError: java.io.IOException) { error.addSuppressed(closeError) }
                    if (error.cause is InterruptedIOException && Thread.currentThread().isInterrupted) {
                        throw InterruptedIOException("Music request cancelled")
                    }
                    trace("媒体网络异常 · $host")
                    if (attempt == 1 && index == urls.lastIndex) {
                        cachedAudio = null
                        throw error
                    }
                    if (index < urls.lastIndex) trace("尝试备用音源 ${index + 1}")
                }
            }
            cachedAudio = null
            trace("重新解析音源")
        }
        error("No music source attempted")
    }

    private fun resolveAudio(): ResolvedMusicAudio = try { runBlocking { withTimeout(60_000) { resolve(item) } } }
    catch (cancelled: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException("Music request cancelled")
    }
    catch (cancelled: kotlinx.coroutines.CancellationException) { throw InterruptedIOException("Music request timed out or cancelled") }

    private fun checkInterrupted() {
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Music request cancelled")
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int) = delegate.read(buffer, offset, length)
    override fun getUri(): Uri? = delegate.uri
    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders
    override fun close() = delegate.close()
}
