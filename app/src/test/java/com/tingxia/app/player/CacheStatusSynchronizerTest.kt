package com.tingxia.app.player

import com.tingxia.app.data.db.ChapterCacheEntry
import com.tingxia.app.data.remote.FqEndpoints
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CacheStatusSynchronizerTest {
    @Test fun completeTemporaryPlaybackCacheDoesNotClaimToBeADownload() = runTest {
        var entry = ChapterCacheEntry(1, "100", "200", "0", true)
        var protected = false
        val synchronizer = CacheStatusSynchronizer(
            entries = { listOf(entry) }, isFullyCached = { true },
            update = { _, downloaded -> entry = entry.copy(isCached = downloaded) },
            isProtected = { protected },
        )
        synchronizer.refresh()
        assertFalse(entry.isCached)
        protected = true
        synchronizer.refresh()
        assertTrue(entry.isCached)
    }

    @Test
    fun clearingOrEvictingBytesRemovesPersistedOfflineBadge() = runTest {
        var entry = ChapterCacheEntry(1, "100", "200", "0", true)
        val synchronizer = CacheStatusSynchronizer(
            entries = { listOf(entry) },
            isFullyCached = { false },
            update = { _, cached -> entry = entry.copy(isCached = cached) },
        )
        synchronizer.refresh()
        assertFalse(entry.isCached)
    }

    @Test
    fun onlyTheCompleteRecordingForTheCurrentVoiceGetsAnOfflineBadge() = runTest {
        val entries = mutableListOf(
            ChapterCacheEntry(1, "100", "200", "0", false),
            ChapterCacheEntry(2, "100", "200", "5", true),
            ChapterCacheEntry(3, "100", "201", "0", false),
        )
        val complete = setOf(FqEndpoints.cacheKey("100", "200", "0"))
        val synchronizer = CacheStatusSynchronizer(
            entries = { entries.toList() },
            isFullyCached = complete::contains,
            update = { entry, cached ->
                val index = entries.indexOfFirst { it.chapterId == entry.chapterId }
                entries[index] = entry.copy(isCached = cached)
            },
        )
        synchronizer.refresh()
        assertEquals(listOf(true, false, false), entries.map { it.isCached })
    }

    @Test
    fun pendingCompletionCannotOverwriteANewerEvictionScan() = runTest {
        var entry = ChapterCacheEntry(1, "100", "200", "0", false)
        var onDisk = true
        val releaseWrite = CompletableDeferred<Unit>()
        val synchronizer = CacheStatusSynchronizer(
            entries = { listOf(entry) },
            isFullyCached = { onDisk },
            update = { _, cached ->
                releaseWrite.await()
                entry = entry.copy(isCached = cached)
            },
        )
        val completing = launch { synchronizer.refresh() }
        runCurrent()
        onDisk = false
        val evicting = launch { synchronizer.refresh() }
        runCurrent()
        assertTrue(completing.isActive)
        assertTrue(evicting.isActive)
        releaseWrite.complete(Unit)
        completing.join()
        evicting.join()
        assertFalse(entry.isCached)
    }

    @Test
    fun incrementalRefreshTouchesOnlyFilteredKeysAndSkipsEmptyFilter() = runTest {
        val entries = mutableListOf(
            ChapterCacheEntry(1, "100", "200", "0", false),
            ChapterCacheEntry(2, "100", "201", "0", false),
        )
        val checkedKeys = mutableListOf<String>()
        val key1 = FqEndpoints.cacheKey("100", "200", "0")
        val key2 = FqEndpoints.cacheKey("100", "201", "0")
        val synchronizer = CacheStatusSynchronizer(
            entries = { entries.toList() },
            isFullyCached = { key ->
                checkedKeys += key
                true
            },
            update = { entry, cached ->
                val idx = entries.indexOfFirst { it.chapterId == entry.chapterId }
                entries[idx] = entry.copy(isCached = cached)
            },
        )

        synchronizer.refresh(filterKeys = emptySet())
        assertTrue(checkedKeys.isEmpty())
        assertEquals(listOf(false, false), entries.map { it.isCached })

        synchronizer.refresh(filterKeys = setOf(key1))
        assertEquals(listOf(key1), checkedKeys)
        assertEquals(listOf(true, false), entries.map { it.isCached })

        // Full refresh (default null) still reconciles everything.
        synchronizer.refresh()
        assertTrue(key2 in checkedKeys)
        assertEquals(listOf(true, true), entries.map { it.isCached })
    }
}
