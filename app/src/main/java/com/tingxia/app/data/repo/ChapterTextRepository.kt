package com.tingxia.app.data.repo

import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.data.policy.ChapterTitleAligner
import com.tingxia.app.data.remote.FqAudioChapter
import com.tingxia.app.data.remote.FqChapterTimeline
import com.tingxia.app.data.remote.FqEndpoints
import com.tingxia.app.data.remote.FqNovelApi
import com.tingxia.app.data.remote.FqTimelineParagraph
import com.tingxia.app.data.remote.FqTimelineSentence
import com.tingxia.app.data.remote.FqTimelineSpan
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.ximalaya.XimalayaSessionManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Chapter text for the read-along drawer, with sentence timings where they can be trusted.
 *
 * Three sources, in order of preference:
 *
 * 1. **Online book, timeline** — the service returns the chapter's paragraphs plus the
 *    sentence time points. TTS books read the novel itself, so the timings line up
 *    exactly and the text can be highlighted in sync with the audio. Narrated editions
 *    return `synced = false`: their time points are computed against an older transcript
 *    revision than the one the service can fetch, so only the text is used.
 * 2. **Online book, plain text** — if the timeline request fails, the chapter text alone.
 *    Narrated editions have their own transcript under the same item id, so no chapter
 *    matching is involved.
 * 3. **Local book synced to the catalogue** — the novel's text, matched by chapter number.
 */
