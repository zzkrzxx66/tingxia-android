package com.tingxia.app.music

import com.tingxia.app.music.model.*
import com.tingxia.app.music.playback.*
import org.junit.Assert.*
import org.junit.Test

class MusicQueueDeletionTest {
    private val song = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "1", title = "target")
    private val a = MusicQueueEntry("music:target1", song)
    private val b = MusicQueueEntry("music:keep111", song.copy(partId = "2"))
    private val c = MusicQueueEntry("music:target2", song)
    private val d = MusicQueueEntry("music:keep222", song.copy(partId = "3"))
    private fun queue(current: String = c.id) = MusicQueueSnapshot(listOf(a, b, c, d), current, 1234, 2, true,
        listOf(c.id, a.id, d.id, b.id), active = false)

    @Test fun removesAllDuplicatesAndSelectsNextSurvivorInShuffleOrder() {
        val remaining = queue().withoutTrack(song.stableId)!!
        assertEquals(listOf(b, d), remaining.entries)
        assertEquals(listOf(d.id, b.id), remaining.shuffleOrder)
        assertEquals(d.id, remaining.currentId)
        assertEquals(0L, remaining.positionMs)
        assertTrue(remaining.shuffleEnabled)
        assertEquals(2, remaining.repeatMode)
        assertFalse(remaining.active)
        remaining.validate()
    }
    @Test fun preservesRetainedCurrentPositionAndFallsBackAtEnd() {
        assertEquals(1234L, queue(b.id).withoutTrack(song.stableId)!!.positionMs)
        val sequential = queue().copy(currentId = d.id, shuffleEnabled = false)
        assertEquals(c.id, sequential.withoutTrack(d.item.stableId)!!.currentId)
    }
    @Test fun lastTrackClearsQueueAndAbsentTrackDoesNothing() {
        assertNull(MusicQueueSnapshot(listOf(a, c), c.id).withoutTrack(song.stableId))
        val before = queue()
        assertSame(before, before.withoutTrack("absent"))
    }
}
