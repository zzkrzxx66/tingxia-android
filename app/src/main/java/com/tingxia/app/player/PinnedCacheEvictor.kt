package com.tingxia.app.player

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/** SimpleCache invokes callbacks under its lock. Only temporary spans count towards the cap. */
@UnstableApi
class PinnedCacheEvictor(private val maxBytes: Long, private val isPinned: (String) -> Boolean) : CacheEvictor {
    private val temporarySpans = TreeSet<CacheSpan>(
        compareBy<CacheSpan> { it.lastTouchTimestamp }.thenBy { it.key }.thenBy { it.position },
    )
    private var temporaryBytes = 0L

    override fun requiresCacheSpanTouches() = true
    override fun onCacheInitialized() = Unit
    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (!isPinned(key)) evict(cache, if (length == C.LENGTH_UNSET.toLong()) 0L else length)
    }
    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        if (!isPinned(span.key)) {
            if (temporarySpans.add(span)) {
                temporaryBytes += span.length
            }
            evict(cache, 0L)
        }
    }
    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        if (temporarySpans.remove(span)) {
            temporaryBytes = (temporaryBytes - span.length).coerceAtLeast(0L)
        }
    }
    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }
    private fun evict(cache: Cache, incoming: Long) {
        while (temporaryBytes + incoming > maxBytes && temporarySpans.isNotEmpty()) {
            val oldest = temporarySpans.first()
            if (isPinned(oldest.key)) {
                if (temporarySpans.remove(oldest)) {
                    temporaryBytes = (temporaryBytes - oldest.length).coerceAtLeast(0L)
                }
                continue
            }
            val beforeSize = temporarySpans.size
            cache.removeSpan(oldest)
            if (temporarySpans.size >= beforeSize && temporarySpans.firstOrNull() == oldest) {
                break
            }
        }
    }
}
