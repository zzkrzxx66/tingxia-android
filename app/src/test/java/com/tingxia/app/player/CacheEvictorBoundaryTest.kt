package com.tingxia.app.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import com.tingxia.app.music.playback.MusicCacheEvictor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

@UnstableApi
class CacheEvictorBoundaryTest {

    private fun fakeCache(onRemoveSpan: (Cache, CacheSpan) -> Unit): Cache {
        lateinit var proxy: Cache
        proxy = Proxy.newProxyInstance(
            Cache::class.java.classLoader,
            arrayOf(Cache::class.java),
        ) { _, method, args ->
            when (method.name) {
                "removeSpan" -> {
                    onRemoveSpan(proxy, args[0] as CacheSpan)
                    Unit
                }
                else -> error("Unexpected Cache call: ${method.name}")
            }
        } as Cache
        return proxy
    }

    private fun span(key: String, position: Long, length: Long, touchMs: Long): CacheSpan =
        CacheSpan(key, position, length, touchMs, null)

    @Test
    fun pinnedCacheEvictor_evictsOnlyOldestTemporarySpansAndRespectsLatePinning() {
        val pinned = mutableSetOf("pinned-1")
        val removed = mutableListOf<String>()
        lateinit var evictor: PinnedCacheEvictor
        val cache = fakeCache { c, s ->
            removed += s.key
            evictor.onSpanRemoved(c, s)
        }
        evictor = PinnedCacheEvictor(maxBytes = 100L, isPinned = { it in pinned })

        val p1 = span("pinned-1", 0, 80, 1)
        val t1 = span("temp-1", 0, 50, 2)
        val t2 = span("temp-2", 0, 40, 3)
        val t3 = span("temp-3", 0, 30, 4)

        evictor.onSpanAdded(cache, p1) // pinned: never counts toward 100B cap
        evictor.onSpanAdded(cache, t1) // temp = 50
        evictor.onSpanAdded(cache, t2) // temp = 90
        assertTrue(removed.isEmpty())

        // Pin temp-1 after it was already added; it must not be evicted when temp-3 arrives.
        pinned += "temp-1"
        evictor.onSpanAdded(cache, t3) // temp-1 dropped from temp tracking -> remaining temp is 40 + 30 = 70 <= 100
        assertTrue("Late-pinned span must not be evicted: $removed", removed.isEmpty())

        // Adding temp-4 (50B) pushes temp to 120B > 100B -> evicts oldest remaining temp (temp-2, 40B) -> 80B <= 100B.
        val t4 = span("temp-4", 0, 50, 5)
        evictor.onSpanAdded(cache, t4)
        assertEquals(listOf("temp-2"), removed)
    }

    @Test
    fun pinnedCacheEvictor_breaksCleanlyWhenRemoveSpanDoesNotRemoveLockedSpan() {
        var attempts = 0
        val evictor = PinnedCacheEvictor(maxBytes = 50L, isPinned = { false })
        val stuckCache = fakeCache { _, _ ->
            attempts++
            // Intentionally do NOT call evictor.onSpanRemoved (simulating a locked span).
        }
        evictor.onSpanAdded(stuckCache, span("locked-temp", 0, 100, 1))
        assertEquals("Eviction must break instead of infinite-looping", 1, attempts)
    }

    @Test
    fun pinnedCacheEvictor_skipsLockedOldestSpanAndEvictsSubsequentTempSpans() {
        val removed = mutableListOf<String>()
        lateinit var evictor: PinnedCacheEvictor
        val cache = fakeCache { c, s ->
            if (s.key == "locked-oldest") {
                // Locked span: SimpleCache leaves it in place and does not invoke onSpanRemoved.
                return@fakeCache
            }
            removed += s.key
            evictor.onSpanRemoved(c, s)
        }
        evictor = PinnedCacheEvictor(maxBytes = 100L, isPinned = { false })

        evictor.onSpanAdded(cache, span("locked-oldest", 0, 60, 1))
        evictor.onSpanAdded(cache, span("temp-2", 0, 40, 2))
        // Adding temp-3 (50B) brings temporary total to 150B > 100B.
        // locked-oldest cannot be removed, so temp-2 (40B) must be evicted -> 110B,
        // then temp-3 (50B) is also evicted -> 60B <= 100B.
        evictor.onSpanAdded(cache, span("temp-3", 0, 50, 3))
        assertEquals(listOf("temp-2", "temp-3"), removed)
        assertEquals(60L, evictor.trackedTemporaryBytes())
    }

