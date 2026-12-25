package com.tingxia.app.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.tingxia.app.data.remote.FqAudioPlayInfo
import com.tingxia.app.data.remote.FqEndpoints
import com.tingxia.app.data.remote.FqMp4CencDecryptor
import com.tingxia.app.data.remote.FqSpadeADecoder
import com.tingxia.app.data.remote.FqStreamTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import javax.crypto.Cipher

/**
 * Upstream [DataSource] for FqNovel audiobooks (`fqnovel://stream/{audioBookId}/{itemId}?toneId={tone}`):
 *
 * 1. Resolves short-lived CDN URLs + `spade_a` key via [FqPlayInfoResolver] (`/audio/play`).
 * 2. Downloads the MP4 `moov` header directly from the CDN over a clean headerless HTTP client
 *    (never leaking `X-Api-Key` to third-party CDNs), falling back to `backup_url` and refreshing
 *    playinfo once on expired 403/404/410 links.
 * 3. Streams & decrypts ISO-BMFF CENC (`AES-128-CTR`) audio samples on-the-fly with full
 *    byte-range seeking support and zero FFmpeg dependency.
 * 4. Passes all non-`fqnovel://` URIs straight to [fallbackDelegate].
 */
@UnstableApi
internal class FqNovelBookDataSource(
    private val fallbackDelegate: DataSource,
    private val cdnHttpFactory: HttpDataSource.Factory,
    private val playInfoResolver: FqPlayInfoResolver,
    private val urlValidator: (String) -> String = FqEndpoints::validateCdnUrl,
) : DataSource {

    private val transferListeners = mutableListOf<TransferListener>()

    private var delegatedToFallback: Boolean = false
    private var plainDelegate: HttpDataSource? = null

    private var activeSpec: DataSpec? = null
    private var activeTarget: FqStreamTarget? = null
    private var activePlayInfo: FqAudioPlayInfo? = null
    private var activePrepared: FqMp4CencDecryptor.PreparedMp4? = null
    private var activeFullDecrypted: ByteArray? = null
    private var activeCipher: Cipher? = null
    private var bodyStream: HttpDataSource? = null
    private var bodyStreamPos: Long = -1L
    private var currentPos: Long = 0L
    private var bytesRemaining: Long = 0L
    private var transferStarted: Boolean = false
    private var responseHeadersMap: Map<String, List<String>> = emptyMap()

    override fun addTransferListener(transferListener: TransferListener) {
        if (transferListener !in transferListeners) {
            transferListeners += transferListener
        }
        fallbackDelegate.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        if (dataSpec.uri.scheme != FqEndpoints.SCHEME) {
            delegatedToFallback = true
            return fallbackDelegate.open(dataSpec)
        }
        delegatedToFallback = false
        val target = FqEndpoints.parseStreamUri(dataSpec.uri.toString())
            ?: throw IOException("无效的番茄音频地址")

        notifyInitializing(dataSpec)

        var lastError: IOException? = null
        for (attempt in 0..1) {
            checkInterrupted()
            val playInfo = resolvePlayInfo(target, allowCache = attempt == 0)
            val urls = validatedUrls(playInfo)
            if (urls.isEmpty()) {
                throw IOException("番茄音频没有可用的下载地址")
            }

            // Plain (unencrypted) audio: delegate straight to the clean CDN HTTP client.
            if (!playInfo.isEncrypt || playInfo.encryptionKey.isNullOrBlank()) {
                try {
                    return openPlain(dataSpec, urls)
                } catch (expired: ExpiredCdnUrlException) {
                    lastError = expired
                    if (attempt == 0) {
                        playInfoResolver.invalidate(target.audioBookId, target.itemId, target.toneId)
                        continue
                    }
                    throw expired
                }
            }

            val aesKey = try {
                FqSpadeADecoder.decode(playInfo.encryptionKey)
            } catch (e: IllegalArgumentException) {
                throw IOException("番茄音频密钥解析失败：${e.message}", e)
            }

            try {
                return openEncrypted(dataSpec, target, playInfo, urls, aesKey, allowCachedHeader = attempt == 0)
            } catch (expired: ExpiredCdnUrlException) {
                closeInternalStreams()
                lastError = expired
                if (attempt == 0) {
                    playInfoResolver.invalidate(target.audioBookId, target.itemId, target.toneId)
                    continue
                }
                throw expired
            } catch (e: IOException) {
                closeInternalStreams()
                throw e
            }
        }
        throw lastError ?: IOException("未能打开番茄音频流")
    }

    private fun openPlain(dataSpec: DataSpec, urls: List<String>): Long {
        var lastError: IOException? = null
        var sawExpired = false
        for (url in urls) {
            checkInterrupted()
            val ds = cdnHttpFactory.createDataSource()
            val resolvedSpec = dataSpec.buildUpon().setUri(Uri.parse(url)).build()
            try {
                val len = ds.open(resolvedSpec)
                validateOpenedUri(ds)
                plainDelegate = ds
                activeSpec = dataSpec
                responseHeadersMap = ds.responseHeaders
                transferStarted = true
                notifyStart(dataSpec)
                return len
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                runCatching { ds.close() }
                if (e.responseCode in EXPIRED_STATUS_CODES) sawExpired = true
                lastError = e
            } catch (e: IOException) {
                runCatching { ds.close() }
                lastError = e
            }
        }
        if (sawExpired) throw ExpiredCdnUrlException("番茄音频链接已过期", lastError)
        throw lastError ?: IOException("番茄音频连接失败")
    }

    private fun openEncrypted(
        dataSpec: DataSpec,
        target: FqStreamTarget,
        playInfo: FqAudioPlayInfo,
        urls: List<String>,
        aesKey: ByteArray,
        allowCachedHeader: Boolean,
    ): Long {
        var prepared = if (allowCachedHeader) {
            playInfoResolver.getCachedHeader(target.audioBookId, target.itemId, target.toneId)
        } else {
            null
        }
        var fullDecrypted: ByteArray? = null

        if (prepared == null) {
            when (val loaded = loadPreparedFromCdn(urls, aesKey)) {
                is LoadedHeader.Streaming -> {
                    prepared = loaded.prepared
                    playInfoResolver.putCachedHeader(target.audioBookId, target.itemId, target.toneId, prepared)
                }
                is LoadedHeader.WholeBuffer -> {
                    fullDecrypted = loaded.decrypted
                }
            }
        }

        val totalLength = fullDecrypted?.size?.toLong() ?: prepared!!.totalFileSize
        if (dataSpec.position < 0L || (totalLength > 0L && dataSpec.position >= totalLength)) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        val available = (totalLength - dataSpec.position).coerceAtLeast(0L)
        val remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, available)
        } else {
            available
        }

        activeSpec = dataSpec
        activeTarget = target
        activePlayInfo = playInfo
        activePrepared = prepared
        activeFullDecrypted = fullDecrypted
        activeCipher = prepared?.createCipher()
        currentPos = dataSpec.position
        bytesRemaining = remaining
        responseHeadersMap = mapOf(
            "Content-Type" to listOf("audio/mp4"),
            "Content-Length" to listOf(totalLength.toString()),
            "Accept-Ranges" to listOf("bytes"),
        )

        // If the requested range starts outside any cached prefix/moov region, open the CDN
        // Range stream right here so expired 403/404/410 URLs trigger the clean retry in open().
        if (fullDecrypted == null && remaining > 0L && !isServedFromMemory(prepared!!, currentPos)) {
            openBodyStream(urls, currentPos, remaining)
        }

        transferStarted = true
        notifyStart(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (delegatedToFallback) return fallbackDelegate.read(buffer, offset, length)
        val plain = plainDelegate
        if (plain != null) {
            val n = plain.read(buffer, offset, length)
            if (n > 0) notifyBytesTransferred(n)
            return n
        }
        if (length == 0) return 0
        if (bytesRemaining <= 0L) return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), bytesRemaining).toInt()

        val full = activeFullDecrypted
        if (full != null) {
            val avail = (full.size - currentPos).coerceAtLeast(0L)
            if (avail <= 0L) return C.RESULT_END_OF_INPUT
            val copyLen = minOf(toRead.toLong(), avail).toInt()
            System.arraycopy(full, currentPos.toInt(), buffer, offset, copyLen)
            currentPos += copyLen
            bytesRemaining -= copyLen
            notifyBytesTransferred(copyLen)
            return copyLen
        }

        val prepared = activePrepared ?: return C.RESULT_END_OF_INPUT

        // 1. Serve from cached faststart prefix if available.
        val prefix = prepared.prefixBytes
        if (prefix != null && currentPos < prefix.size.toLong()) {
            val copyLen = minOf(toRead.toLong(), prefix.size.toLong() - currentPos).toInt()
            System.arraycopy(prefix, currentPos.toInt(), buffer, offset, copyLen)
            currentPos += copyLen
            bytesRemaining -= copyLen
            notifyBytesTransferred(copyLen)
            return copyLen
        }

        // 2. Serve from patched `moov` if currentPos lies inside `moov` (e.g. non-faststart tail moov).
        val moovStart = prepared.moovFileOffset
        val moovEnd = moovStart + prepared.patchedMoov.size
        if (currentPos in moovStart until moovEnd) {
            val copyLen = minOf(toRead.toLong(), moovEnd - currentPos).toInt()
            System.arraycopy(prepared.patchedMoov, (currentPos - moovStart).toInt(), buffer, offset, copyLen)
            currentPos += copyLen
            bytesRemaining -= copyLen
            notifyBytesTransferred(copyLen)
            return copyLen
        }

        // 3. Stream from CDN body and decrypt in-place.
        val stream = ensureBodyStream()
        val readStartPos = currentPos
        val clampedToRead = if (currentPos < moovStart) {
            minOf(toRead.toLong(), moovStart - currentPos).toInt()
        } else {
            toRead
        }
        val n = stream.read(buffer, offset, clampedToRead)
        if (n == C.RESULT_END_OF_INPUT) {
            bytesRemaining = 0L
            return C.RESULT_END_OF_INPUT
        }
        if (n > 0) {
            prepared.decryptSliceInPlace(readStartPos, buffer, offset, n, activeCipher)
            currentPos += n
            bodyStreamPos += n
            bytesRemaining -= n
            notifyBytesTransferred(n)
        }
        return n
    }

    private fun ensureBodyStream(): HttpDataSource {
        val existing = bodyStream
        if (existing != null && bodyStreamPos == currentPos) {
            return existing
        }
        closeBodyStream()
        val target = activeTarget ?: throw IOException("番茄音频会话已关闭")
        val initialInfo = activePlayInfo ?: resolvePlayInfo(target, allowCache = true)
        var urls = validatedUrls(initialInfo)
        try {
            openBodyStream(urls, currentPos, bytesRemaining)
        } catch (expired: ExpiredCdnUrlException) {
            playInfoResolver.invalidate(target.audioBookId, target.itemId, target.toneId)
            val refreshed = resolvePlayInfo(target, allowCache = false)
            activePlayInfo = refreshed
            urls = validatedUrls(refreshed)
            if (urls.isEmpty()) throw expired
            openBodyStream(urls, currentPos, bytesRemaining)
        }
        return bodyStream ?: throw IOException("未能建立番茄音频连接")
    }

    private fun openBodyStream(urls: List<String>, position: Long, length: Long) {
        var lastError: IOException? = null
        var sawExpired = false
        for (url in urls) {
            checkInterrupted()
            val ds = cdnHttpFactory.createDataSource()
            val spec = DataSpec.Builder()
                .setUri(Uri.parse(url))
                .setPosition(position)
                .setLength(length)
                .build()
            try {
                ds.open(spec)
                validateOpenedUri(ds)
                if (position > 0L) {
                    val contentRange = findHeaderIgnoreCase(ds.responseHeaders, "Content-Range")
                    val rangeInfo = parseContentRange(contentRange)
                    if (rangeInfo == null || rangeInfo.start != position) {
                        throw IOException(
                            "番茄音频流分段响应异常（期望偏移 $position，实际响应 ${contentRange ?: "HTTP 200"}）",
                        )
                    }
                }
                bodyStream = ds
                bodyStreamPos = position
                return
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                runCatching { ds.close() }
                if (e.responseCode in EXPIRED_STATUS_CODES) sawExpired = true
                lastError = e
            } catch (e: IOException) {
                runCatching { ds.close() }
                lastError = e
            }
        }
        if (sawExpired) throw ExpiredCdnUrlException("番茄音频链接已过期", lastError)
        throw lastError ?: IOException("番茄音频下载失败")
    }

    private sealed interface LoadedHeader {
        data class Streaming(val prepared: FqMp4CencDecryptor.PreparedMp4) : LoadedHeader
        data class WholeBuffer(val decrypted: ByteArray) : LoadedHeader
    }

    private fun loadPreparedFromCdn(urls: List<String>, aesKey: ByteArray): LoadedHeader {
        var lastError: IOException? = null
        var sawExpired = false
        for (url in urls) {
            checkInterrupted()
            try {
                return loadPreparedFromUrl(url, aesKey)
            } catch (e: ExpiredCdnUrlException) {
                sawExpired = true
                lastError = e
            } catch (e: IOException) {
                lastError = e
            }
        }
        if (sawExpired) throw ExpiredCdnUrlException("番茄音频链接已过期", lastError)
        throw lastError ?: IOException("番茄音频元数据读取失败")
    }

    private fun loadPreparedFromUrl(url: String, aesKey: ByteArray): LoadedHeader {
        val probe = fetchRange(url, 0L, INITIAL_PROBE_BYTES.toLong())
        val totalSize = probe.totalSize
        // Non-Range server (HTTP 200 without Content-Range): probe already downloaded the full body.
        if (!probe.isPartial) {
            val decrypted = FqMp4CencDecryptor.decryptWhole(probe.bytes, aesKey)
            return LoadedHeader.WholeBuffer(decrypted)
        }
        if (totalSize <= 0L) {
            throw IOException("番茄音频分段响应缺少文件总大小")
        }
        if (probe.bytes.size.toLong() >= totalSize) {
            val decrypted = FqMp4CencDecryptor.decryptWhole(probe.bytes, aesKey)
            return LoadedHeader.WholeBuffer(decrypted)
        }

        // Walk top-level MP4 boxes to locate `moov`.
        var cursor = 0L
        var moovHeader: FqMp4CencDecryptor.BoxHeader? = null
        var steps = 0
        while (cursor + 8L <= totalSize && steps++ < MAX_TOP_LEVEL_BOXES) {
            val header = if (cursor + 16L <= probe.bytes.size.toLong()) {
                FqMp4CencDecryptor.readBoxHeader(probe.bytes, cursor.toInt(), cursor, totalSize)
            } else {
                val slice = fetchRange(url, cursor, 16L).bytes
                FqMp4CencDecryptor.readBoxHeader(slice, 0, cursor, totalSize)
            } ?: break

            if (header.type == "moov") {
                moovHeader = header
                break
            }
            if (header.totalSize <= 0L || header.endOffset > totalSize) break
            cursor = header.endOffset
        }

        val moov = moovHeader ?: throw IOException("番茄音频缺少 MP4 moov 容器头")
        if (moov.totalSize > MAX_MOOV_BYTES) {
            throw IOException("番茄音频容器头过大（${moov.totalSize} bytes）")
        }

        val moovStart = moov.fileOffset
        val moovSize = moov.totalSize.toInt()
        val moovEnd = moov.endOffset

        return if (moovEnd <= MAX_FASTSTART_PREFIX_BYTES) {
            // Faststart MP4 (99.9% of chapters): keep 0..<moovEnd in memory as patched prefix.
            val prefixLen = maxOf(probe.bytes.size, moovEnd.toInt())
            val prefix = ByteArray(prefixLen)
            System.arraycopy(probe.bytes, 0, prefix, 0, probe.bytes.size)
            if (prefixLen > probe.bytes.size) {
                val rest = fetchRange(url, probe.bytes.size.toLong(), (prefixLen - probe.bytes.size).toLong()).bytes
                if (rest.size < prefixLen - probe.bytes.size) {
                    throw IOException("番茄音频容器头读取不完整")
                }
                System.arraycopy(rest, 0, prefix, probe.bytes.size, prefixLen - probe.bytes.size)
            }
            val moovBytes = prefix.copyOfRange(moovStart.toInt(), moovEnd.toInt())
            val prepared = FqMp4CencDecryptor.parseMoov(
                moovBytes = moovBytes,
                moovFileOffset = moovStart,
                totalFileSize = totalSize,
                aesKey = aesKey,
                prefixBytes = prefix,
            )
            LoadedHeader.Streaming(prepared)
        } else {
            // Non-faststart MP4 (`moov` at tail): fetch `moov` via Range and stream-decrypt `mdat`.
            val moovBytes = fetchRange(url, moovStart, moovSize.toLong()).bytes
            if (moovBytes.size < moovSize) {
                throw IOException("番茄音频尾部容器头读取不完整")
            }
            val prepared = FqMp4CencDecryptor.parseMoov(
                moovBytes = moovBytes,
                moovFileOffset = moovStart,
                totalFileSize = totalSize,
                aesKey = aesKey,
                prefixBytes = null,
            )
            LoadedHeader.Streaming(prepared)
        }
    }

    private data class RangeResult(
        val bytes: ByteArray,
        val totalSize: Long,
        val isPartial: Boolean,
    )

    private fun fetchRange(url: String, position: Long, length: Long): RangeResult {
        checkInterrupted()
        val ds = cdnHttpFactory.createDataSource()
        val spec = DataSpec.Builder()
            .setUri(Uri.parse(url))
            .setPosition(position)
            .setLength(length)
            .build()
        try {
            val openedLen = ds.open(spec)
            validateOpenedUri(ds)
            val headers = ds.responseHeaders
            val contentRange = findHeaderIgnoreCase(headers, "Content-Range")
            val rangeInfo = parseContentRange(contentRange)
            val totalFromRange = rangeInfo?.total ?: -1L
            val isPartial = rangeInfo != null
            if (position > 0L && (rangeInfo == null || rangeInfo.start != position)) {
                throw IOException(
                    "番茄音频分段读取失败（期望偏移 $position，实际响应 ${contentRange ?: "HTTP 200"}）",
                )
            }
            if (position == 0L && rangeInfo != null && rangeInfo.total == null) {
                throw IOException("番茄音频分段响应缺少文件总大小（$contentRange）")
            }
            val maxBytes = if (isPartial) {
                minOf(length, MAX_MOOV_BYTES.toLong()).toInt()
            } else {
                MAX_NON_RANGE_BYTES
            }
            val out = ByteArrayOutputStream(if (openedLen in 1L..maxBytes.toLong()) openedLen.toInt() else 16_384)
            val buf = ByteArray(16_384)
            var totalRead = 0
            while (true) {
                checkInterrupted()
                val n = ds.read(buf, 0, buf.size)
                if (n == C.RESULT_END_OF_INPUT) break
                totalRead += n
                if (totalRead > maxBytes) {
                    throw IOException("番茄音频响应超出安全大小限制")
                }
                out.write(buf, 0, n)
            }
            val bytes = out.toByteArray()
            val totalSize = if (totalFromRange > 0L) {
                totalFromRange
            } else if (openedLen > 0L && position == 0L) {
                openedLen
            } else {
                bytes.size.toLong()
            }
            return RangeResult(bytes, totalSize, isPartial)
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (e.responseCode in EXPIRED_STATUS_CODES) {
                throw ExpiredCdnUrlException("番茄音频链接已过期（HTTP ${e.responseCode}）", e)
            }
            throw e
        } finally {
            runCatching { ds.close() }
        }
    }

    private fun isServedFromMemory(prepared: FqMp4CencDecryptor.PreparedMp4, pos: Long): Boolean {
        val prefix = prepared.prefixBytes
        if (prefix != null && pos < prefix.size.toLong()) return true
        val moovStart = prepared.moovFileOffset
        return pos in moovStart until (moovStart + prepared.patchedMoov.size)
    }

    private fun resolvePlayInfo(target: FqStreamTarget, allowCache: Boolean): FqAudioPlayInfo = try {
        runBlocking {
            withTimeout(PLAY_INFO_TIMEOUT_MS) {
                playInfoResolver.resolve(target.audioBookId, target.itemId, target.toneId, allowCache = allowCache)
            }
        }
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException("FqNovel audio resolution cancelled")
    } catch (e: CancellationException) {
        throw InterruptedIOException("FqNovel audio resolution timed out")
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException(e.message ?: "番茄音频解析失败", e)
    }

    private fun validatedUrls(info: FqAudioPlayInfo): List<String> =
        info.candidateUrls.mapNotNull { runCatching { urlValidator(it) }.getOrNull() }

    private fun validateOpenedUri(ds: HttpDataSource) {
        val opened = ds.uri?.toString() ?: return
        try {
            urlValidator(opened)
        } catch (e: IllegalArgumentException) {
            runCatching { ds.close() }
            throw IOException("番茄音频跳转地址不受信任", e)
        }
    }

    private fun checkInterrupted() {
        if (Thread.currentThread().isInterrupted) {
            throw InterruptedIOException("FqNovel audio load cancelled")
        }
    }

    override fun getUri(): Uri? = when {
        delegatedToFallback -> fallbackDelegate.uri
        plainDelegate != null -> plainDelegate?.uri
        else -> activeSpec?.uri
    }

    override fun getResponseHeaders(): Map<String, List<String>> = when {
        delegatedToFallback -> fallbackDelegate.responseHeaders
        else -> responseHeadersMap
    }

    override fun close() {
        if (delegatedToFallback) {
            delegatedToFallback = false
            fallbackDelegate.close()
            return
        }
        val spec = activeSpec
        val wasStarted = transferStarted
        closeInternalStreams()
        activeSpec = null
        activeTarget = null
        activePlayInfo = null
        activePrepared = null
        activeFullDecrypted = null
        activeCipher = null
        currentPos = 0L
        bytesRemaining = 0L
        transferStarted = false
        responseHeadersMap = emptyMap()
        if (wasStarted && spec != null) {
            notifyEnd(spec)
        }
    }

    private fun closeInternalStreams() {
        val plain = plainDelegate
        plainDelegate = null
        if (plain != null) runCatching { plain.close() }
        closeBodyStream()
    }

    private fun closeBodyStream() {
        val stream = bodyStream
        bodyStream = null
        bodyStreamPos = -1L
        if (stream != null) runCatching { stream.close() }
    }

    private fun notifyInitializing(spec: DataSpec) {
        transferListeners.forEach { it.onTransferInitializing(this, spec, /* isNetwork = */ true) }
    }

    private fun notifyStart(spec: DataSpec) {
        transferListeners.forEach { it.onTransferStart(this, spec, /* isNetwork = */ true) }
    }

    private fun notifyBytesTransferred(bytes: Int) {
        val spec = activeSpec ?: return
        transferListeners.forEach { it.onBytesTransferred(this, spec, /* isNetwork = */ true, bytes) }
    }

    private fun notifyEnd(spec: DataSpec) {
        transferListeners.forEach { it.onTransferEnd(this, spec, /* isNetwork = */ true) }
    }

    class Factory(
        private val fallbackUpstreamFactory: DataSource.Factory,
        private val playInfoResolver: FqPlayInfoResolver,
        connectTimeoutMs: Int = DefaultHttpDataSource.DEFAULT_CONNECT_TIMEOUT_MILLIS,
        readTimeoutMs: Int = DefaultHttpDataSource.DEFAULT_READ_TIMEOUT_MILLIS,
        private val cdnHttpFactoryOverride: HttpDataSource.Factory? = null,
        private val urlValidator: (String) -> String = FqEndpoints::validateCdnUrl,
    ) : DataSource.Factory {
        private val cdnHttpFactory: HttpDataSource.Factory = cdnHttpFactoryOverride
            ?: DefaultHttpDataSource.Factory()
                .setUserAgent(CDN_USER_AGENT)
                .setAllowCrossProtocolRedirects(false)
                .setConnectTimeoutMs(connectTimeoutMs)
                .setReadTimeoutMs(readTimeoutMs)

        override fun createDataSource(): DataSource = FqNovelBookDataSource(
            fallbackDelegate = fallbackUpstreamFactory.createDataSource(),
            cdnHttpFactory = cdnHttpFactory,
            playInfoResolver = playInfoResolver,
            urlValidator = urlValidator,
        )
    }

    private class ExpiredCdnUrlException(message: String, cause: Throwable? = null) : IOException(message, cause)

    private companion object {
        const val CDN_USER_AGENT = "fqnovel-stream/1.0"
        const val PLAY_INFO_TIMEOUT_MS = 30_000L
        const val INITIAL_PROBE_BYTES = 65_536
        const val MAX_MOOV_BYTES = 16 * 1024 * 1024
        const val MAX_FASTSTART_PREFIX_BYTES = 4 * 1024 * 1024
        const val MAX_NON_RANGE_BYTES = 64 * 1024 * 1024
        const val MAX_TOP_LEVEL_BOXES = 64
        val EXPIRED_STATUS_CODES = setOf(403, 404, 410)

        fun findHeaderIgnoreCase(headers: Map<String, List<String>>, name: String): String? =
            headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

        val CONTENT_RANGE_REGEX = Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$", RegexOption.IGNORE_CASE)

        data class ContentRangeInfo(val start: Long, val end: Long, val total: Long?)

        fun parseContentRange(header: String?): ContentRangeInfo? {
            if (header.isNullOrBlank()) return null
            val match = CONTENT_RANGE_REGEX.matchEntire(header.trim()) ?: return null
            val start = match.groupValues[1].toLongOrNull() ?: return null
            val end = match.groupValues[2].toLongOrNull() ?: return null
            val totalRaw = match.groupValues[3]
            val total = if (totalRaw == "*") null else totalRaw.toLongOrNull() ?: return null
            if (start < 0L || end < start) return null
            if (total != null && total <= end) return null
            return ContentRangeInfo(start, end, total)
        }
    }
}
