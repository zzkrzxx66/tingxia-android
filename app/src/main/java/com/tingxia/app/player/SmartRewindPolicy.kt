package com.tingxia.app.player

/**
 * Pure policy for audiobook Smart Rewind: rewinds playback slightly upon resuming after a pause
 * so the listener can effortlessly pick up narrative context.
 */
object SmartRewindPolicy {
    const val SHORT_PAUSE_THRESHOLD_MS = 30_000L
    const val MEDIUM_PAUSE_THRESHOLD_MS = 300_000L
    const val LONG_PAUSE_THRESHOLD_MS = 1_800_000L

    const val SHORT_REWIND_MS = 3_000L
    const val MEDIUM_REWIND_MS = 5_000L
    const val LONG_REWIND_MS = 10_000L

    const val MIN_POSITION_FOR_REWIND_MS = 2_000L

    /**
     * Returns how many milliseconds to rewind given how long playback stayed paused.
     * - `< 30s` -> `0ms`
     * - `30s ..< 5min` -> `3s`
     * - `5min ..< 30min` -> `5s`
     * - `>= 30min` -> `10s`
     */
    fun rewindMsForPauseDuration(pausedMs: Long): Long = when {
        pausedMs < SHORT_PAUSE_THRESHOLD_MS -> 0L
        pausedMs < MEDIUM_PAUSE_THRESHOLD_MS -> SHORT_REWIND_MS
        pausedMs < LONG_PAUSE_THRESHOLD_MS -> MEDIUM_REWIND_MS
        else -> LONG_REWIND_MS
    }

    /**
     * Computes the target player position (relative to current clip start, >= 0) when resuming.
     * Returns `null` when no rewind should be performed.
     */
    fun computeRewindTargetPosition(currentPositionMs: Long, pausedMs: Long): Long? {
        if (currentPositionMs <= MIN_POSITION_FOR_REWIND_MS) return null
        val rewindMs = rewindMsForPauseDuration(pausedMs)
        if (rewindMs <= 0L) return null
        return (currentPositionMs - rewindMs).coerceAtLeast(0L)
    }
}
