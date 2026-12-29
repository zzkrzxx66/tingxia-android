package com.tingxia.app.music.lyrics

import androidx.room.withTransaction
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.music.data.*
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.playback.MusicPlaybackStore
import com.tingxia.app.music.provider.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class MetadataTicket(
    val id: String,
    val sourceRevision: Long,
    val metadataRevision: Long,
    val generation: Long,
    val transient: Boolean = false,
) {
    fun accepts(track: MusicTrackEntity, currentGeneration: Long): Boolean = id == track.id &&
        sourceRevision == track.sourceRevision && metadataRevision == track.metadataRevision && generation == currentGeneration
}
data class AutoLyricsResult(val candidates: List<LyricCandidate> = emptyList(), val message: String = "")

@Singleton
class MusicMetadataRepository private constructor(
    private val dao: MusicDao,
    private val provider: MusicMetadataProvider,
    private val plugins: com.tingxia.app.music.provider.MusicPluginRepository,
    private val store: MusicPlaybackStore,
    private val runInTransaction: suspend (suspend () -> Any?) -> Any?,
) {
    @Inject
    constructor(
        database: TingXiaDatabase,
        dao: MusicDao,
        provider: MusicMetadataProvider,
        plugins: com.tingxia.app.music.provider.MusicPluginRepository,
        store: MusicPlaybackStore,
    ) : this(dao, provider, plugins, store, { block -> database.withTransaction { block() } })

    constructor(
        database: TingXiaDatabase,
        dao: MusicDao,
        provider: MusicMetadataProvider,
        plugins: com.tingxia.app.music.provider.MusicPluginRepository,
    ) : this(database, dao, provider, plugins, MusicPlaybackStore())

    internal constructor(
        dao: MusicDao,
        provider: MusicMetadataProvider,
        plugins: com.tingxia.app.music.provider.MusicPluginRepository,
        store: MusicPlaybackStore,
    ) : this(dao, provider, plugins, store, { block -> block() })

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> inTransaction(block: suspend () -> T): T = runInTransaction { block() } as T

    private val generations = ConcurrentHashMap<String, AtomicLong>()
    private val transientLock = Any()
    private val transientTracks = MutableStateFlow<Map<String, MusicTrackEntity>>(emptyMap())
    private val transientOrder = ArrayDeque<String>()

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

    private fun playbackItemFor(id: String): MusicItem? {
        val state = store.state.value
        return state.item?.takeIf { it.stableId == id }
            ?: state.queue.firstOrNull { it.item.stableId == id }?.item
    }

    private fun putTransientLocked(entity: MusicTrackEntity) {
        val updated = transientTracks.value.toMutableMap()
        updated[entity.id] = entity
        transientOrder.remove(entity.id)
        transientOrder.addLast(entity.id)
        while (transientOrder.size > MAX_TRANSIENT_ENTRIES) {
            val oldest = transientOrder.removeFirst()
            updated.remove(oldest)
        }
        transientTracks.value = updated
    }

    fun evictTransient(id: String) {
        synchronized(transientLock) {
            if (transientTracks.value.containsKey(id)) {
                transientOrder.remove(id)
                transientTracks.value = transientTracks.value - id
            }
        }
    }

    private fun mergeTransientIntoSaved(saved: MusicTrackEntity, transient: MusicTrackEntity): MusicTrackEntity =
        saved.copy(
            customTitle = saved.customTitle ?: transient.customTitle,
            customArtist = saved.customArtist ?: transient.customArtist,
            customCover = saved.customCover ?: transient.customCover,
            lyrics = saved.lyrics ?: transient.lyrics,
            lyricSource = saved.lyricSource ?: transient.lyricSource,
            lyricOffsetMs = if (saved.lyricOffsetMs != 0L) saved.lyricOffsetMs else transient.lyricOffsetMs,
            manualLyrics = saved.manualLyrics || transient.manualLyrics,
            autoMatchEnabled = saved.autoMatchEnabled && transient.autoMatchEnabled,
            matchedCover = saved.matchedCover ?: transient.matchedCover,
            coverSource = saved.coverSource ?: transient.coverSource,
        )

    /** Called inside the same Room transaction as the initial insert. A rollback keeps the edits. */
    internal fun forLibrary(item: MusicItem): MusicTrackEntity {
        val row = item.entity()
        val pending = transientTracks.value[row.id] ?: return row
        return mergeTransientIntoSaved(row, pending).copy(metadataRevision = pending.metadataRevision)
    }

    private suspend fun resolveTrack(id: String): Pair<MusicTrackEntity, Boolean>? {
        val saved = dao.track(id)
        if (saved != null) {
            val merged = transientTracks.value[id]?.takeIf { saved.metadataRevision == 0L }
                ?.let { mergeTransientIntoSaved(saved, it) }
                ?: saved
            return merged to true
        }
        return synchronized(transientLock) {
            transientTracks.value[id]?.let { return@synchronized it to false }
            val playing = playbackItemFor(id)?.entity() ?: return@synchronized null
            putTransientLocked(playing)
            playing to false
        }
    }

    internal fun beginRequest(track: MusicTrackEntity, transient: Boolean = false) =
        MetadataTicket(track.id, track.sourceRevision, track.metadataRevision, generation(track.id).incrementAndGet(), transient)

    fun observe(id: String): Flow<MusicTrackEntity?> {
        val savedFlow = dao.observeTrack(id)
        val transientFlow = transientTracks.map { it[id] }.distinctUntilChanged()
        val playbackFlow = store.state
            .map { state ->
                state.item?.takeIf { it.stableId == id }
                    ?: state.queue.firstOrNull { it.item.stableId == id }?.item
            }
            .distinctUntilChanged()
        return combine(savedFlow, transientFlow, playbackFlow) { saved, transient, playing ->
            when {
                saved != null && transient != null && saved.metadataRevision == 0L -> mergeTransientIntoSaved(saved, transient)
                saved != null -> saved
                transient != null -> transient
                playing != null -> playing.entity()
                else -> null
            }
        }.distinctUntilChanged()
    }

    suspend fun searchLyrics(query: String) = provider.lyrics(query)
    suspend fun searchCovers(query: String) = provider.covers(query)

    suspend fun automatic(id: String): AutoLyricsResult {
        val (track, persisted) = resolveTrack(id) ?: return AutoLyricsResult()
        val ticket = beginRequest(track, transient = !persisted)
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
        val (track, persisted) = resolveTrack(id) ?: return
        if (track.lyricSource != selected.source || track.customCover != null || track.matchedCover != null || selected.album.isBlank()) return
        val ticket = beginRequest(track, transient = !persisted)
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
        val persistedResult = inTransaction {
            val current = dao.track(ticket.id) ?: return@inTransaction null
            val accepts = if (ticket.transient) {
                // Track was saved to library while a transient metadata fetch was in flight.
                ticket.id == current.id &&
                    current.metadataRevision == 0L &&
                    ticket.sourceRevision == current.sourceRevision &&
                    ticket.generation == generation(ticket.id).get()
            } else {
                ticket.accepts(current, generation(ticket.id).get())
            }
            if (!accepts) return@inTransaction false
            val base = transientTracks.value[ticket.id]?.takeIf { current.metadataRevision == 0L }
                ?.let { mergeTransientIntoSaved(current, it) }
                ?: current
            dao.updateTrack(change(base).copy(metadataRevision = current.metadataRevision + 1))
            true
        }
        if (persistedResult != null) {
            if (persistedResult) evictTransient(ticket.id)
            return persistedResult
        }
        if (!ticket.transient) return false
        return synchronized(transientLock) {
            val current = transientTracks.value[ticket.id] ?: playbackItemFor(ticket.id)?.entity() ?: return@synchronized false
            if (!ticket.accepts(current, generation(ticket.id).get())) return@synchronized false
            putTransientLocked(change(current).copy(metadataRevision = current.metadataRevision + 1))
            true
        }
    }
    private suspend fun edit(id: String, change: (MusicTrackEntity) -> MusicTrackEntity) {
        generation(id).incrementAndGet()
        val persisted = inTransaction {
            val track = dao.track(id) ?: run {
                // Serialize a transient edit with promotion by a like, playlist or download.
                synchronized(transientLock) {
                    val current = transientTracks.value[id] ?: playbackItemFor(id)?.entity() ?: return@synchronized
                    putTransientLocked(change(current).copy(metadataRevision = current.metadataRevision + 1))
                }
                return@inTransaction false
            }
            val base = transientTracks.value[id]?.takeIf { track.metadataRevision == 0L }
                ?.let { mergeTransientIntoSaved(track, it) }
                ?: track
            dao.updateTrack(change(base).copy(metadataRevision = track.metadataRevision + 1))
            true
        }
        if (persisted) evictTransient(id)
    }
    suspend fun chooseLyrics(id: String, candidate: LyricCandidate) {
        require(candidate.content != null || candidate.instrumental) { "此候选没有可用歌词" }
        candidate.content?.let(LrcParser::parse)
        edit(id) { it.copy(lyrics = candidate.content ?: "", lyricSource = candidate.source, manualLyrics = true, lyricOffsetMs = 0) }
    }
    suspend fun choosePluginLyrics(id: String, match: io.github.marckuku.listentime.core.model.MusicItem) {
        val (track, persisted) = resolveTrack(id) ?: return
        val ticket = beginRequest(track, transient = !persisted)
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
            resolveTrack(id)?.first?.takeIf { it.platform == MusicPlatform.MUSICFREE.name }?.let { track ->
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
        const val MAX_TRANSIENT_ENTRIES = 64
    }
}
