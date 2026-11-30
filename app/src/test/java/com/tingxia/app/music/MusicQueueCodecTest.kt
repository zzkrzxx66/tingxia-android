package com.tingxia.app.music

import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MusicQueueCodecTest {
    private val song = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "28139389900", title = "第一首")
    private val first = MusicQueueEntry("music:first", song)
    private val repeated = MusicQueueEntry("music:repeated", song)
    private val other = MusicQueueEntry("music:other", MusicItem(MusicPlatform.YOUTUBE, "aqz-KE-bpKQ", title = "Second"))

    @Test fun roundTripPreservesDuplicateSongsAndActualShuffleOrder() {
        val queue = MusicQueueSnapshot(listOf(first, repeated, other), repeated.id, 23_000, 2, true,
            listOf(other.id, repeated.id, first.id), active = false)
        val restored = MusicQueueCodec.decode(MusicQueueCodec.encode(queue))
        assertEquals(queue, restored)
        assertEquals(repeated, restored.current)
        assertEquals(listOf(other, repeated, first), restored.orderedEntries)
        assertFalse(MusicQueueCodec.encode(queue).contains("headers"))
        assertFalse(MusicQueueCodec.encode(queue).contains("tingxia-music"))
    }
    @Test fun legacySingleSongUpgradesWithoutLosingPositionOrBookSelection() {
        val legacy = MusicResumeSnapshot(song, 45_000, false)
        val restored = MusicQueueCodec.decode(MusicResumeCodec.encode(legacy))
        assertEquals(song, restored.current.item)
        assertEquals(45_000L, restored.positionMs)
        assertFalse(restored.active)
        assertEquals(restored, MusicQueueCodec.decode(MusicQueueCodec.encode(restored)))
    }
    @Test fun corruptShuffleOrCurrentEntryIsRejected() {
        val queue = MusicQueueSnapshot(listOf(first, repeated), first.id)
        assertThrows(IllegalArgumentException::class.java) { MusicQueueCodec.encode(queue.copy(currentId = "music:missing")) }
        assertThrows(IllegalArgumentException::class.java) { MusicQueueCodec.encode(queue.copy(shuffleOrder = listOf(first.id, first.id))) }
        assertThrows(IllegalArgumentException::class.java) { MusicQueueCodec.encode(queue.copy(entries = listOf(first, first))) }
    }
    @Test fun oversizedQueueAndUnknownVersionAreRejected() {
        val entries = (0..MusicQueueSnapshot.MAX_ENTRIES).map { MusicQueueEntry("music:$it", song) }
        assertThrows(IllegalArgumentException::class.java) { MusicQueueCodec.encode(MusicQueueSnapshot(entries, entries.first().id)) }
        val json = JSONObject(MusicQueueCodec.encode(MusicQueueSnapshot(listOf(first), first.id)))
        assertThrows(IllegalArgumentException::class.java) { MusicQueueCodec.decode(json.put("version", 99).toString()) }
    }
}
