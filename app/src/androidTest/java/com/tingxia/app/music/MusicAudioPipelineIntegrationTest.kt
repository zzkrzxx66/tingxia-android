package com.tingxia.app.music

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.collect.ImmutableList
import com.tingxia.app.music.audio.MusicRenderersFactory
import com.tingxia.app.music.audio.MusicVolumeProcessor
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.model.ResolvedMusicAudio
import com.tingxia.app.music.playback.MusicMediaItems
import com.tingxia.app.music.playback.MusicAudioStore
import com.tingxia.app.music.playback.MusicMediaSourceFactory
import com.tingxia.app.music.playback.MusicPlaybackStore
import com.tingxia.app.music.playback.MusicQueueEntry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MusicAudioPipelineIntegrationTest {
    @Test fun disabledNormalizationAllowsEmptyStartupAndFlushBeforeAnyPcm() {
        val pipeline = AudioProcessingPipeline(ImmutableList.of(MusicVolumeProcessor { false }))
        try {
            for (format in listOf(AudioFormat(44100, 2, C.ENCODING_PCM_16BIT), AudioFormat(48000, 1, C.ENCODING_PCM_16BIT))) {
                pipeline.configure(format); pipeline.flush()
                // The audio sink asks for output before the decoder supplies its first sample.
                repeat(3) { assertFalse(pipeline.output.hasRemaining()) }
                pipeline.queueInput(AudioProcessor.EMPTY_BUFFER)
                val input = pcm(24000, -24000, 1000, -1000)
                pipeline.queueInput(input)
                assertFalse(input.hasRemaining())
                val output = pipeline.output
                assertEquals(listOf(24000, -24000, 1000, -1000), samples(output))
                assertFalse(pipeline.output.hasRemaining())
                pipeline.queueEndOfStream()
                assertFalse(pipeline.output.hasRemaining()); assertTrue(pipeline.isEnded)
            }
        } finally { pipeline.reset() }
    }

    @Test fun normalizationCanToggleAfterEmptyStartupAndAcrossStreamBoundaries() {
        var enabled = true
        val pipeline = AudioProcessingPipeline(ImmutableList.of(MusicVolumeProcessor { enabled }))
        try {
            pipeline.configure(AudioFormat(8000, 1, C.ENCODING_PCM_16BIT)); pipeline.flush()
            repeat(2) { assertFalse(pipeline.output.hasRemaining()) }
            enabled = false
            assertFalse(pipeline.output.hasRemaining())
            pipeline.queueInput(pcm(24000, -24000)); assertEquals(listOf(24000, -24000), samples(pipeline.output))
            enabled = true
            val loud = pcm(*IntArray(8000) { 24000 })
            pipeline.queueInput(loud)
            assertTrue(samples(pipeline.output).takeLast(1000).average() in 3900.0..4300.0)
            pipeline.queueEndOfStream(); assertFalse(pipeline.output.hasRemaining()); assertTrue(pipeline.isEnded)
            enabled = false
            pipeline.flush(); assertFalse(pipeline.output.hasRemaining())
            pipeline.queueInput(pcm(1000)); assertEquals(listOf(1000), samples(pipeline.output))
        } finally { pipeline.reset() }
    }

    @Test fun productionAudioSinkPlaysMp3FlacAndAacWithNormalizationDisabled() = playback(false)

    @Test fun productionAudioSinkPlaysMp3FlacAndAacWithNormalizationEnabled() = playback(true)

    private fun playback(normalize: Boolean) = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val base = instrumentation.targetContext
        val root = File(base.cacheDir, "audio-pipeline-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = root
            override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("${root.name}-$name", mode)
        }
        val audio = MusicAudioStore(context)
        val extensions = listOf("mp3", "flac", "m4a")
        val files = extensions.associateWith { extension ->
            File(root, "tone.$extension").apply {
                instrumentation.context.assets.open("music-tags/tone.$extension").use { input ->
                    outputStream().use { input.copyTo(it) }
                }
            }
        }
        try {
            withContext(Dispatchers.Main) {
                val store = MusicPlaybackStore()
                val factory = MusicMediaSourceFactory(DefaultMediaSourceFactory(context), store, { item ->
                    ResolvedMusicAudio(Uri.fromFile(files.getValue(item.partId)).toString(), null, requestedQuality = "standard")
                }, audioStore = audio)
                var normalizationActive = normalize
                val player = ExoPlayer.Builder(context, MusicRenderersFactory(context) { normalizationActive })
                    .setMediaSourceFactory(factory).build()
                try {
                    for ((index, extension) in extensions.withIndex()) {
                        val music = MusicItem(MusicPlatform.LOCAL, index.toString().padStart(64, '0'), extension, title = extension)
                        player.setMediaItem(MusicMediaItems.create(MusicQueueEntry(item = music))); player.prepare(); player.play()
                        withTimeout(15_000) {
                            while (player.currentPosition < 200) {
                                player.playerError?.let { throw AssertionError("$extension playback failed", it) }
                                delay(25)
                            }
                        }
                        player.pause()
                        player.seekTo(0); player.prepare(); player.play()
                        withTimeout(15_000) {
                            while (player.playbackState != androidx.media3.common.Player.STATE_ENDED) {
                                player.playerError?.let { throw AssertionError("$extension seek or drain failed", it) }
                                delay(25)
                            }
                        }
                        assertTrue(player.currentPosition >= 200)
                    }
                    // Speech uses the same service sink with normalization disabled.
                    normalizationActive = false
                    player.setMediaItem(MediaItem.fromUri(Uri.fromFile(files.getValue("mp3"))))
                    player.prepare(); player.play()
                    withTimeout(15_000) {
                        while (player.currentPosition < 200) {
                            player.playerError?.let { throw AssertionError("Speech playback failed", it) }
                            delay(25)
                        }
                    }
                } finally { player.release() }
            }
        } finally { root.deleteRecursively() }
    }

    private fun pcm(vararg values: Int) = ByteBuffer.allocateDirect(values.size * 2).order(ByteOrder.nativeOrder())
        .apply { values.forEach { putShort(it.toShort()) }; flip() }

    private fun samples(buffer: ByteBuffer) = buildList { while (buffer.hasRemaining()) add(buffer.short.toInt()) }
}
