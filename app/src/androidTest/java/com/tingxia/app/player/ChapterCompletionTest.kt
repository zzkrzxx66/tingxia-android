package com.tingxia.app.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Real Media3 callbacks, including the discontinuity/transition ordering that caused the regression. */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class ChapterCompletionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var player: ExoPlayer
    private lateinit var wav: File
    private val completed = mutableSetOf<Long>()
    private var entered: String? = null

    @Before fun setup() {
        wav = File(instrumentation.targetContext.cacheDir, "chapter_completion_test.wav")
        val samples = 16_000
        val data = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
        data.putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(samples * 2)
        repeat(samples) { data.putShort(if (it % 40 < 20) 600 else -600) }
        wav.writeBytes(data.array())
        main {
            player = ExoPlayer.Builder(instrumentation.targetContext).build()
            // Mimic a progress listener updating current identity before completion is handled.
            player.addListener(object : Player.Listener {
                override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                    entered = player.currentMediaItem?.mediaId
                }
            })
            player.addListener(ChapterCompletionListener(player, { it?.let { bookMediaIds(it.mediaId)?.second } }) { completed += it })
        }
    }

    @After fun teardown() {
        if (::player.isInitialized) main { player.release() }
        if (::wav.isInitialized) wav.delete()
    }

    @Test fun naturalTransitionCompletesDepartedChapterOnly() {
        val next = CountDownLatch(1)
        main {
            player.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) { player.pause(); next.countDown() }
                }
            })
            queue("1_11", "1_12")
            player.play()
        }
        await(next)
        main {
            assertEquals("1_12", entered)
            assertEquals("1_12", player.currentMediaItem?.mediaId)
            assertEquals(setOf(11L), completed)
        }
    }

    @Test fun manualSeekSkipAndReplacementDoNotCompleteChapters() {
        val ready = CountDownLatch(1)
        main {
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_READY) ready.countDown() }
            })
            queue("1_11", "1_12")
        }
        await(ready)
        main { player.seekTo(500); player.seekToNextMediaItem(); queue("2_21") }
        instrumentation.waitForIdleSync()
        main { assertTrue(completed.isEmpty()) }
    }

    @Test fun pauseAtChapterEndCompletesCurrentAndDoesNotAdvance() {
        val paused = CountDownLatch(1)
        main {
            player.pauseAtEndOfMediaItems = true
            player.addListener(object : Player.Listener {
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) paused.countDown()
                }
            })
            queue("1_11", "1_12")
            player.play()
        }
        await(paused)
        main {
            assertFalse(player.playWhenReady)
            assertEquals("1_11", player.currentMediaItem?.mediaId)
            assertEquals(setOf(11L), completed)
        }
    }

    @Test fun finalChapterIsCompleted() { playToEnd("1_12"); main { assertEquals(setOf(12L), completed) } }

    @Test fun musicTransitionsAndEndNeverCompleteBookChapters() {
        playToEnd("music:first", "music:second")
        main { assertTrue(completed.isEmpty()) }
    }

    private fun playToEnd(vararg ids: String) {
        val ended = CountDownLatch(1)
        main {
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) ended.countDown() }
            })
            queue(*ids)
            player.play()
        }
        await(ended)
    }
    private fun queue(vararg ids: String) {
        player.setMediaItems(ids.map { MediaItem.Builder().setMediaId(it).setUri(wav.toURI().toString()).build() })
        player.prepare()
    }
    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun await(latch: CountDownLatch) { assertTrue("Expected playback event did not arrive", latch.await(20, TimeUnit.SECONDS)) }
}
