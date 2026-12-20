package com.tingxia.app.music.lyrics

import androidx.room.withTransaction
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.data.*
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.provider.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class MetadataTicket(val id: String, val sourceRevision: Long, val metadataRevision: Long, val generation: Long) {
    fun accepts(track: MusicTrackEntity, currentGeneration: Long): Boolean = id == track.id &&
        sourceRevision == track.sourceRevision && metadataRevision == track.metadataRevision && generation == currentGeneration
}
data class AutoLyricsResult(val candidates: List<LyricCandidate> = emptyList(), val message: String = "")

@Singleton
class MusicMetadataRepository @Inject constructor(
    private val database: TingXiaDatabase, private val dao: MusicDao,
    private val provider: MusicMetadataProvider,
    private val plugins: com.tingxia.app.music.provider.MusicPluginRepository,
) {
    private val generations = ConcurrentHashMap<String, AtomicLong>()
    private fun generation(id: String): AtomicLong {
        generations[id]?.let { return it }
        if (generations.size >= MAX_GENERATION_ENTRIES) {
            val iterator = generations.keys.iterator()
            var removed = 0
            val target = MAX_GENERATION_ENTRIES / 2
            while (iterator.hasNext() && removed < target) {
                iterator.next()
                iterator.remove()
                removed++
            }
        }
        return generations.computeIfAbsent(id) { AtomicLong() }
    }
    internal fun beginRequest(track: MusicTrackEntity) = MetadataTicket(track.id, track.sourceRevision, track.metadataRevision, generation(track.id).incrementAndGet())
    fun observe(id: String) = dao.observeTrack(id)
    suspend fun searchLyrics(query: String) = provider.lyrics(query)
    suspend fun searchCovers(query: String) = provider.covers(query)

    suspend fun automatic(id: String): AutoLyricsResult {
        val track = dao.track(id) ?: return AutoLyricsResult()
        val ticket = beginRequest(track)
        // Backup stores the chosen provider ID, not a copy of online lyrics. Restore that exact choice.
        val selectedId = track.lyricSource?.removePrefix("lrclib:")?.toLongOrNull()?.takeIf { track.lyricSource.startsWith("lrclib:") }
        if (track.lyrics == null && selectedId != null) {
            val selected = provider.lyric(selectedId)
            if (commitAutomatic(ticket) { it.copy(lyrics = selected.content ?: if (selected.instrumental) "" else null) }) matchCover(id, selected)
            return AutoLyricsResult(message = "已读取选定歌词")
        }
        if (!track.autoMatchEnabled || track.manualLyrics || track.lyrics != null) return AutoLyricsResult()
        if (track.platform == MusicPlatform.MUSICFREE.name) {
            val content = try { withTimeoutOrNull(15_000) { plugins.lyric(track.item()) } }
            catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
            if (!content.isNullOrBlank()) {
                val parsed = runCatching { LrcParser.parse(content) }.getOrNull()
                if (parsed != null && (parsed.synced || parsed.plain.isNotBlank())) {
                    if (commitAutomatic(ticket) { it.copy(lyrics = content, lyricSource = "musicfree", manualLyrics = false) }) {
                        return AutoLyricsResult(message = "已读取插件歌词")
                    }
                    return AutoLyricsResult()
                }
            }
        }
        val title = track.customTitle ?: LyricMatcher.cleanTitle(track.title)
        // A video uploader is not a verified performer. Only an explicit user artist is trusted here.
        val artist = track.customArtist ?: track.artist.takeIf { track.platform == MusicPlatform.MUSICFREE.name && it.isNotBlank() }
        val candidates = provider.lyrics(listOfNotNull(title, artist).joinToString(" "))
        val match = LyricMatcher.automatic(title, artist, track.durationMs, candidates)
            ?: if (artist == null) LyricMatcher.fromLabeledVideoTitle(track.customTitle ?: track.title, track.durationMs, candidates) else null
        if (match != null && commitAutomatic(ticket) { it.copy(lyrics = match.content ?: "", lyricSource = match.source, manualLyrics = false) }) matchCover(id, match)
        return AutoLyricsResult(candidates, if (match != null) "已匹配歌词" else if (candidates.isEmpty()) "没有找到歌词，可手动搜索或导入 LRC" else "找到歌词候选，请核对歌手和版本")
    }

    /** A cover from another catalog needs the same title, artist, album and plausible duration. */
    suspend fun matchCover(id: String, selected: LyricCandidate) {
        val track = dao.track(id) ?: return
        if (track.lyricSource != selected.source || track.customCover != null || track.matchedCover != null || selected.album.isBlank()) return
        val ticket = beginRequest(track)
        try {
            val covers = provider.covers("${selected.title} ${selected.artist}")
            fun normalized(value: String) = value.lowercase().filter { it.isLetterOrDigit() }
            val matching = covers.filter { cover ->
                normalized(cover.album) == normalized(selected.album) &&
                    LyricMatcher.score(selected.title, selected.artist, track.durationMs,
                        LyricCandidate(cover.id, cover.title, cover.artist, cover.album, cover.durationMs, false, null, null)) >= .99
            }.distinctBy { it.url }
            if (matching.size == 1) commitAutomatic(ticket) { it.copy(matchedCover = matching.single().url, coverSource = matching.single().source) }
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { /* Keep the video cover when optional artwork lookup fails. */ }
    }

    internal suspend fun commitAutomatic(ticket: MetadataTicket, change: (MusicTrackEntity) -> MusicTrackEntity): Boolean {
        currentCoroutineContext().ensureActive()
        return database.withTransaction {
            val current = dao.track(ticket.id) ?: return@withTransaction false
            if (!ticket.accepts(current, generation(ticket.id).get())) return@withTransaction false
            dao.updateTrack(change(current).copy(metadataRevision = current.metadataRevision + 1))
            true
        }
    }
    private suspend fun edit(id: String, change: (MusicTrackEntity) -> MusicTrackEntity) {
        generation(id).incrementAndGet()
        database.withTransaction {
            val track = dao.track(id) ?: return@withTransaction
            dao.updateTrack(change(track).copy(metadataRevision = track.metadataRevision + 1))
        }
    }
    suspend fun chooseLyrics(id: String, candidate: LyricCandidate) {
        require(candidate.content != null || candidate.instrumental) { "此候选没有可用歌词" }
        candidate.content?.let(LrcParser::parse)
        edit(id) { it.copy(lyrics = candidate.content ?: "", lyricSource = candidate.source, manualLyrics = true, lyricOffsetMs = 0) }
    }
    suspend fun choosePluginLyrics(id: String, match: io.github.marckuku.listentime.core.model.MusicItem) {
        val track = dao.track(id) ?: return
        val ticket = beginRequest(track)
        val source = plugins.lyrics.lyric(match) ?: error("此候选没有可用歌词")
        val content = mergePluginLyrics(source.rawLrc, source.translation) ?: error("此候选没有可用歌词")
        LrcParser.parse(content)
        check(commitAutomatic(ticket) { it.copy(lyrics = content, lyricSource = "musicfree:${match.platform}:${match.id}", manualLyrics = true, lyricOffsetMs = 0) }) { "歌曲信息已更改，请重新选择" }
    }
    suspend fun importLyrics(id: String, content: String) {
        val parsed = LrcParser.parse(content)
        require(parsed.lines.any { it.text.isNotBlank() } || parsed.plain.isNotBlank()) { "文件里没有可显示的歌词" }
        edit(id) { it.copy(lyrics = content, lyricSource = "local", manualLyrics = true, lyricOffsetMs = 0) }
    }
    suspend fun chooseCover(id: String, candidate: CoverCandidate) {
        require(MusicMetadataProvider.safeCoverUrl(candidate.url))
        edit(id) { it.copy(matchedCover = candidate.url, coverSource = candidate.source, customCover = null) }
    }
    suspend fun information(id: String, title: String, artist: String, cover: String) {
        require(title.length <= 300 && artist.length <= 300) { "歌名和歌手不能超过 300 个字" }
        require(cover.isBlank() || MusicMetadataProvider.safeCoverUrl(cover.trim())) { "封面请填写有效的 HTTPS 图片地址" }
        edit(id) { it.copy(customTitle = title.trim().takeIf(String::isNotBlank),
            customArtist = artist.trim().takeIf(String::isNotBlank), customCover = cover.trim().takeIf(String::isNotBlank)) }
    }
    suspend fun offset(id: String, delta: Long?) = edit(id) {
        it.copy(lyricOffsetMs = if (delta == null) 0 else (it.lyricOffsetMs + delta).coerceIn(-LrcParser.MAX_OFFSET, LrcParser.MAX_OFFSET))
    }
    suspend fun enableAutomatic(id: String, enabled: Boolean) = edit(id) { it.copy(autoMatchEnabled = enabled) }
    suspend fun reset(id: String, field: String) {
        if (field == "lyrics") {
            dao.track(id)?.takeIf { it.platform == MusicPlatform.MUSICFREE.name }?.let { track ->
                runCatching { plugins.clearLyricCache(track.item()) }
            }
        }
        edit(id) { when (field) {
            "lyrics" -> it.copy(lyrics = null, lyricSource = null, manualLyrics = false, lyricOffsetMs = 0)
            "cover" -> it.copy(customCover = null, matchedCover = null, coverSource = null)
            "names" -> it.copy(customTitle = null, customArtist = null)
            else -> it
        } }
    }

    private companion object {
        const val MAX_GENERATION_ENTRIES = 512
    }
}
