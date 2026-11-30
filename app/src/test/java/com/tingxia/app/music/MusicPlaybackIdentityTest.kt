package com.tingxia.app.music

import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.playback.MusicResumeCodec
import com.tingxia.app.music.playback.MusicResumeSnapshot
import com.tingxia.app.player.bookMediaIds
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MusicPlaybackIdentityTest {
    private val item = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "28139389900", 42, "song", "creator")

    @Test fun musicCannotWriteBookProgressEvenWithStaleBookExtras() {
        assertNull(bookMediaIds("music:queue-entry", 7, 18))
        assertNull(bookMediaIds("music:7_18"))
        assertEquals(7L to 18L, bookMediaIds("7_18"))
        assertEquals(7L to 18L, bookMediaIds("legacy", 7, 18))
    }

    @Test fun invalidMediaIdentityCannotBecomeZeroOrNegativeBookIds() {
        listOf("", "0_0", "-1_5", "5_-1", "invalid", "7_").forEach { assertNull(bookMediaIds(it)) }
        assertNull(bookMediaIds("7_18", 0, 18))
    }

    @Test fun resumeRetainsStableIdentityAndPositionWithoutStreamAccessData() {
        val snapshot = MusicResumeSnapshot(item, 125_000)
        val payload = MusicResumeCodec.encode(snapshot)
        assertEquals(snapshot, MusicResumeCodec.decode(payload))
        val json = JSONObject(payload)
        assertFalse(json.has("url")); assertFalse(json.has("headers")); assertFalse(json.has("cookie"))
        assertEquals("28139389900", json.getString("partId"))
    }

    @Test fun bookSelectionCanDeactivateMusicWithoutDiscardingItsPosition() {
        val snapshot = MusicResumeSnapshot(item, 80_000, active = false)
        assertEquals(snapshot, MusicResumeCodec.decode(MusicResumeCodec.encode(snapshot)))
    }

    @Test fun invalidResumeVersionAndMissingBiliPartAreRejected() {
        val payload = JSONObject(MusicResumeCodec.encode(MusicResumeSnapshot(item, 0)))
        assertThrows(IllegalArgumentException::class.java) { MusicResumeCodec.decode(payload.put("version", 2).toString()) }
        assertThrows(IllegalArgumentException::class.java) { MusicResumeCodec.decode(payload.put("version", 1).put("partId", "").toString()) }
    }

    @Test fun youtubeIdentityDoesNotNeedABiliPartAndNegativePositionIsClamped() {
        val youtube = MusicItem(MusicPlatform.YOUTUBE, "aqz-KE-bpKQ", title = "public sample")
        val restored = MusicResumeCodec.decode(MusicResumeCodec.encode(MusicResumeSnapshot(youtube, -100)))
        assertEquals(youtube, restored.item)
        assertEquals(0L, restored.positionMs)
    }
}
