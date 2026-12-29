package com.tingxia.app.music.playback

import android.util.Log
import com.tingxia.app.music.data.MusicDao
import com.tingxia.app.music.data.MusicQueueEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** A FIFO writer prevents an older music position from reactivating music after switching to a book. */
@Singleton
class MusicResumeRepository @Inject constructor(private val dao: MusicDao) {
    private var writeFailure: Exception? = null
    // Accessed only by the FIFO writer, including invalidation at mutation barriers.
    private var lastQueue: MusicQueueSnapshot? = null
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    init {
        scope.launch {
            for (write in writes) {
                try { write() } catch (error: Exception) { writeFailure = error; Log.w("MusicResume", "Could not save music resume state") }
            }
        }
    }

    fun save(snapshot: MusicResumeSnapshot) {
        writes.trySend { lastQueue = null; dao.putQueue(MusicQueueEntity(payload = MusicResumeCodec.encode(snapshot), updatedAt = System.currentTimeMillis())); writeFailure = null }
    }

    fun activateBook() {
        writes.trySend {
            lastQueue = null
            val previous = dao.queue() ?: return@trySend
            val snapshot = runCatching { MusicQueueCodec.decode(previous.payload) }.getOrNull()
            if (snapshot?.active == false) return@trySend
            if (snapshot == null) dao.clearQueue()
            else dao.putQueue(previous.copy(payload = MusicQueueCodec.encode(snapshot.copy(active = false)), updatedAt = System.currentTimeMillis()))
            writeFailure = null
        }
    }

    fun save(queue: MusicQueueSnapshot) {
        writes.trySend {
            if (lastQueue == queue && writeFailure == null) return@trySend
            if (writeFailure == null && lastQueue?.copy(positionMs = queue.positionMs) == queue) {
                dao.updateQueuePosition(queue.positionMs)
            } else {
                dao.putQueue(MusicQueueEntity(payload = MusicQueueCodec.encode(queue), updatedAt = System.currentTimeMillis()))
            }
            lastQueue = queue
            writeFailure = null
        }
    }

    fun clear() { writes.trySend { lastQueue = null; dao.clearQueue(); writeFailure = null } }

    /** Library mutations must follow older position writes and acknowledge the actual database result. */
    suspend fun mutateLibrary(block: suspend () -> Unit) {
        val result = CompletableDeferred<Result<Unit>>()
        writes.send {
            lastQueue = null
            val outcome = runCatching { block() }
            writeFailure = outcome.exceptionOrNull() as? Exception
            result.complete(outcome)
        }
        result.await().getOrThrow()
    }

    suspend fun flush() {
        val result = CompletableDeferred<Result<Unit>>()
        writes.send { result.complete(writeFailure?.let { Result.failure(it) } ?: Result.success(Unit)) }
        result.await().getOrThrow()
    }

    suspend fun queueSnapshot(): MusicQueueSnapshot? {
        val result = CompletableDeferred<Result<MusicQueueSnapshot?>>()
        writes.send { result.complete(runCatching { dao.queue()?.let { MusicQueueCodec.decode(it.payload) } }) }
        return result.await().getOrThrow()
    }

    /** Reads after all queued writes, including the latest content-type change. */
    suspend fun activeSnapshot(): MusicResumeSnapshot? = queueSnapshot()?.takeIf { it.active }?.let {
        MusicResumeSnapshot(it.current.item, it.positionMs, it.active)
    }
}
