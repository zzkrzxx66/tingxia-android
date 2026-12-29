package com.tingxia.app.music

import com.tingxia.app.music.playback.selectMusicQueue
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class MusicQueueSelectionTest {
    @Test fun shuffleSamplesBeyondTheFirstFiveHundredWithoutDuplicates() {
        val (queue, index) = selectMusicQueue((0 until 2000).toList(), 0, true, Random(42))
        assertEquals(500, queue.size); assertEquals(500, queue.toSet().size); assertEquals(0, index)
        assertTrue(queue.any { it >= 1500 }); assertTrue(queue.any { it < 500 })
    }
    @Test fun normalQueueRetainsSelectedSongAtTheTailOfALargeLibrary() {
        val (queue, index) = selectMusicQueue((0 until 2000).toList(), 1789, false)
        assertEquals(1789, queue[index]); assertEquals(queue.sorted(), queue); assertEquals(500, queue.size)
    }
    @Test fun middleSelectionKeepsBothNeighboursEvenBeyondFiveHundred() {
        for (song in listOf(499, 500, 600, 999, 1000)) {
            val (queue, index) = selectMusicQueue((1..1000).toList(), song - 1, false)
            assertEquals(song, queue[index])
            assertEquals(song - 1, queue[index - 1])
            assertEquals((song + 1).takeIf { it <= 1000 }, queue.getOrNull(index + 1))
        }
    }
    @Test fun emptyAndSmallLibrariesKeepValidIndices() {
        assertEquals(emptyList<Int>() to 0, selectMusicQueue(emptyList<Int>(), 9, false))
        assertEquals(listOf(1, 2) to 1, selectMusicQueue(listOf(1, 2), 9, false))
    }
}
