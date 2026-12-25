package com.tingxia.app.player

/** Main-thread tracker. Settle the previous state before adopting the new one. */
class ListeningTracker(
    private val maxStepMs: Long = DEFAULT_MAX_STEP_MS,
) {
    data class Segment(val bookId: Long, val elapsedMs: Long, val endedAtMs: Long)
    private var activeBookId: Long? = null
    private var previousElapsedMs: Long? = null

    fun update(bookId: Long?, isPlaying: Boolean, elapsedMs: Long, wallMs: Long): Segment? {
        val safeMaxStepMs = maxStepMs.coerceAtLeast(1L)
        val segment = activeBookId?.let { id ->
            previousElapsedMs?.let { previous ->
                val delta = elapsedMs - previous
                if (delta > 0L) {
                    Segment(id, delta.coerceAtMost(safeMaxStepMs), wallMs)
                } else {
                    null
                }
            }
        }
        activeBookId = bookId?.takeIf { isPlaying && it > 0L }
        previousElapsedMs = elapsedMs
        return segment
    }

    companion object {
        /** Upper bound on a single listening-time step to prevent clock/doze anomalies from polluting stats. */
        const val DEFAULT_MAX_STEP_MS = 5 * 60_000L
    }
}
