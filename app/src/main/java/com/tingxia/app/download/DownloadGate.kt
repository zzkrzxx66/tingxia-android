package com.tingxia.app.download

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Mutations wait for the matching writer to close before changing files or task records. */
internal class DownloadGate {
    private val control = Mutex()
    @Volatile private var active: Pair<String, Deferred<Unit>>? = null

    fun hasActive(): Boolean = active != null

    suspend fun runNext(scope: CoroutineScope, claim: suspend () -> String?, work: suspend (String) -> Unit): Boolean {
        val task = control.withLock {
            // Ensure an older overlapping worker finishes before another worker claims a slot.
            active?.second?.cancelAndJoin()
            active = null
            val key = claim() ?: return false
            val job = scope.async(start = CoroutineStart.LAZY) { work(key) }
            (key to job).also { active = it; job.start() }
        }
        try { task.second.await() }
        catch (cancelled: CancellationException) { currentCoroutineContext().ensureActive() }
        finally { withContext(NonCancellable) { control.withLock { if (active === task) active = null } } }
        return true
    }

    suspend fun <T> mutate(matches: (String) -> Boolean = { true }, block: suspend () -> T): T = control.withLock {
        active?.takeIf { matches(it.first) }?.second?.cancelAndJoin()
        block()
    }
}
