package com.tingxia.app.music

import com.tingxia.app.music.data.MusicDao
import com.tingxia.app.music.data.MusicQueueEntity
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.playback.MusicQueueCodec
import com.tingxia.app.music.playback.MusicResumeCodec
import com.tingxia.app.music.playback.MusicResumeRepository
import com.tingxia.app.music.playback.MusicResumeSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.async
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class MusicResumeOrderingTest {
    @Test fun oldInFlightMusicWriteCannotUndoSwitchToBook() = runBlocking {
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val row = AtomicReference<MusicQueueEntity?>()
        // Model a slow database write while newer playback events are arriving.
        val dao = fakeDao(row) {
            if (firstStarted.count > 0) {
                firstStarted.countDown()
                check(releaseFirst.await(5, TimeUnit.SECONDS))
            }
        }
        val repository = MusicResumeRepository(dao)
        val item = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "28139389900", title = "song")
        try {
            repository.save(MusicResumeSnapshot(item, 10_000))
            assertTrue(withContext(Dispatchers.IO) { firstStarted.await(3, TimeUnit.SECONDS) })
            repository.save(MusicResumeSnapshot(item, 15_000))
            repository.activateBook()
            releaseFirst.countDown()
            assertNull(withTimeout(3_000) { repository.activeSnapshot() })
            val stored = MusicQueueCodec.decode(requireNotNull(row.get()).payload)
            assertFalse(stored.active)
            assertEquals(15_000L, stored.positionMs)
            repository.save(MusicResumeSnapshot(item, 30_000))
            assertEquals(30_000L, withTimeout(3_000) { repository.activeSnapshot() }?.positionMs)
        } finally { releaseFirst.countDown() }
    }

    @Test fun switchingToABookClearsAnUnreadableMusicResumeRecord() = runBlocking {
        val row = AtomicReference<MusicQueueEntity?>(MusicQueueEntity(payload = "invalid", updatedAt = 0))
        val repository = MusicResumeRepository(fakeDao(row))
        repository.activateBook()
        assertNull(withTimeout(3_000) { repository.activeSnapshot() })
        assertNull(row.get())
    }

    @Test fun libraryMutationWaitsForOlderSavesAndReportsFailures() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val row = AtomicReference<MusicQueueEntity?>()
        val dao = fakeDao(row) {
            if (started.count > 0) {
                started.countDown()
                check(release.await(5, TimeUnit.SECONDS))
            }
        }
        val repository = MusicResumeRepository(dao)
        val item = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "28139389900", title = "song")
        try {
            repository.save(MusicResumeSnapshot(item, 1000))
            assertTrue(withContext(Dispatchers.IO) { started.await(3, TimeUnit.SECONDS) })
            repository.save(MusicResumeSnapshot(item, 9000))
            val deletion = async {
                repository.mutateLibrary {
                    assertEquals(9000L, MusicQueueCodec.decode(dao.queue()!!.payload).positionMs)
                    dao.clearQueue()
                }
            }
            release.countDown()
            withTimeout(3000) { deletion.await() }
            assertNull(repository.queueSnapshot())
            assertTrue(runCatching { repository.mutateLibrary { throw java.io.IOException("disk unavailable") } }.isFailure)
            assertTrue(runCatching { repository.flush() }.isFailure)
            repository.mutateLibrary { dao.clearQueue() }
            repository.flush()
        } finally { release.countDown() }
    }

    @Test fun repeatedPausedSnapshotsWriteOnceAndMutationInvalidatesDeduplication() = runBlocking {
        var writes = 0
        val row = AtomicReference<MusicQueueEntity?>()
        val repository = MusicResumeRepository(fakeDao(row) { writes++ })
        val item = MusicItem(MusicPlatform.BILIBILI, "BV1q4FTeBEMj", "28139389900", title = "song")
        val entry = com.tingxia.app.music.playback.MusicQueueEntry("music:one", item)
        val snapshot = com.tingxia.app.music.playback.MusicQueueSnapshot(listOf(entry), entry.id, 1000)
        repeat(100) { repository.save(snapshot) }
        repository.flush(); assertEquals(1, writes)
        repository.save(snapshot.copy(positionMs = 2000)); repository.flush(); assertEquals(2, writes)
        repository.activateBook(); repository.flush(); assertFalse(repository.queueSnapshot()!!.active)
        repository.save(snapshot.copy(positionMs = 2000)); repository.flush()
        assertTrue(repository.queueSnapshot()!!.active); assertEquals(4, writes)
    }

    private fun fakeDao(row: AtomicReference<MusicQueueEntity?>, beforeWrite: () -> Unit = {}): MusicDao =
        Proxy.newProxyInstance(MusicDao::class.java.classLoader, arrayOf(MusicDao::class.java)) { _, method, args ->
            when (method.name) {
                "queue" -> row.get()
                "putQueue" -> { beforeWrite(); row.set(args!![0] as MusicQueueEntity); Unit }
                "updateQueuePosition" -> {
                    beforeWrite()
                    val previous = row.get()!!
                    val updated = MusicQueueCodec.decode(previous.payload).copy(positionMs = args!![0] as Long)
                    row.set(previous.copy(payload = MusicQueueCodec.encode(updated)))
                    Unit
                }
                "clearQueue" -> { row.set(null); Unit }
                else -> error("Unexpected DAO call: ${method.name}")
            }
        } as MusicDao
}
