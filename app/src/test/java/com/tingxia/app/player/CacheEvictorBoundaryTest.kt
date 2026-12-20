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
        evictor = PinnedCacheEvictor(maxBytes = 100L) { it in pinned }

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
        val evictor = PinnedCacheEvictor(maxBytes = 50L) { false }
        val stuckCache = fakeCache { _, _ ->
            attempts++
            // Intentionally do NOT call evictor.onSpanRemoved (simulating a locked span).
        }
        evictor.onSpanAdded(stuckCache, span("locked-temp", 0, 100, 1))
        assertEquals("Eviction must break instead of infinite-looping", 1, attempts)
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
