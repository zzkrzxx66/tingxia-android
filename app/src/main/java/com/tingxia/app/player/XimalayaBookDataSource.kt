package com.tingxia.app.player

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.tingxia.app.data.remote.FqEndpoints
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.data.remote.ximalaya.XimalayaException
import com.tingxia.app.ximalaya.XimalayaErrorMapper
import com.tingxia.app.ximalaya.XimalayaSessionManager
import io.github.marckuku.listentime.core.model.XmlyException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Upstream [DataSource] for remote audiobooks inside [CacheManager]:
 * - Routes `ximalaya://track/{trackId}` through [XimalayaSessionManager.resolveTrackUrl]
 *   (supporting anonymous public free streams as well as logged-in VIP / authorized / listening-time
 *   streams via Listen Time's XmlyPlayback) onto a clean headerless HTTP client (never leaking
 *   unrelated API headers to `xmcdn.com`), retrying once on 403/404/410 with a freshly resolved URL.
 * - Passes all other URIs (e.g., FqNovel HTTP URLs) straight to [defaultHttpDelegate].
 */
@UnstableApi
internal class XimalayaBookDataSource(
    private val defaultHttpDelegate: DataSource,
    private val ximalayaHttpDelegate: DataSource,
    private val ximalayaSession: XimalayaSessionManager,
    private val urlValidator: (String) -> String = FqEndpoints::validateCdnUrl,
) : DataSource {

    private var activeDelegate: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        defaultHttpDelegate.addTransferListener(transferListener)
        ximalayaHttpDelegate.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        if (dataSpec.uri.scheme != XimalayaEndpoints.SCHEME) {
            activeDelegate = defaultHttpDelegate
            return defaultHttpDelegate.open(dataSpec)
        }
        val trackId = XimalayaEndpoints.parseTrackIdFromUri(dataSpec.uri.toString())
            ?: throw IOException("无效的喜马拉雅音频地址")

        activeDelegate = ximalayaHttpDelegate
        ximalayaSession.recordLastPlaybackError(null)
        repeat(2) { attempt ->
            if (Thread.currentThread().isInterrupted) {
                throw InterruptedIOException("Ximalaya audio load cancelled")
            }
            val resolvedUrl = resolveRedirectToHttps(
                normalizeXimalayaCdnUrl(resolveUrl(trackId, allowCache = attempt == 0)),
            )
            val resolvedSpec = dataSpec.buildUpon()
                .setUri(Uri.parse(resolvedUrl))
                .build()
            try {
                val len = ximalayaHttpDelegate.open(resolvedSpec)
                ximalayaHttpDelegate.uri?.toString()?.let(::validateMediaUrl)
                return len
            } catch (error: HttpDataSource.CleartextNotPermittedException) {
                try {
                    ximalayaHttpDelegate.close()
                } catch (closeErr: IOException) {
                    error.addSuppressed(closeErr)
                }
                ximalayaSession.invalidateTrackUrlCache(trackId)
                ximalayaSession.recordLastPlaybackError("喜马拉雅音频线路明文受限，请重试或切换章节")
                throw error
            } catch (error: HttpDataSource.InvalidResponseCodeException) {
                try {
                    ximalayaHttpDelegate.close()
                } catch (closeErr: IOException) {
                    error.addSuppressed(closeErr)
                }
                val expired = error.responseCode in setOf(403, 404, 410)
                if (!expired || attempt == 1) {
                    ximalayaSession.invalidateTrackUrlCache(trackId)
                    ximalayaSession.recordLastPlaybackError("喜马拉雅音频流访问被拒绝（HTTP ${error.responseCode}），请检查账号听时或重试")
                    throw error
                }
                ximalayaSession.invalidateTrackUrlCache(trackId)
            } catch (error: IOException) {
                try {
                    ximalayaHttpDelegate.close()
                } catch (closeErr: IOException) {
                    error.addSuppressed(closeErr)
                }
                ximalayaSession.recordLastPlaybackError(error.message?.takeIf { it.isNotBlank() } ?: "喜马拉雅音频连接失败")
                throw error
            }
        }
        throw IOException("未能打开喜马拉雅音频流")
    }

    private fun normalizeXimalayaCdnUrl(raw: String): String {
        val trimmed = raw.trim()
        val withScheme = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        val uri = Uri.parse(withScheme)
        val host = uri.host?.lowercase().orEmpty()
        return if (uri.scheme.equals("http", ignoreCase = true) &&
            (
                host == "xmcdn.com" || host.endsWith(".xmcdn.com") ||
                    host == "ximalaya.com" || host.endsWith(".ximalaya.com")
                )
        ) {
            uri.buildUpon().scheme("https").build().toString()
        } else {
            withScheme
        }
    }

    /**
     * Ximalaya's `/mobile/redirect/free/play/{trackId}` endpoint frequently returns a 302
     * pointing to `http://audiopay.cos.tx.xmcdn.com/...`. Resolve those redirect hops up front
     * (without leaking any API credentials) and upgrade the target CDN URL to HTTPS before
     * handing it to Media3's [DefaultHttpDataSource].
     */
    private fun resolveRedirectToHttps(initialUrl: String): String {
        var current = validateMediaUrl(initialUrl)
        repeat(MAX_REDIRECT_HOPS) {
            val parsed = Uri.parse(current)
            val host = parsed.host?.lowercase().orEmpty()
            val isRedirectEndpoint = host == "mobile.ximalaya.com" &&
                parsed.path.orEmpty().startsWith("/mobile/redirect/")
            if (!isRedirectEndpoint) return current
            val nextLocation = peekRedirectLocation(current) ?: return current
            current = validateMediaUrl(normalizeXimalayaCdnUrl(nextLocation))
        }
        return current
    }

    private fun peekRedirectLocation(url: String): String? {
        var conn: HttpURLConnection? = null
        val resolved = try {
            conn = (URL(url).openConnection() as? HttpURLConnection) ?: return null
            conn.instanceFollowRedirects = false
            conn.requestMethod = "GET"
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("User-Agent", XIMALAYA_MEDIA_UA)
            val code = conn.responseCode
            if (code in 300..308) {
                val loc = conn.getHeaderField("Location")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                URL(URL(url), loc).toString()
            } else {
                null
            }
        } catch (_: IOException) {
            null
        } finally {
            conn?.disconnect()
        }
        return resolved?.let { validateMediaUrl(normalizeXimalayaCdnUrl(it)) }
    }

    private fun validateMediaUrl(url: String): String = try {
        urlValidator(url)
    } catch (e: IllegalArgumentException) {
        throw IOException("喜马拉雅音频地址不受信任", e)
    }

    private fun resolveUrl(trackId: String, allowCache: Boolean): String = try {
        runBlocking {
            withTimeout(30_000L) {
                ximalayaSession.resolveTrackUrl(trackId, allowCache = allowCache)
            }
        }
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException("Ximalaya audio resolution cancelled")
    } catch (e: CancellationException) {
        ximalayaSession.recordLastPlaybackError("喜马拉雅音频地址解析超时，请重试")
        throw InterruptedIOException("Ximalaya audio resolution timed out")
    } catch (e: XmlyException) {
        val msg = XimalayaErrorMapper.messageFor(e)
        ximalayaSession.recordLastPlaybackError(msg)
        throw IOException(msg, e)
    } catch (e: XimalayaException) {
        val msg = e.message ?: "喜马拉雅音频解析失败"
        ximalayaSession.recordLastPlaybackError(msg)
        throw IOException(msg, e)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val delegate = activeDelegate ?: return androidx.media3.common.C.RESULT_END_OF_INPUT
        return delegate.read(buffer, offset, length)
    }

    override fun getUri(): Uri? = activeDelegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        activeDelegate?.responseHeaders ?: emptyMap()

    override fun close() {
        val delegate = activeDelegate
        activeDelegate = null
        delegate?.close()
    }

    class Factory(
        private val defaultUpstreamFactory: DataSource.Factory,
        private val ximalayaSession: XimalayaSessionManager,
        connectTimeoutMs: Int = DefaultHttpDataSource.DEFAULT_CONNECT_TIMEOUT_MILLIS,
        readTimeoutMs: Int = DefaultHttpDataSource.DEFAULT_READ_TIMEOUT_MILLIS,
    ) : DataSource.Factory {
        private val ximalayaHttpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(XIMALAYA_MEDIA_UA)
            .setAllowCrossProtocolRedirects(false)
            .setConnectTimeoutMs(connectTimeoutMs)
            .setReadTimeoutMs(readTimeoutMs)

        override fun createDataSource(): DataSource = XimalayaBookDataSource(
            defaultHttpDelegate = defaultUpstreamFactory.createDataSource(),
            ximalayaHttpDelegate = ximalayaHttpFactory.createDataSource(),
            ximalayaSession = ximalayaSession,
        )
    }

    private companion object {
        const val XIMALAYA_MEDIA_UA = "ting_3.4.10.3(Android,30)"
        const val MAX_REDIRECT_HOPS = 3
    }
}
