package com.tingxia.app.music.ui

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A service command may commit after its caller is cancelled; await its result before counting. */
internal suspend fun <T> runAcknowledgedBatch(items: List<T>, action: suspend (T) -> Unit, completed: () -> Unit) {
    for (item in items) {
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) { action(item); completed() }
    }
}
