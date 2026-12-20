package com.tingxia.app.player

import android.content.Context
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.tingxia.app.data.remote.FqNovelApi
import com.tingxia.app.data.remote.FqVoiceChoice
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class VoicePreviewState(val owner: String = "", val key: String = "", val loading: Boolean = false, val message: String? = null)
data class PreviewResumeToken(val mediaId: String?, val wasPlaying: Boolean, val intentVersion: Long)

/** A short foreground preview does not replace the persistent audiobook/music queue. */
@UnstableApi
@Singleton
class VoicePreview @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: FqNovelApi,
    private val controller: PlayerController,
    private val cacheManager: CacheManager,
    private val fqPlayInfoResolver: FqPlayInfoResolver,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var request: Job? = null
    private var player: ExoPlayer? = null
    private var resume: PreviewResumeToken? = null
    private var generation = 0L
    val state = MutableStateFlow(VoicePreviewState())

    fun start(owner: String, choice: FqVoiceChoice) {
        val key = "${choice.audioBookId}/${choice.toneId}"
        if (state.value.owner == owner && state.value.key == key) { stop(owner); return }
        val previous = resume
        stop(resumePlayback = false)
        resume = previous
        val ticket = ++generation
        state.value = VoicePreviewState(owner, key, loading = true, message = "正在准备试听…")
        request = scope.launch {
            try {
                val chapter = withTimeout(45_000) { api.chapters(choice).firstOrNull() } ?: error("没有可试听的章节")
                if (resume == null) resume = controller.pauseForPreview()
                ensureActive()
                if (generation != ticket) return@launch
                val previewRenderers = com.tingxia.app.music.audio.MusicRenderersFactory(
                    context = context,
                    bookGain = { fqPlayInfoResolver.recommendedGain(choice.audioBookId, chapter.itemId, choice.toneId) },
                    normalizationEnabled = { false },
                )
                val sample = ExoPlayer.Builder(context, previewRenderers)
                    .setMediaSourceFactory(
                        DefaultMediaSourceFactory(context)
                            .setDataSourceFactory(cacheManager.upstreamBookDataSourceFactory()),
                    )
                    .build()
                player = sample
                sample.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                sample.setHandleAudioBecomingNoisy(true)
                sample.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (generation != ticket) return
                        if (playbackState == Player.STATE_READY) state.value = state.value.copy(loading = false, message = "试听前 30 秒 · ${choice.label}")
                        if (playbackState == Player.STATE_ENDED) stop(owner)
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        if (generation == ticket) { stop(owner); state.value = VoicePreviewState(owner, message = "试听失败，请检查网络后重试") }
                    }
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (generation == ticket && !playWhenReady && reason in setOf(Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)) stop(owner, resumePlayback = false)
                    }
                })
                sample.setMediaItem(MediaItem.Builder().setUri(api.streamUrl(choice.audioBookId, chapter.itemId, choice.toneId))
                    .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(30_000).build()).build())
                sample.prepare(); sample.play()
                delay(75_000)
                if (generation == ticket) { stop(owner); state.value = VoicePreviewState(owner, message = "试听已结束") }
            } catch (_: TimeoutCancellationException) {
                if (generation == ticket) { stop(owner); state.value = VoicePreviewState(owner, message = "试听连接超时，请重试") }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (generation == ticket) { stop(owner); state.value = VoicePreviewState(owner, message = "暂时无法试听，请稍后重试") }
            }
        }
    }

    fun stop(owner: String? = null, resumePlayback: Boolean = true) {
        if (owner != null && state.value.owner != owner) return
        generation++
        request?.cancel(); request = null
        player?.release(); player = null
        val token = resume
        resume = null
        state.value = VoicePreviewState()
        if (resumePlayback && token != null) controller.resumeAfterPreview(token)
    }
}
