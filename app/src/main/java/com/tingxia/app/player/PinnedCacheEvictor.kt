package com.tingxia.app.player

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/** SimpleCache invokes callbacks under its lock. Only temporary spans count towards the cap. */
@UnstableApi
class PinnedCacheEvictor(
    private val maxBytes: Long,
    private val isPinned: (String) -> Boolean,
    private val isEvictionPaused: () -> Boolean = { false },
) : CacheEvictor {
    private val temporarySpans = TreeSet<CacheSpan>(
        compareBy<CacheSpan> { it.lastTouchTimestamp }.thenBy { it.key }.thenBy { it.position },
    )
    private var temporaryBytes = 0L

    override fun requiresCacheSpanTouches() = true
    override fun onCacheInitialized() = Unit

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        synchronized(this) {
            if (!isPinned(key)) evict(cache, if (length == C.LENGTH_UNSET.toLong()) 0L else length)
        }
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        synchronized(this) {
            if (!isPinned(span.key)) {
                if (temporarySpans.add(span)) {
                    temporaryBytes += span.length
                }
                evict(cache, 0L)
            }
        }
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        synchronized(this) {
            if (temporarySpans.remove(span)) {
                temporaryBytes = (temporaryBytes - span.length).coerceAtLeast(0L)
            }
        }
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        synchronized(this) {
            onSpanRemoved(cache, oldSpan)
            onSpanAdded(cache, newSpan)
        }
    }

    /** Immediately removes already-tracked spans for [key] when it becomes pinned. */
    fun markPinned(key: String) {
        synchronized(this) {
            val it = temporarySpans.iterator()
            while (it.hasNext()) {
                val span = it.next()
                if (span.key == key) {
                    it.remove()
                    temporaryBytes = (temporaryBytes - span.length).coerceAtLeast(0L)
                }
            }
        }
    }

    /** Reconciles [temporarySpans] against current [isPinned] state (e.g. after legacy pin migration). */
    fun prunePinned() {
        synchronized(this) {
            prunePinnedLocked()
        }
    }

    /** Re-registers still-present unpinned spans (e.g. locked during removal) for future LRU eviction. */
    fun retrackTemporary(spans: Collection<CacheSpan>) {
        if (spans.isEmpty()) return
        synchronized(this) {
            for (span in spans) {
                if (!isPinned(span.key) && temporarySpans.add(span)) {
                    temporaryBytes += span.length
                }
            }
        }
    }

    internal fun trackedTemporaryBytes(): Long = synchronized(this) { temporaryBytes }

    private fun prunePinnedLocked() {
        val it = temporarySpans.iterator()
        while (it.hasNext()) {
            val span = it.next()
            if (isPinned(span.key)) {
                it.remove()
                temporaryBytes = (temporaryBytes - span.length).coerceAtLeast(0L)
            }
        }
    }

    private fun evict(cache: Cache, incoming: Long) {
        if (isEvictionPaused()) return
        if (temporaryBytes + incoming <= maxBytes) return
        // Drop any newly pinned spans before evicting older temporary spans so pinned bytes
        // never inflate temporaryBytes and cause premature eviction.
        prunePinnedLocked()
        val skippedLocked = HashSet<CacheSpan>()
        while (temporaryBytes + incoming > maxBytes) {
            val candidate = temporarySpans.firstOrNull { it !in skippedLocked } ?: break
            if (isPinned(candidate.key)) {
                if (temporarySpans.remove(candidate)) {
                    temporaryBytes = (temporaryBytes - candidate.length).coerceAtLeast(0L)
                }
                continue
            }
            val beforeSize = temporarySpans.size
            cache.removeSpan(candidate)
            if (temporarySpans.size >= beforeSize && candidate in temporarySpans) {
                // Span is currently locked by an active reader/writer; skip it and continue
                // evicting newer evictable temporary spans instead of aborting eviction.
                skippedLocked.add(candidate)
            }
        }
    }
}