@Singleton
class ChapterTextRepository @Inject constructor(
    private val fqNovelApi: FqNovelApi,
    private val ximalayaSession: XimalayaSessionManager,
    private val offlineText: com.tingxia.app.download.OfflineTextStore,
) {

    private val tocCache = BoundedLruCache<String, List<FqAudioChapter>>(MAX_TOC_CACHE)
    private val timelineCache = BoundedLruCache<String, FqChapterTimeline>(MAX_TIMELINE_CACHE)
    private val tocLock = Mutex()

    class TextUnavailableException(message: String) : Exception(message)

    /** Novel book id this book's text lives under, or null when there is nothing to link to. */
    fun novelBookIdFor(book: Book): String? = when {
        book.isXimalaya -> null
        book.isFqNovel && book.isTtsVoice -> book.remoteAudioBookId
        book.isFqNovel -> book.remoteBookId
        else -> book.metaSyncSourceId
    }?.takeIf { it.isNotBlank() }

    fun canShowText(book: Book): Boolean =
        book.isXimalaya || novelBookIdFor(book) != null || (book.isFqNovel && !book.remoteAudioBookId.isNullOrBlank())

    /**
     * Text plus timings for one chapter. Always returns something renderable, or throws
     * [TextUnavailableException] when this book has no text at all.
     */
    suspend fun timelineFor(
        book: Book,
        chapter: Chapter,
        chapters: List<Chapter>,
    ): FqChapterTimeline {
        val itemId = chapter.remoteItemId?.takeIf { it.isNotBlank() }
        val audioBookId = book.remoteAudioBookId?.takeIf { it.isNotBlank() }
        if (book.isXimalaya && itemId != null && audioBookId != null) {
            val key = XimalayaEndpoints.cacheKey(audioBookId, itemId)
            offlineText.read(key)?.let { return it }
            timelineCache[key]?.let { return it }
            val raw = try {
                ximalayaSession.transcript.manuscript(itemId)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            val parsed = raw?.let { parseXimalayaManuscript(chapter.displayTitle, it) }
                ?: throw TextUnavailableException("该喜马拉雅单集暂未提供官方文稿")
            timelineCache[key] = parsed
            return parsed
        }
        if (book.isRemote && itemId != null && audioBookId != null) {
            val tone = FqEndpoints.normalizeTone(book.remoteToneId)
            val cacheKey = "fq:$audioBookId/$tone/$itemId"
            offlineText.read(FqEndpoints.cacheKey(audioBookId, itemId, tone))?.let { return it }
            timelineCache[cacheKey]?.let { return it }
            var timelineFailed = false
            val timeline = try {
                fqNovelApi.chapterTimeline(audioBookId, itemId, tone, tts = book.isTtsVoice)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                timelineFailed = true
                null
            }
            if (timeline != null) {
                timelineCache[cacheKey] = timeline
                return timeline
            }
            // Timeline unavailable (no time points, or the text has no paragraph structure):
            // fall back to the chapter's plain text under the same ids.
            // Only cache the unsynced fallback when timeline returned null cleanly (not on transient errors).
            fqNovelApi.chapterText(audioBookId, itemId)?.asTimeline()?.let { fallback ->
                if (shouldCachePlainTextFallback(timelineFailed)) {
                    timelineCache[cacheKey] = fallback
                }
                return fallback
            }
        }
        return plainTextTimeline(book, chapter, chapters)
    }

    private suspend fun plainTextTimeline(
        book: Book,
        chapter: Chapter,
        chapters: List<Chapter>,
    ): FqChapterTimeline {
        val novelBookId = novelBookIdFor(book)
            ?: throw TextUnavailableException("这本书没有关联的文字版本")
        val itemId = resolveNovelItemId(book, chapter, chapters, novelBookId)
            ?: throw TextUnavailableException("没有找到这一章对应的文字正文")
        val plainKey = "plain:$novelBookId/$itemId"
        timelineCache[plainKey]?.let { return it }
        val text = fqNovelApi.chapterText(novelBookId, itemId)
            ?: throw TextUnavailableException("没有找到这一章对应的文字正文")
        return text.asTimeline().also { timelineCache[plainKey] = it }
    }

    private fun com.tingxia.app.data.remote.FqChapterText.asTimeline(): FqChapterTimeline {
        val paragraphs = text.split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapIndexed { index, line -> FqTimelineParagraph(index, index, index == 0, line) }
        return FqChapterTimeline(
            title = title,
            synced = false,
            paragraphs = paragraphs,
            sentences = emptyList(),
        )
    }

    private suspend fun resolveNovelItemId(
        book: Book,
        chapter: Chapter,
        chapters: List<Chapter>,
        novelBookId: String,
    ): String? {
        if (book.isRemote && book.isTtsVoice) {
            return chapter.remoteItemId?.takeIf { it.isNotBlank() }
        }
        val toc = novelToc(novelBookId)
        if (toc.isEmpty()) return null
        val number = ChapterTitleAligner.parseNumber(chapter.displayTitle)
            ?: ChapterTitleAligner.localNumber(chapter)
        if (number != null) {
            toc.firstOrNull { ChapterTitleAligner.parseNumber(it.title) == number }?.let { return it.itemId }
        }
        // Positional fallback: only trustworthy when both sides have the same length,
        // otherwise a 片头 file or a missing 序章 would shift every chapter.
        if (toc.size == chapters.size) {
            return toc.getOrNull(chapter.index)?.itemId
        }
        return null
    }

    private suspend fun novelToc(novelBookId: String): List<FqAudioChapter> {
        tocCache[novelBookId]?.let { return it }
        return tocLock.withLock {
            tocCache[novelBookId] ?: fqNovelApi.novelChapters(novelBookId).also { toc ->
                if (toc.isNotEmpty()) tocCache[novelBookId] = toc
            }
        }
    }

    internal class BoundedLruCache<K, V>(private val maxEntries: Int) {
        private val map = object : LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
                size > maxEntries
        }

        @Synchronized
        operator fun get(key: K): V? = map[key]

        @Synchronized
        operator fun set(key: K, value: V) {
            map[key] = value
        }

        @Synchronized
        fun size(): Int = map.size
    }

    companion object {
        private const val MAX_TOC_CACHE = 16
        private const val MAX_TIMELINE_CACHE = 32
        private val LRC_TAG_REGEX = Regex("\\[(\\d{1,4}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")
        private val HTML_BR_REGEX = Regex("<(?:br|/p|/div|/li)\\s*/?>", RegexOption.IGNORE_CASE)
        private val HTML_TAG_REGEX = Regex("<[^>]+>")

        internal fun shouldCachePlainTextFallback(timelineFailed: Boolean): Boolean = !timelineFailed

        /**
         * Parses Ximalaya official manuscript (`lyric` or `draft`) into [FqChapterTimeline].
         * Timed LRC lines produce synced sentences for live highlight & tap-to-seek; plain or
         * HTML drafts fall back cleanly to readable paragraphs.
         */
        fun parseXimalayaManuscript(title: String, raw: String): FqChapterTimeline? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val timedEntries = mutableListOf<Pair<Long, String>>()
            for (line in trimmed.lineSequence()) {
                val matches = LRC_TAG_REGEX.findAll(line).toList()
                if (matches.isEmpty()) continue
                val text = stripHtmlEntities(line.replace(LRC_TAG_REGEX, "")).trim()
                if (text.isEmpty()) continue
                for (m in matches) {
                    val min = m.groupValues[1].toLongOrNull() ?: continue
                    val sec = m.groupValues[2].toLongOrNull() ?: continue
                    val fracStr = m.groupValues[3]
                    val fracMs = when (fracStr.length) {
                        0 -> 0L
                        1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                        else -> (fracStr.take(3).toLongOrNull() ?: 0L)
                    }
                    timedEntries += ((min * 60L + sec) * 1000L + fracMs) to text
                }
            }
            if (timedEntries.size >= 2) {
                timedEntries.sortBy { it.first }
                val paragraphs = timedEntries.mapIndexed { idx, (_, text) ->
                    FqTimelineParagraph(order = idx, index = idx, isTitle = false, text = text)
                }
                val sentences = timedEntries.mapIndexed { idx, (startMs, text) ->
                    val nextStart = timedEntries.getOrNull(idx + 1)?.first ?: (startMs + 8_000L)
                    val endMs = maxOf(startMs + 500L, nextStart)
                    FqTimelineSentence(
                        startMs = startMs,
                        endMs = endMs,
                        text = text,
                        spans = listOf(FqTimelineSpan(idx, 0, text.length)),
                    )
                }
                return FqChapterTimeline(
                    title = title,
                    synced = true,
                    paragraphs = paragraphs,
                    sentences = sentences,
                )
            }
            val cleaned = stripHtmlEntities(
                trimmed
                    .replace(HTML_BR_REGEX, "\n")
                    .replace(HTML_TAG_REGEX, ""),
            )
            val lines = cleaned.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()
            if (lines.isEmpty()) return null
            return FqChapterTimeline(
                title = title,
                synced = false,
                paragraphs = lines.mapIndexed { idx, text ->
                    FqTimelineParagraph(order = idx, index = idx, isTitle = false, text = text)
                },
                sentences = emptyList(),
            )
        }

        private fun stripHtmlEntities(text: String): String = text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
    }
}
