package com.tingxia.app.player

import com.tingxia.app.data.db.ChapterCacheEntry
import com.tingxia.app.data.remote.FqEndpoints
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Both clearing and completing a download reconcile against the actual recording on disk. */
internal class CacheStatusSynchronizer(
    private val entries: suspend () -> List<ChapterCacheEntry>,
    private val isFullyCached: (String) -> Boolean,
    private val update: suspend (ChapterCacheEntry, Boolean) -> Unit,
    private val isProtected: (String) -> Boolean = { true },
) {
    private val mutex = Mutex()

    suspend fun refresh(filterKeys: Set<String>? = null) = mutex.withLock {
        if (filterKeys != null && filterKeys.isEmpty()) return@withLock
        entries().forEach { entry ->
            val key = if (entry.sourceType == XimalayaEndpoints.SOURCE_TYPE) {
                XimalayaEndpoints.cacheKey(entry.audioBookId, entry.itemId)
            } else {
                FqEndpoints.cacheKey(entry.audioBookId, entry.itemId, entry.toneId)
            }
            if (filterKeys != null && key !in filterKeys) return@forEach
            val cached = isFullyCached(key) && isProtected(key)
            if (cached != entry.isCached) update(entry, cached)
        }
    }
}
