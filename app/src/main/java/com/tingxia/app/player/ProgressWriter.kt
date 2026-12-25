package com.tingxia.app.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Serial progress sink: all writes go through a single consumer.
 *
 * [closeWithFinal] enqueues the final write last, closes the channel, and waits
 * for that write to succeed. On timeout it cancels the old writer (so stale
 * in-flight items cannot complete later) and performs one direct final save.
 */
class ProgressWriter(
    private val scope: CoroutineScope,
    private val save: suspend (bookId: Long, chapterId: Long, positionMs: Long) -> Unit,
    private val writerDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val finalMaxAttempts: Int = 3,
    private val retryDelayMs: Long = 50,
    private val onWriteFailure: (Throwable) -> Unit = {},
) {
    data class Write(
        val bookId: Long,
        val chapterId: Long,
        val positionMs: Long,
        val isFinal: Boolean = false,
        val ack: Channel<Boolean>? = null,
        val barrierOnly: Boolean = false,
    )

    private val channel = Channel<Write>(capacity = Channel.UNLIMITED)
    private val closed = AtomicBoolean(false)
    private val sendLock = Any()

    private val writerJob: Job = scope.launch(writerDispatcher) {
        try {
            for (write in channel) {
                val ok = try {
                    if (write.barrierOnly) {
                        true
                    } else if (write.isFinal) {
                        saveWithRetry(write.bookId, write.chapterId, write.positionMs)
                    } else {
                        save(write.bookId, write.chapterId, write.positionMs)
                        true
                    }
                } catch (e: CancellationException) {
                    write.ack?.trySend(false)
                    write.ack?.close()
                    throw e
                } catch (e: Exception) {
                    onWriteFailure(e)
                    false
                }
                write.ack?.trySend(ok)
                write.ack?.close()
            }
        } finally {
            drainRemainingAcks()
        }
    }

    fun enqueue(bookId: Long, chapterId: Long, positionMs: Long) {
        synchronized(sendLock) {
            if (closed.get()) return
            channel.trySend(
                Write(
                    bookId = bookId,
                    chapterId = chapterId,
                    positionMs = positionMs.coerceAtLeast(0L),
                ),
            )
        }
    }

    /** Waits for all queued writes even when the player currently has no item. */
    suspend fun flushPending(timeoutMs: Long = 1_500): Boolean {
        val ack = Channel<Boolean>(1)
        val sent = synchronized(sendLock) {
            if (closed.get()) {
                false
            } else {
                channel.trySend(Write(0, 0, 0, ack = ack, barrierOnly = true)).isSuccess
            }
        }
        if (!sent) {
            ack.close()
            return false
        }
        return withTimeoutOrNull(timeoutMs) { ack.receiveCatching().getOrNull() ?: false } ?: false
    }

    /**
     * Saves [bookId]/[chapterId] after every item already queued, without closing
     * the writer. Library mutations use this as a barrier before changing chapters.
     */
    suspend fun flushWithCurrent(
        bookId: Long?,
        chapterId: Long?,
        positionMs: Long,
        timeoutMs: Long = 1_500,
    ): Boolean {
        if (bookId == null || chapterId == null) return flushPending(timeoutMs)
        val ack = Channel<Boolean>(1)
        val sent = synchronized(sendLock) {
            if (closed.get()) {
                false
            } else {
                channel.trySend(
                    Write(
                        bookId = bookId,
                        chapterId = chapterId,
                        positionMs = positionMs.coerceAtLeast(0L),
                        isFinal = true,
                        ack = ack,
                    ),
                ).isSuccess
            }
        }
        if (!sent) {
            ack.close()
            return false
        }
        return withTimeoutOrNull(timeoutMs) {
            ack.receiveCatching().getOrNull() ?: false
        } ?: false
    }

    /**
     * @return true only if the final progress was saved successfully
     *         (or no final write was needed and the queue drained).
     */
    suspend fun closeWithFinal(
        bookId: Long?,
        chapterId: Long?,
        positionMs: Long,
        timeoutMs: Long = 1_500,
    ): Boolean {
        val finalBookId = bookId
        val finalChapterId = chapterId
        val finalPos = positionMs.coerceAtLeast(0L)
        val needFinal = finalBookId != null && finalChapterId != null

        var ack: Channel<Boolean>? = null
        val transitionedToClosed = synchronized(sendLock) {
            if (!closed.compareAndSet(false, true)) {
                false
            } else {
                if (needFinal) {
                    val finalAck = Channel<Boolean>(1)
                    ack = finalAck
                    channel.trySend(
                        Write(
                            bookId = finalBookId!!,
                            chapterId = finalChapterId!!,
                            positionMs = finalPos,
                            isFinal = true,
                            ack = finalAck,
                        ),
                    )
                }
                channel.close()
                true
            }
        }

        if (!transitionedToClosed) {
            // Already closed: best-effort join only.
            return withTimeoutOrNull(timeoutMs) {
                writerJob.join()
                true
            } ?: false
        }

        val drainedOk = withTimeoutOrNull(timeoutMs) {
            val finalOk = if (ack != null) {
                ack!!.receiveCatching().getOrNull() ?: false
            } else {
                true
            }
            writerJob.join()
            finalOk
        }

        if (drainedOk == true) return true

        // Timeout or failure: stop old writer so no stale save can complete later.
        writerJob.cancel()
        drainRemainingAcks()
        val oldWriterStopped = withTimeoutOrNull(500) {
            writerJob.join()
            true
        } ?: false

        // Never run a direct fallback while an old, potentially non-cooperative
        // write may still complete afterward and overwrite the final progress.
        if (!oldWriterStopped) return false

        if (!needFinal) return drainedOk == true

        // One last direct attempt after the queue is dead — cannot be overtaken.
        return withTimeoutOrNull(timeoutMs) {
            try {
                withContext(writerDispatcher) {
                    saveWithRetry(finalBookId!!, finalChapterId!!, finalPos)
                }
            } catch (_: Exception) {
                false
            }
        } ?: false
    }

    fun cancel() {
        synchronized(sendLock) {
            closed.set(true)
            channel.close()
        }
        writerJob.cancel()
        drainRemainingAcks()
    }

    private fun drainRemainingAcks() {
        while (true) {
            val pending = channel.tryReceive().getOrNull() ?: break
            pending.ack?.trySend(false)
            pending.ack?.close()
        }
    }

    private suspend fun saveWithRetry(
        bookId: Long,
        chapterId: Long,
        positionMs: Long,
    ): Boolean {
        var last: Exception? = null
        repeat(finalMaxAttempts) { attempt ->
            try {
                save(bookId, chapterId, positionMs)
                return true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                if (attempt < finalMaxAttempts - 1) {
                    delay(retryDelayMs)
                }
            }
        }
        last?.let(onWriteFailure)
        return false
    }
}
