package com.tingxia.app.player

import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.Chapter

/** Persistent positions are relative to the original chapter, including its intro. */
fun Chapter.playbackClip(book: Book): ChapterClip = chapterClip(
    durationMs, book.skipIntroMs, book.skipOutroMs, clipStartMs, clipEndMs,
)

fun Chapter.playbackOffsetMs(book: Book): Long =
    (playbackClip(book).startMs - (clipStartMs ?: 0L)).coerceAtLeast(0L)

fun Chapter.toPlaybackPosition(book: Book, chapterPositionMs: Long): Long =
    clampToChapterClip(chapterPositionMs - playbackOffsetMs(book), playbackClip(book), durationMs)

fun Chapter.playableDurationMs(book: Book): Long? {
    if (durationMs <= 0L && clipEndMs == null) return null
    val clip = playbackClip(book)
    return clip.playableDurationMs ?: (durationMs - playbackOffsetMs(book)).coerceAtLeast(0L)
}

/** Null means the remaining catalogue has unknown durations; do not display a confident zero. */
fun remainingPlaybackMs(book: Book, chapters: List<Chapter>, chapterId: Long?, positionMs: Long): Long? {
    return RemainingPlaybackIndex(book, chapters).remaining(chapterId, positionMs)
}

/** Built only when the catalogue or clip settings change; position updates are O(1). */
class RemainingPlaybackIndex(private val book: Book, chapters: List<Chapter>) {
    private val ordered = chapters.filter { it.bookId == book.id }.sortedBy { it.index }
    private val indices = ordered.mapIndexed { index, chapter -> chapter.id to index }.toMap()
    private val totals = arrayOfNulls<Long>(ordered.size + 1).apply {
        this[ordered.size] = 0L
        for (i in ordered.indices.reversed()) {
            val duration = ordered[i].playableDurationMs(book)
            val next = this[i + 1]
            this[i] = if (duration == null || next == null) null else duration + next
        }
    }
    fun remaining(chapterId: Long?, positionMs: Long): Long? {
        if (ordered.isEmpty()) return null
        val index = indices[chapterId] ?: 0
        val total = totals[index] ?: return null
        return (total - ordered[index].toPlaybackPosition(book, positionMs)).coerceAtLeast(0L)
    }
}