    @Test
    fun pinnedCacheEvictor_markPinnedRemovesTrackedBytesAndPreventsPrematureEviction() {
        val pinned = mutableSetOf<String>()
        val removed = mutableListOf<String>()
        lateinit var evictor: PinnedCacheEvictor
        val cache = fakeCache { c, s ->
            removed += s.key
            evictor.onSpanRemoved(c, s)
        }
        evictor = PinnedCacheEvictor(maxBytes = 100L, isPinned = { it in pinned })

        evictor.onSpanAdded(cache, span("temp-old", 0, 40, 1))
        evictor.onSpanAdded(cache, span("temp-newer", 0, 50, 2))
        assertEquals(90L, evictor.trackedTemporaryBytes())

        // Pin the newer span: its bytes must be dropped immediately so temp-old is NOT evicted.
        pinned += "temp-newer"
        evictor.markPinned("temp-newer")
        assertEquals(40L, evictor.trackedTemporaryBytes())

        evictor.onSpanAdded(cache, span("temp-3", 0, 50, 3)) // 40 + 50 = 90 <= 100
        assertTrue("temp-old must not be prematurely evicted: $removed", removed.isEmpty())
        assertEquals(90L, evictor.trackedTemporaryBytes())
    }

    @Test
    fun pinnedCacheEvictor_tracksTemporarySpansWhileEvictionPausedAndEvictsOnceResumed() {
        val pinned = mutableSetOf<String>()
        var paused = true
        val removed = mutableListOf<String>()
        lateinit var evictor: PinnedCacheEvictor
        val cache = fakeCache { c, s ->
            removed += s.key
            evictor.onSpanRemoved(c, s)
        }
        evictor = PinnedCacheEvictor(
            maxBytes = 100L,
            isPinned = { it in pinned },
            isEvictionPaused = { paused },
        )

        // During preserveLegacy, existing spans are tracked without evicting anything.
        evictor.onSpanAdded(cache, span("legacy-temp-1", 0, 60, 1))
        evictor.onSpanAdded(cache, span("legacy-download", 0, 60, 2))
        assertTrue(removed.isEmpty())
        assertEquals(120L, evictor.trackedTemporaryBytes())

        // Migration pins legacy-download and resumes eviction.
        pinned += "legacy-download"
        evictor.prunePinned()
        paused = false
        assertEquals(60L, evictor.trackedTemporaryBytes())

        // Next temp span pushes temp bytes to 120 > 100 -> legacy-temp-1 IS evicted.
        evictor.onSpanAdded(cache, span("new-temp", 0, 60, 3))
        assertEquals(listOf("legacy-temp-1"), removed)
        assertEquals(60L, evictor.trackedTemporaryBytes())
    }

    @Test
    fun pinnedCacheEvictor_retrackTemporaryReRegistersUnpinnedResidualSpansAndEvictsLater() {
        val pinned = mutableSetOf("still-pinned")
        val removed = mutableListOf<String>()
        lateinit var evictor: PinnedCacheEvictor
        val cache = fakeCache { c, s ->
            removed += s.key
            evictor.onSpanRemoved(c, s)
        }
        evictor = PinnedCacheEvictor(maxBytes = 100L, isPinned = { it in pinned })

        // Simulate a pinned download that was unpinned and removed while locked by playback:
        // it wasn't in temporarySpans yet, so retrackTemporary must account for it without
        // double-counting duplicates or tracking keys that are still pinned.
        val residual = span("unpinned-residual", 0, 70, 1)
        val pinnedSpan = span("still-pinned", 0, 80, 2)
        evictor.retrackTemporary(listOf(residual, residual, pinnedSpan))
        assertEquals(70L, evictor.trackedTemporaryBytes())

        // Once a new temporary span exceeds maxBytes, the re-tracked residual span is evicted.
        evictor.onSpanAdded(cache, span("new-temp", 0, 50, 3))
        assertEquals(listOf("unpinned-residual"), removed)
        assertEquals(50L, evictor.trackedTemporaryBytes())
    }

    @Test
    fun musicCacheEvictor_evictsLruOnTrimAndBreaksOnNonRemovableSpan() {
        val removed = mutableListOf<String>()
        lateinit var evictor: MusicCacheEvictor
        val cache = fakeCache { c, s ->
            removed += s.key
            evictor.onSpanRemoved(c, s)
        }
        evictor = MusicCacheEvictor(limit = 200L)
        evictor.onSpanAdded(cache, span("song-old", 0, 100, 10))
        evictor.onSpanAdded(cache, span("song-new", 0, 100, 20))
        assertTrue(removed.isEmpty())

        evictor.limit = 100L
        evictor.trim(cache)
        assertEquals(listOf("song-old"), removed)

        // Verify loop breaks if a span cannot be removed.
        var stuckAttempts = 0
        val stuckCache = fakeCache { _, _ -> stuckAttempts++ }
        evictor.limit = 10L
        evictor.trim(stuckCache)
        assertEquals("MusicCacheEvictor.evict must break if spans stop shrinking", 1, stuckAttempts)
    }
}
