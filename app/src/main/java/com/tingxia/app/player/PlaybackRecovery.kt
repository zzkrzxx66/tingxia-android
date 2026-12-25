package com.tingxia.app.player

import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.data.repo.PlaybackErrorPolicy

data class PlaybackResumePlan(
    val startIndex: Int,
    val startPositionMs: Long,
    val speed: Float,
)

fun createPlaybackResumePlan(
    book: Book,
    chapters: List<Chapter>,
    defaultSpeed: Float,
): PlaybackResumePlan? {
    if (chapters.isEmpty()) return null
    val ordered = chapters.sortedBy { it.index }
    val speed = PlaybackSpeeds.normalize(book.playbackSpeed ?: defaultSpeed)
    val matchedIndex = book.currentChapterId?.let { targetId ->
        ordered.indexOfFirst { it.id == targetId }.takeIf { it >= 0 }
    }
    if (matchedIndex == null) {
        // Missing/deleted chapter (or first play): start cleanly at chapter 0's playable start
        // instead of applying a deleted chapter's saved position onto chapter 0.
        val first = ordered.first()
        return PlaybackResumePlan(
            startIndex = 0,
            startPositionMs = first.toPlaybackPosition(book, 0L),
            speed = speed,
        )
    }
    val chapter = ordered[matchedIndex]
    val position = chapter.toPlaybackPosition(book, book.currentPositionMs)
    val playableDuration = chapter.playableDurationMs(book)
    val nearEndThreshold = playableDuration?.let { minOf(NEAR_CHAPTER_END_THRESHOLD_MS, it / 2L) } ?: 0L
    val nearEnd = playableDuration != null &&
        playableDuration > 0L &&
        position > 0L &&
        position >= (playableDuration - nearEndThreshold).coerceAtLeast(1L)
    if (chapter.completionState == 2 && nearEnd && matchedIndex + 1 < ordered.size) {
        val nextChapter = ordered[matchedIndex + 1]
        return PlaybackResumePlan(
            startIndex = matchedIndex + 1,
            startPositionMs = nextChapter.toPlaybackPosition(book, 0L),
            speed = speed,
        )
    }
    return PlaybackResumePlan(
        startIndex = matchedIndex,
        startPositionMs = position,
        speed = speed,
    )
}

private const val NEAR_CHAPTER_END_THRESHOLD_MS = 3_000L

fun shouldSkipPlaybackError(
    policy: PlaybackErrorPolicy,
    isPermissionError: Boolean,
    hasNextChapter: Boolean,
): Boolean = policy == PlaybackErrorPolicy.SKIP && !isPermissionError && hasNextChapter
