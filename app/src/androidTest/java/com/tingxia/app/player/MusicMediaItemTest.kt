package com.tingxia.app.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.model.ResolvedMusicAudio
import com.tingxia.app.music.playback.MusicMediaItems
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MusicMediaItemTest {
    @Test fun sessionRoundTripRetainsMusicIdentityWithoutBookClipping() {
        val song = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "28139389900", title = "song", artist = "creator")
        val media = MusicMediaItems.create(song, ResolvedMusicAudio("https://cdn.invalid/audio", "audio/mp4"), "music:test")
        val restored = MediaItem.fromBundle(media.toBundle())
        assertEquals(song, MusicMediaItems.item(restored))
        assertEquals("song", restored.mediaMetadata.title.toString())
        assertEquals("creator", restored.mediaMetadata.artist.toString())
        assertEquals(0L, restored.clippingConfiguration.startPositionMs)
        assertEquals(C.TIME_END_OF_SOURCE, restored.clippingConfiguration.endPositionMs)
        assertNull(bookMediaIds(restored.mediaId, 1, 2))
    }
}
