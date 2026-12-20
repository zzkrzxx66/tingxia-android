package com.tingxia.app.music.playback

import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.upstream.Allocator
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.model.ResolvedMusicAudio
import kotlinx.coroutines.*
import java.io.IOException

/** Resolves on demand before Media3 chooses the extractor, HLS or DASH source. */
@UnstableApi
internal class PluginMusicMediaSource(
    private val item: MediaItem,
    private val resolve: suspend () -> ResolvedMusicAudio,
    private val create: (ResolvedMusicAudio) -> MediaSource,
) : CompositeMediaSource<Unit>() {
    private var job: Job? = null
    private var child: MediaSource? = null
    private var failure: IOException? = null
    private var generation = 0

    override fun getMediaItem(): MediaItem = item

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        val handler = Handler(requireNotNull(Looper.myLooper()))
        val epoch = ++generation
        failure = null
        job = CoroutineScope(Dispatchers.IO).launch {
            try {
                val audio = withTimeout(45_000) { resolve() }
                ensureActive()
                handler.post {
                    if (epoch == generation) try {
                        val source = create(audio)
                        // Progressive sources can publish their timeline synchronously.
                        // Store the child before that callback creates a media period.
                        child = source
                        prepareChildSource(Unit, source)
                    } catch (error: Exception) { failure = IOException("无法打开插件音源", error) }
                }
            } catch (error: TimeoutCancellationException) {
                handler.post {
                    if (epoch == generation) {
                        failure = MusicException(MusicFailure.NETWORK, "插件音源解析超时，请检查网络后重试")
                            .apply { initCause(error) }
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                handler.post { if (epoch == generation) failure = error as? IOException ?: IOException("插件音源解析失败", error) }
            }
        }
    }

    override fun onChildSourceInfoRefreshed(id: Unit, mediaSource: MediaSource, timeline: Timeline) {
        // Keep the queue's request URI; the child's signed URL is only for loading media.
        refreshSourceInfo(object : ForwardingTimeline(timeline) {
            override fun getWindow(windowIndex: Int, window: Timeline.Window, defaultPositionProjectionUs: Long): Timeline.Window =
                super.getWindow(windowIndex, window, defaultPositionProjectionUs).also { it.mediaItem = item }
        })
    }

    override fun maybeThrowSourceInfoRefreshError() {
        failure?.let { throw it }
        super.maybeThrowSourceInfoRefreshError()
    }

    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
        requireNotNull(child).createPeriod(id, allocator, startPositionUs)

    override fun releasePeriod(mediaPeriod: MediaPeriod) { requireNotNull(child).releasePeriod(mediaPeriod) }

    override fun releaseSourceInternal() {
        generation++
        job?.cancel(); job = null
        super.releaseSourceInternal()
        child = null; failure = null
    }
}
