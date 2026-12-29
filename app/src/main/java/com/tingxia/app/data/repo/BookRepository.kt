package com.tingxia.app.data.repo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import com.tingxia.app.data.db.BookDao
import com.tingxia.app.data.db.BookEntity
import com.tingxia.app.data.db.BookmarkDao
import com.tingxia.app.data.db.ChapterDao
import com.tingxia.app.data.db.ChapterEntity
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.data.importer.ChapterIdentity
import com.tingxia.app.data.importer.FolderScanner
import com.tingxia.app.data.importer.RescanPlanner
import com.tingxia.app.data.importer.ScanProgress
import com.tingxia.app.data.importer.ScannedChapter
import com.tingxia.app.data.model.Book
import com.tingxia.app.data.model.Chapter
import com.tingxia.app.data.model.ChapterOffsetIndex
import com.tingxia.app.data.model.ShelfFilter
import com.tingxia.app.data.model.ShelfSort
import com.tingxia.app.data.model.toModel
import com.tingxia.app.data.policy.OnlineMetaSyncPolicy
import com.tingxia.app.data.policy.SafPermissionPolicy
import com.tingxia.app.data.policy.remoteTotalDuration
import com.tingxia.app.data.remote.FqAudioChapter
import com.tingxia.app.data.remote.FqAudioMeta
import com.tingxia.app.data.remote.FqAudioTone
import com.tingxia.app.data.remote.FqSearchBook
import com.tingxia.app.data.remote.FqVoiceChoice
import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.data.remote.ximalaya.XmlyAlbumDetail
import com.tingxia.app.data.remote.ximalaya.XmlyTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class RescanPreview(
    val bookId: Long,
    val plan: RescanPlanner.Plan,
    val affectedBookmarkCount: Int,
    val baseChapterFingerprint: String,
    val scannedCoverPath: String?,
)

data class RescanApplyResult(
    val book: Book,
    val chapters: List<Chapter>,
    val currentChapterId: Long?,
    val currentPositionMs: Long,
    val removedChapterIds: Set<Long>,
)

class ReauthDecisionRequiredException(val preview: RescanPreview) : Exception("请确认重新授权后的章节对应关系")
class PersistablePermissionException : Exception("无法保存该目录的长期读取权限，请尝试其他文件管理器或目录")
class StaleRescanPreviewException : Exception("目录内容已发生变化，请重新扫描后再应用")

data class OnlineMetaSyncOutcome(
    val chapterTitlesApplied: Int,
    val coverReplaced: Boolean,
)

@Singleton
class BookRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: TingXiaDatabase,
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val bookmarkDao: BookmarkDao,
    private val listenSessionDao: com.tingxia.app.data.db.ListenSessionDao,
    private val folderScanner: FolderScanner,
) {
    private val offsetIndexCache = ConcurrentHashMap<Long, ChapterOffsetIndex>()

    fun observeBooks(): Flow<List<Book>> =
        bookDao.observeBooks().map { list -> list.map { it.toModel() } }

    fun observeHasReauthBooks(): Flow<Boolean> =
        bookDao.observeHasReauthBooks()

    fun observeBooks(
        query: String,
        sort: ShelfSort,
        filter: ShelfFilter,
    ): Flow<List<Book>> =
        bookDao.observeBooksFiltered(
            query = query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"),
            sort = sort.name,
            filter = filter.name,
        ).map { list -> list.map { it.toModel() } }

    fun observeBook(id: Long): Flow<Book?> =
        bookDao.observeBook(id).map { it?.toModel() }

    fun observeRecentBook(): Flow<Book?> =
        bookDao.observeRecentBook().map { it?.toModel() }

    fun observeChapters(bookId: Long): Flow<List<Chapter>> =
        chapterDao.observeChapters(bookId).map { list -> list.map { it.toModel() } }

    suspend fun getBook(id: Long): Book? = bookDao.getBook(id)?.toModel()

    suspend fun getRecentBook(): Book? = bookDao.getRecentBook()?.toModel()

    fun observeChapterTimings() = chapterDao.observeTimings()

    suspend fun getChapters(bookId: Long): List<Chapter> =
        chapterDao.getChapters(bookId).map { it.toModel() }

    suspend fun getChapter(id: Long): Chapter? = chapterDao.getChapter(id)?.toModel()

    suspend fun findBookIdByRootUri(rootUri: String): Long? =
        bookDao.findIdByRootUri(rootUri)

    suspend fun importFqNovelBook(
        book: FqSearchBook,
        choice: FqVoiceChoice,
        chapters: List<FqAudioChapter>,
        meta: FqAudioMeta? = null,
    ): Long = database.withTransaction {
        require(chapters.isNotEmpty()) { "这个演播版本暂无可用章节" }
        // TTS editions share the novel's own catalogue, so the tone has to be part of
        // the identity: the same book read by two voices is two shelf entries.
        val rootUri = if (choice.isTts) {
            "fqnovel://${choice.audioBookId}/tts/${choice.toneId}"
        } else {
            "fqnovel://${choice.audioBookId}"
        }
        bookDao.findIdByRootUri(rootUri)?.let { return@withTransaction it }
        val now = System.currentTimeMillis()
        val bookId = bookDao.insertBook(
            BookEntity(
                title = book.title,
                author = book.author,
                coverPath = book.coverUrl ?: meta?.coverUrl,
                rootUri = rootUri,
                needsReauth = false,
                lastScannedAt = now,
                sourceType = "FQNOVEL",
                remoteBookId = book.bookId,
                remoteAudioBookId = choice.audioBookId,
                remoteToneId = choice.toneId,
                description = book.description ?: meta?.description,
                category = book.category,
                wordCount = book.wordCount,
                totalDurationMs = meta?.totalDurationMs ?: 0L,
                remoteScore = meta?.score ?: book.score,
                remoteListenCount = meta?.listenCount ?: book.listenCount,
                remoteFinished = meta?.finished ?: book.finished,
                remoteLastChapterTitle = meta?.lastChapterTitle,
                remoteUpdateCheckedAt = now,
            ),
        )
        val ids = chapterDao.insertAll(
            chapters.map { chapter ->
                chapterEntityFor(bookId, choice.audioBookId, choice.toneId, chapter)
            },
        )
        if (ids.isNotEmpty()) bookDao.updateProgress(bookId, ids.first(), 0L, 0L, 0L)
        invalidateOffsetIndex(bookId)
        bookId
    }

    /**
     * Imports a Ximalaya album onto TingXia's shelf as a
     * first-class [com.tingxia.app.data.model.BookSourceType.XIMALAYA] audiobook.
     * When [includePaid] is true (default), all chapters are imported so logged-in accounts can
     * play authorized/VIP/listening-time episodes seamlessly.
     */
    suspend fun importXimalayaAlbum(
        detail: XmlyAlbumDetail,
        tracks: List<XmlyTrack>,
        includePaid: Boolean = true,
        skipIntroMs: Long = 0L,
        skipOutroMs: Long = 0L,
    ): Long = database.withTransaction {
        val album = detail.album
        val candidateTracks = (if (includePaid) tracks else tracks.filter { !it.paid }).distinctBy { it.id }
        require(candidateTracks.isNotEmpty()) {
            if (includePaid) "该专辑暂无可导入的音频章节" else "该专辑暂无公开免费的音频章节，请先登录喜马拉雅账号"
        }
        val rootUri = XimalayaEndpoints.rootUri(album.id)
        val existingId = bookDao.findIdByRootUri(rootUri)
        if (existingId != null) {
            applyXimalayaUpdateLocked(existingId, detail, candidateTracks, includePaid = includePaid)
            return@withTransaction existingId
        }
        val now = System.currentTimeMillis()
        val ordered = candidateTracks.sortedBy { it.orderNo ?: Int.MAX_VALUE }
        val totalDurationMs = ordered.sumOf { it.durationMs }
        val bookId = bookDao.insertBook(
            BookEntity(
                title = album.title.ifBlank { "喜马拉雅专辑 ${album.id}" },
                author = album.artist.takeIf { it.isNotBlank() },
                coverPath = album.coverUrl,
                rootUri = rootUri,
                needsReauth = false,
                lastScannedAt = now,
                sourceType = XimalayaEndpoints.SOURCE_TYPE,
                remoteBookId = album.id,
                remoteAudioBookId = album.id,
                remoteToneId = null,
                description = album.intro.takeIf { it.isNotBlank() },
                category = detail.tags.take(3).joinToString(" · ").takeIf { it.isNotBlank() },
                totalDurationMs = totalDurationMs,
                skipIntroMs = skipIntroMs.coerceAtLeast(0L),
                skipOutroMs = skipOutroMs.coerceAtLeast(0L),
                remoteScore = album.score?.let { String.format(java.util.Locale.ROOT, "%.1f", it) },
                remoteListenCount = album.playCount ?: 0L,
                remoteFinished = album.finished,
                remoteLastChapterTitle = ordered.lastOrNull()?.title,
                remoteUpdateCheckedAt = now,
            ),
        )
        val ids = chapterDao.insertAll(
            ordered.mapIndexed { idx, track ->
                ximalayaChapterEntityFor(bookId, album.id, idx, track)
            },
        )
        if (ids.isNotEmpty()) bookDao.updateProgress(bookId, ids.first(), 0L, 0L, 0L)
        invalidateOffsetIndex(bookId)
        bookId
    }

    suspend fun importXimalayaCoreAlbum(
        detail: io.github.marckuku.listentime.core.model.AlbumDetail,
        tracks: List<io.github.marckuku.listentime.core.model.Track>,
        includePaid: Boolean = true,
        skipIntroMs: Long = 0L,
        skipOutroMs: Long = 0L,
    ): Long = importXimalayaAlbum(
        detail = detail.toLegacyDetail(),
        tracks = tracks.map { it.toLegacyTrack(detail.album.id) },
        includePaid = includePaid,
        skipIntroMs = skipIntroMs,
        skipOutroMs = skipOutroMs,
    )

    suspend fun findChapterIdByRemoteItemId(bookId: Long, remoteItemId: String): Long? =
        chapterDao.findIdByRemoteItemId(bookId, remoteItemId)

    suspend fun getRemoteItemIds(bookId: Long): Set<String> =
        chapterDao.remoteItemIds(bookId).toHashSet()

    suspend fun applyXimalayaUpdate(
        bookId: Long,
        detail: XmlyAlbumDetail,
        tracks: List<XmlyTrack>,
        includePaid: Boolean = true,
    ): RemoteUpdateResult = database.withTransaction {
        applyXimalayaUpdateLocked(bookId, detail, tracks, includePaid = includePaid)
    }

    suspend fun applyXimalayaCoreUpdate(
        bookId: Long,
        detail: io.github.marckuku.listentime.core.model.AlbumDetail,
        tracks: List<io.github.marckuku.listentime.core.model.Track>,
        includePaid: Boolean = true,
    ): RemoteUpdateResult = applyXimalayaUpdate(
        bookId = bookId,
        detail = detail.toLegacyDetail(),
        tracks = tracks.map { it.toLegacyTrack(detail.album.id) },
        includePaid = includePaid,
    )

    private suspend fun applyXimalayaUpdateLocked(
        bookId: Long,
        detail: XmlyAlbumDetail,
        tracks: List<XmlyTrack>,
        includePaid: Boolean = true,
    ): RemoteUpdateResult {
        val book = bookDao.getBook(bookId)
            ?: return RemoteUpdateResult(bookId, "", 0, null, null, checked = false)
        if (book.sourceType != XimalayaEndpoints.SOURCE_TYPE || book.remoteAudioBookId.isNullOrBlank()) {
            return RemoteUpdateResult(bookId, book.title, 0, null, null, checked = false)
        }
        val album = detail.album
        val now = System.currentTimeMillis()
        val known = chapterDao.remoteItemIds(bookId).toHashSet()
        var nextIndex = chapterDao.maxIndex(bookId) + 1
        val orderedTracks = tracks
            .filter { includePaid || !it.paid }
            .distinctBy { it.id }
            .sortedBy { it.orderNo ?: Int.MAX_VALUE }
        val fresh = orderedTracks
            .filter { it.id !in known }
        if (fresh.isNotEmpty()) {
            chapterDao.insertAll(
                fresh.map { track ->
                    ximalayaChapterEntityFor(bookId, book.remoteAudioBookId, nextIndex++, track)
                },
            )
            // Only backfills require reindexing. Keep chapter IDs, progress and custom metadata.
            if (fresh.any { (it.orderNo ?: Int.MAX_VALUE) <= known.size }) {
                val current = chapterDao.getForBook(bookId)
                val order = orderedTracks.mapNotNull { track -> track.orderNo?.let { track.id to it } }.toMap()
                val merged = mergeEpisodeOrder(current, order)
                val changed = merged.withIndex().filter { (index, row) -> row.index != index }
                // The unique (bookId, index) constraint also applies inside this transaction.
                changed.forEach { (index, row) -> chapterDao.updateIndex(row.id, -1 - index) }
                changed.forEach { (index, row) -> chapterDao.updateIndex(row.id, index) }
            }
            bookDao.addNewChapterCount(bookId, fresh.size)
            val newTotal = chapterDao.totalDuration(bookId)
            if (newTotal > 0L) bookDao.updateTotalDuration(bookId, newTotal)
            invalidateOffsetIndex(bookId)
        }
        val latestTitle = orderedTracks
            .filter { it.orderNo != null }
            .maxByOrNull { it.orderNo!! }
            ?.title
            ?: fresh.lastOrNull()?.title
            ?: orderedTracks.lastOrNull()?.title
            ?: book.remoteLastChapterTitle
        bookDao.updateRemoteFacts(
            bookId = bookId,
            score = album.score?.let { String.format(java.util.Locale.ROOT, "%.1f", it) } ?: book.remoteScore,
            listenCount = album.playCount ?: book.remoteListenCount,
            finished = album.finished ?: book.remoteFinished,
            lastChapterTitle = latestTitle,
            checkedAt = now,
        )
        return RemoteUpdateResult(
            bookId = bookId,
            bookTitle = book.title,
            addedCount = fresh.size,
            lastChapterTitle = latestTitle,
            finished = album.finished,
        )
    }

    private fun io.github.marckuku.listentime.core.model.AlbumDetail.toLegacyDetail(): XmlyAlbumDetail =
        XmlyAlbumDetail(
            album = com.tingxia.app.data.remote.ximalaya.XmlyAlbum(
                id = album.id,
                title = album.title,
                artist = album.artist,
                intro = album.intro,
                coverUrl = album.coverUrl,
                trackCount = album.trackCount,
                anchorUid = album.anchorUid,
                anchorAvatarUrl = album.anchorAvatarUrl,
                playCount = stats.playCount,
                score = stats.score,
                finished = stats.finished,
                paid = paid,
            ),
            tags = tags,
            anchorVerified = anchorVerified,
            recordDescending = recordDescending,
        )

    private fun io.github.marckuku.listentime.core.model.Track.toLegacyTrack(fallbackAlbumId: String): XmlyTrack =
        XmlyTrack(
            id = id,
            albumId = albumId.ifBlank { fallbackAlbumId },
            title = title.ifBlank { "第 ${orderNo ?: 1} 集" },
            artist = artist,
            albumTitle = albumTitle,
            durationSeconds = durationSeconds,
            orderNo = officialPosition ?: orderNo,
            paid = paid == true,
            coverUrl = coverUrl,
            playCount = playCount,
            publishedAtMillis = publishedAtMillis,
        )

    private fun ximalayaChapterEntityFor(
        bookId: Long,
        albumId: String,
        index: Int,
        track: XmlyTrack,
    ) = ChapterEntity(
        bookId = bookId,
        title = track.title,
        uri = XimalayaEndpoints.streamUri(albumId, track.id),
        index = index,
        durationMs = track.durationMs,
        fileName = track.title,
        relativePath = track.title,
        mimeType = "audio/mp4",
        stableKey = "ximalaya:$albumId:${track.id}",
        remoteItemId = track.id,
    )

    private fun chapterEntityFor(
        bookId: Long,
        audioBookId: String,
        toneId: String,
        chapter: FqAudioChapter,
    ) = ChapterEntity(
        bookId = bookId,
        title = chapter.title,
        uri = "fqnovel://$audioBookId/${chapter.itemId}?toneId=$toneId",
        index = chapter.index,
        fileName = chapter.title,
        relativePath = chapter.title,
        // TTS chapters arrive as Opus in Ogg; narrated ones as AAC in MP4.
        mimeType = if (toneId == "0") "audio/mp4" else "audio/ogg",
        stableKey = "fqnovel:$audioBookId:$toneId:${chapter.itemId}",
        remoteItemId = chapter.itemId,
    )

    /**
     * Result of one 追更 check: how many chapters were appended and what upstream now says
     * about the book. [addedCount] 0 with [checked] true means "nothing new".
     */
    data class RemoteUpdateResult(
        val bookId: Long,
        val bookTitle: String,
        val addedCount: Int,
        val lastChapterTitle: String?,
        val finished: Boolean?,
        val checked: Boolean = true,
    )

    /**
     * Append chapters that appeared upstream since the last check.
     *
     * Existing rows are never touched, so chapter ids, progress, bookmarks and custom
     * titles all survive; only genuinely new item ids are inserted at the tail.
     */
    suspend fun applyRemoteUpdate(
        bookId: Long,
        chapters: List<FqAudioChapter>,
        meta: FqAudioMeta?,
        expectedAudioBookId: String? = null,
        expectedToneId: String? = null,
    ): RemoteUpdateResult = database.withTransaction {
        val book = bookDao.getBook(bookId)
            ?: return@withTransaction RemoteUpdateResult(bookId, "", 0, null, null, checked = false)
        if (book.sourceType != "FQNOVEL" || book.remoteAudioBookId.isNullOrBlank()) {
            return@withTransaction RemoteUpdateResult(bookId, book.title, 0, null, null, checked = false)
        }
        if ((expectedAudioBookId != null && expectedAudioBookId != book.remoteAudioBookId) ||
            (expectedToneId != null && expectedToneId != (book.remoteToneId ?: "0"))) {
            return@withTransaction RemoteUpdateResult(bookId, book.title, 0, null, null, checked = false)
        }
        val now = System.currentTimeMillis()
        val toneId = book.remoteToneId?.takeIf { it.isNotBlank() } ?: "0"
        val known = chapterDao.remoteItemIds(bookId).toHashSet()
        var nextIndex = chapterDao.maxIndex(bookId) + 1
        val fresh = chapters.distinctBy { it.itemId }.filter { it.itemId !in known }
        if (fresh.isNotEmpty()) {
            chapterDao.insertAll(
                fresh.map { chapter ->
                    chapterEntityFor(bookId, book.remoteAudioBookId, toneId, chapter)
                        .copy(index = nextIndex++)
                },
            )
        }
        bookDao.updateRemoteFacts(
            bookId = bookId,
            score = meta?.score ?: book.remoteScore,
            listenCount = meta?.listenCount ?: book.remoteListenCount,
            finished = meta?.finished ?: book.remoteFinished,
            lastChapterTitle = meta?.lastChapterTitle ?: book.remoteLastChapterTitle,
            checkedAt = now,
        )
        if (fresh.isNotEmpty()) {
            bookDao.addNewChapterCount(bookId, fresh.size)
            invalidateOffsetIndex(bookId)
        }
        // Refresh even without new chapters, repairing totals saved by older versions.
        meta?.totalDurationMs?.takeIf { it > 0L }?.let { upstreamTotal ->
            bookDao.updateTotalDuration(
                bookId,
                remoteTotalDuration(
                    upstreamTotal,
                    chapterDao.totalDuration(bookId),
                    chapterDao.hasUnknownDurations(bookId),
                ),
            )
        }
        RemoteUpdateResult(
            bookId = bookId,
            bookTitle = book.title,
            addedCount = fresh.size,
            lastChapterTitle = meta?.lastChapterTitle,
            finished = meta?.finished,
        )
    }

    /** All online books, for the periodic update sweep. */
    suspend fun getRemoteBooks(): List<Book> = bookDao.getRemoteBooks().map { it.toModel() }

    /** Clear the "n 章未读" badge once the user has seen the chapter list. */
    suspend fun clearNewChapterBadge(bookId: Long) {
        bookDao.setNewChapterCount(bookId, 0)
    }

    /**
     * Switch the synthesized voice of a TTS book in place. Chapter item ids come from the
     * novel's catalogue and do not depend on the voice, so progress and bookmarks survive;
     * only the cached audio has to be fetched again.
     */
    suspend fun switchTtsTone(bookId: Long, toneId: String): Boolean = database.withTransaction {
        val book = bookDao.getBook(bookId) ?: return@withTransaction false
        val currentTone = book.remoteToneId?.takeIf { it.isNotBlank() } ?: "0"
        if (book.sourceType != "FQNOVEL" || currentTone == "0" || toneId == "0" || toneId == currentTone) {
            return@withTransaction false
        }
        val audioBookId = book.remoteAudioBookId ?: return@withTransaction false
        val targetRootUri = "fqnovel://$audioBookId/tts/$toneId"
        val existingTargetId = bookDao.findIdByRootUri(targetRootUri)
        if (existingTargetId != null && existingTargetId != bookId) {
            throw IllegalStateException("书架中已存在该音色的同一本书，请直接前往书架打开")
        }
        bookDao.updateBook(
            book.copy(
                remoteToneId = toneId,
                rootUri = targetRootUri,
                totalDurationMs = 0L,
            ),
        )
        // The old voice's audio is a different recording; reset cache flags, durations,
        // stream URIs, and stable keys in a single SQL statement.
        chapterDao.switchFqTtsToneForBook(bookId, audioBookId, toneId)
        invalidateOffsetIndex(bookId)
        true
    }

    suspend fun recordRemoteChapterDuration(bookId: Long, chapterId: Long, durationMs: Long, toneId: String? = null) {
        if (durationMs <= 0L) return
        val updated = database.withTransaction {
            val book = bookDao.getBook(bookId) ?: return@withTransaction false
            // Embedded-chapter (m4b) durations are already the clip-window length;
            // overwriting them with the whole-file duration would corrupt progress.
            if (book.sourceType != "FQNOVEL" && book.sourceType != XimalayaEndpoints.SOURCE_TYPE) {
                return@withTransaction false
            }
            if (book.sourceType == "FQNOVEL" && toneId != null && (book.remoteToneId ?: "0") != toneId) {
                return@withTransaction false
            }
            if (chapterDao.setDurationIfUnknown(bookId, chapterId, durationMs) > 0) {
                bookDao.updateTotalDuration(
                    bookId,
                    remoteTotalDuration(
                        book.totalDurationMs,
                        chapterDao.totalDuration(bookId),
                        chapterDao.hasUnknownDurations(bookId),
                    ),
                )
                true
            } else {
                false
            }
        }
        if (updated) {
            invalidateOffsetIndex(bookId)
        }
    }

    suspend fun importFolder(
        treeUri: Uri,
        onProgress: (ScanProgress) -> Unit = {},
    ): Book {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        var permissionTaken = false
        val alreadyHeld = isUriPermissionHeld(treeUri)
        try {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            permissionTaken = true
        } catch (_: SecurityException) {
            if (!alreadyHeld) throw PersistablePermissionException()
        }
        if (!alreadyHeld && !isUriPermissionHeld(treeUri)) {
            if (permissionTaken && bookDao.countByRootUri(treeUri.toString()) == 0) {
                releaseUriPermission(treeUri)
            }
            throw PersistablePermissionException()
        }

        val root = treeUri.toString()
        bookDao.findIdByRootUri(root)?.let { existingId ->
            val existingBook = bookDao.getBook(existingId)!!
            if (existingBook.needsReauth) {
                bookDao.setNeedsReauth(existingId, false)
                return existingBook.copy(needsReauth = false).toModel()
            }
            return existingBook.toModel()
        }

        return try {
            val scanned = folderScanner.scanTree(treeUri, onProgress)
            database.withTransaction {
                val now = System.currentTimeMillis()
                val bookId = bookDao.insertBook(
                    BookEntity(
                        title = scanned.title,
                        author = null,
                        coverPath = scanned.coverPath,
                        rootUri = scanned.rootUri,
                        totalDurationMs = scanned.totalDurationMs,
                        lastPlayedAt = 0L,
                        currentChapterId = null,
                        currentPositionMs = 0L,
                        listenedDurationMs = 0L,
                        needsReauth = false,
                        playbackSpeed = null,
                        autoPlayNext = true,
                        lastScannedAt = now,
                    ),
                )
                val chapters = scanned.chapters.map { ch ->
                    ChapterEntity(
                        bookId = bookId,
                        title = ch.title,
                        uri = ch.uri,
                        index = ch.index,
                        durationMs = ch.durationMs,
                        fileName = ch.fileName,
                        relativePath = ch.relativePath,
                        fileSize = ch.fileSize,
                        documentId = ch.documentId,
                        mimeType = ch.mimeType,
                        stableKey = ch.stableKey,
                        clipStartMs = ch.clipStartMs,
                        clipEndMs = ch.clipEndMs,
                    )
                }
                val ids = chapterDao.insertAll(chapters)
                if (ids.isNotEmpty()) {
                    bookDao.updateProgress(
                        bookId = bookId,
                        chapterId = ids.first(),
                        positionMs = 0L,
                        listenedDurationMs = 0L,
                        playedAt = 0L,
                    )
                }
                invalidateOffsetIndex(bookId)
                bookDao.getBook(bookId)!!.toModel()
            }
        } catch (e: Exception) {
            withContext(NonCancellable) {
                val count = bookDao.countByRootUri(root)
                if (
                    SafPermissionPolicy.shouldReleaseAfterFailedTake(
                        rootUri = root,
                        permissionWasNewlyTaken = permissionTaken && !alreadyHeld,
                        booksUsingRoot = count,
                    )
                ) {
                    releaseUriPermission(treeUri)
                }
            }
            throw e
        }
    }

    suspend fun importFiles(
        uris: List<Uri>,
        onProgress: (ScanProgress) -> Unit = {},
    ): Book {
        require(uris.isNotEmpty()) { "请选择至少一个音频文件" }
        val distinctUris = uris.distinct()
        val newlyTaken = mutableListOf<Uri>()
        try {
            distinctUris.forEach { uri ->
                val held = isUriPermissionHeld(uri)
                var taken = false
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                    taken = true
                } catch (_: SecurityException) {
                    if (!held) throw PersistablePermissionException()
                }
                if (!held && !isUriPermissionHeld(uri)) {
                    if (taken && chapterDao.countByUriExcludingBook(uri.toString(), -1L) == 0) {
                        releaseUriPermission(uri)
                    }
                    throw PersistablePermissionException()
                }
                if (!held) newlyTaken += uri
            }
            val scanned = folderScanner.scanFiles(distinctUris, onProgress)
            val usedUris = scanned.chapters.mapTo(HashSet()) { it.uri }
            bookDao.findIdByRootUri(scanned.rootUri)?.let { existingId ->
                val existingBook = bookDao.getBook(existingId)!!
                val existingChapterUris = chapterDao.getChapters(existingId).mapTo(HashSet()) { it.uri }
                newlyTaken
                    .filter {
                        it.toString() !in existingChapterUris &&
                            chapterDao.countByUriExcludingBook(it.toString(), existingId) == 0
                    }
                    .forEach { releaseUriPermission(it) }
                if (existingBook.needsReauth) {
                    bookDao.setNeedsReauth(existingId, false)
                    return existingBook.copy(needsReauth = false).toModel()
                }
                return existingBook.toModel()
            }
            newlyTaken
                .filter {
                    it.toString() !in usedUris &&
                        chapterDao.countByUriExcludingBook(it.toString(), -1L) == 0
                }
                .forEach { releaseUriPermission(it) }
            return insertScannedBook(scanned)
        } catch (error: Exception) {
            withContext(NonCancellable) {
                newlyTaken
                    .filter { chapterDao.countByUriExcludingBook(it.toString(), -1L) == 0 }
                    .forEach { releaseUriPermission(it) }
            }
            throw error
        }
    }

    private suspend fun insertScannedBook(scanned: com.tingxia.app.data.importer.ScannedBook): Book =
        database.withTransaction {
            val now = System.currentTimeMillis()
            val bookId = bookDao.insertBook(
                BookEntity(
                    title = scanned.title,
                    author = null,
                    coverPath = scanned.coverPath,
                    rootUri = scanned.rootUri,
                    totalDurationMs = scanned.totalDurationMs,
                    lastPlayedAt = 0L,
                    currentChapterId = null,
                    currentPositionMs = 0L,
                    listenedDurationMs = 0L,
                    needsReauth = false,
                    playbackSpeed = null,
                    autoPlayNext = true,
                    lastScannedAt = now,
                ),
            )
            val ids = chapterDao.insertAll(
                scanned.chapters.map { ch ->
                    ChapterEntity(
                        bookId = bookId,
                        title = ch.title,
                        uri = ch.uri,
                        index = ch.index,
                        durationMs = ch.durationMs,
                        fileName = ch.fileName,
                        relativePath = ch.relativePath,
                        fileSize = ch.fileSize,
                        documentId = ch.documentId,
                        mimeType = ch.mimeType,
                        stableKey = ch.stableKey,
                        clipStartMs = ch.clipStartMs,
                        clipEndMs = ch.clipEndMs,
                    )
                },
            )
            if (ids.isNotEmpty()) {
                bookDao.updateProgress(bookId, ids.first(), 0L, 0L, 0L)
            }
            invalidateOffsetIndex(bookId)
            bookDao.getBook(bookId)!!.toModel()
        }

    suspend fun previewRescan(
        bookId: Long,
        onProgress: (ScanProgress) -> Unit = {},
    ): RescanPreview {
        val book = bookDao.getBook(bookId) ?: error("书籍不存在")
        require(book.sourceType == "LOCAL") { "在线书籍不支持本地目录重扫" }
        require(!book.rootUri.startsWith("multi://")) { "多文件导入的书籍不支持目录重扫" }
        if (!canAccessUri(Uri.parse(book.rootUri))) {
            bookDao.setNeedsReauth(bookId, true)
            error("目录权限失效，请重新授权")
        }
        val existing = chapterDao.getChapters(bookId).map { it.toModel() }
        val scanned = folderScanner.scanTree(Uri.parse(book.rootUri), onProgress)
        if (scanned.rootUri != book.rootUri) {
            error("扫描结果目录与书籍目录不一致，请使用重新授权")
        }
        val plan = RescanPlanner.plan(bookId, existing, scanned.chapters)
        val removedIds = plan.removed.map { it.id }
        val affected = countBookmarksForChaptersChunked(removedIds)
        return RescanPreview(
            bookId = bookId,
            plan = plan,
            affectedBookmarkCount = affected,
            baseChapterFingerprint = chapterFingerprint(existing),
            scannedCoverPath = scanned.coverPath,
        )
    }

    suspend fun applyRescan(
        bookId: Long,
        plan: RescanPlanner.Plan,
        acceptedWeak: Map<Long, ScannedChapter> = emptyMap(),
        acceptedAmbiguous: Map<String, Long> = emptyMap(),
        rejectedWeak: Set<Long> = emptySet(),
        rejectedAmbiguous: Set<String> = emptySet(),
        expectedBaseFingerprint: String? = null,
        scannedCoverPath: String? = null,
    ): RescanApplyResult {
        require(plan.bookId == bookId) { "扫描计划与书籍不匹配" }
        require(
            plan.finalChaptersPreview.distinctBy(::scannedIdentity).size ==
                plan.finalChaptersPreview.size,
        ) { "扫描结果包含重复章节" }
        val (result, previousCoverPath) = applyRescanInternal(
            bookId = bookId,
            plan = plan,
            acceptedWeak = acceptedWeak,
            acceptedAmbiguous = acceptedAmbiguous,
            rejectedWeak = rejectedWeak,
            rejectedAmbiguous = rejectedAmbiguous,
            expectedBaseFingerprint = expectedBaseFingerprint,
            buildReplacementBook = { existingBook ->
                scannedCoverPath
                    ?.takeUnless { isManualCover(existingBook.coverPath) }
                    ?.takeIf { it != existingBook.coverPath }
                    ?.let { existingBook.copy(coverPath = it) }
            },
        )
        if (result.book.coverPath != previousCoverPath) {
            deleteLocalCoverIfOwned(previousCoverPath)
        }
        return result
    }

    private suspend fun applyRescanInternal(
        bookId: Long,
        plan: RescanPlanner.Plan,
        acceptedWeak: Map<Long, ScannedChapter>,
        acceptedAmbiguous: Map<String, Long>,
        rejectedWeak: Set<Long>,
        rejectedAmbiguous: Set<String>,
        expectedBaseFingerprint: String? = null,
        buildReplacementBook: ((BookEntity) -> BookEntity?)? = null,
    ): Pair<RescanApplyResult, String?> {
        return database.withTransaction {
            val book = bookDao.getBook(bookId) ?: error("书籍不存在")
            val previousCoverPath = book.coverPath
            val oldEntities = chapterDao.getChapters(bookId)
            val existing = oldEntities.map { it.toModel() }
            if (expectedBaseFingerprint != null && chapterFingerprint(existing) != expectedBaseFingerprint) {
                throw StaleRescanPreviewException()
            }
            val hasDecisions = acceptedWeak.isNotEmpty() || acceptedAmbiguous.isNotEmpty() ||
                rejectedWeak.isNotEmpty() || rejectedAmbiguous.isNotEmpty()
            val finalPlan = if (!hasDecisions && expectedBaseFingerprint != null) {
                plan
            } else {
                RescanPlanner.plan(
                    bookId = bookId,
                    existing = existing,
                    scanned = plan.finalChaptersPreview,
                    acceptedWeak = acceptedWeak,
                    acceptedAmbiguous = acceptedAmbiguous,
                    rejectedWeak = rejectedWeak,
                    rejectedAmbiguous = rejectedAmbiguous,
                )
            }
            if (finalPlan.weakMatches.isNotEmpty() || finalPlan.ambiguous.isNotEmpty()) {
                error("仍有未确认的弱匹配或歧义章节")
            }

            val strong = finalPlan.autoMatches
            val removedIds = finalPlan.removed.map { it.id }.toSet()
            val added = finalPlan.added
            val scannedOrder = finalPlan.finalChaptersPreview

            buildReplacementBook?.invoke(book)?.let { bookDao.updateBook(it) }
            val oldById = oldEntities.associateBy { it.id }

            // 1) Delete removed rows in chunks to stay below SQLite's 999 bind parameter limit.
            if (removedIds.isNotEmpty()) {
                removedIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    chapterDao.deleteByIds(chunk)
                }
            }

            val finalIndexByOldId = mutableMapOf<Long, Int>()
            val oldIdByScannedKey = strong.entries.associate { (oldId, scanned) ->
                scannedIdentity(scanned) to oldId
            }
            scannedOrder.forEachIndexed { newIndex, sc ->
                val oldId = oldIdByScannedKey[scannedIdentity(sc)]
                if (oldId != null) {
                    finalIndexByOldId[oldId] = newIndex
                }
            }

            // 2) Batch-update matched rows with updated fields and unique temporary negative indices
            //    so final index assignments and new inserts never collide with (bookId, index).
            val minIndexBase = oldEntities.minOfOrNull { it.index }?.coerceAtMost(0) ?: 0
            val tempUpdatedMatched = ArrayList<ChapterEntity>(strong.size)
            val finalUpdatedMatched = ArrayList<ChapterEntity>(strong.size)
            var tempCursor = 0
            strong.forEach { (oldId, sc) ->
                val old = oldById[oldId] ?: return@forEach
                val tempIndex = minIndexBase - 1 - tempCursor++
                val updated = old.copy(
                    title = sc.title,
                    uri = sc.uri,
                    index = tempIndex,
                    durationMs = sc.durationMs,
                    fileName = sc.fileName,
                    relativePath = sc.relativePath,
                    fileSize = sc.fileSize,
                    documentId = sc.documentId,
                    mimeType = sc.mimeType,
                    stableKey = sc.stableKey,
                    clipStartMs = sc.clipStartMs,
                    clipEndMs = sc.clipEndMs,
                )
                tempUpdatedMatched += updated
                val targetIndex = finalIndexByOldId[oldId] ?: sc.index
                finalUpdatedMatched += updated.copy(index = targetIndex)
            }
            if (tempUpdatedMatched.isNotEmpty()) {
                chapterDao.updateAll(tempUpdatedMatched)
            }

            // 3) Batch-insert added chapters directly at their final indices.
            val addedEntities = mutableListOf<ChapterEntity>()
            scannedOrder.forEachIndexed { newIndex, sc ->
                val matchedOld = oldIdByScannedKey[scannedIdentity(sc)]
                if (matchedOld == null) {
                    addedEntities +=
                        ChapterEntity(
                            bookId = bookId,
                            title = sc.title,
                            uri = sc.uri,
                            index = newIndex,
                            durationMs = sc.durationMs,
                            fileName = sc.fileName,
                            relativePath = sc.relativePath,
                            fileSize = sc.fileSize,
                            documentId = sc.documentId,
                            mimeType = sc.mimeType,
                            stableKey = sc.stableKey,
                            clipStartMs = sc.clipStartMs,
                            clipEndMs = sc.clipEndMs,
                        )
                }
            }
            if (addedEntities.isNotEmpty()) {
                chapterDao.insertAll(addedEntities)
            }

            // 4) Batch-write final indices for matched chapters.
            if (finalUpdatedMatched.isNotEmpty()) {
                chapterDao.updateAll(finalUpdatedMatched)
            }

            // Build final chapter models
            val finalEntities = chapterDao.getChapters(bookId).sortedBy { it.index }
            val finalModels = finalEntities.map { it.toModel() }

            // Resolve current chapter
            val oldCurrent = book.currentChapterId
            val currentStill = oldCurrent != null && oldCurrent in strong
            val newCurrentId: Long?
            val newPos: Long
            if (currentStill) {
                newCurrentId = oldCurrent
                val newDur = finalModels.firstOrNull { it.id == oldCurrent }?.durationMs ?: 0L
                newPos = if (newDur > 0L) book.currentPositionMs.coerceIn(0L, newDur) else book.currentPositionMs
            } else {
                val replacement = RescanPlanner.chooseReplacementChapterId(
                    oldChapters = existing,
                    removedIds = removedIds,
                    currentChapterId = oldCurrent,
                    survivingOldIdToNewIndex = finalIndexByOldId,
                    addedInOrder = added,
                    newChapterIdsInFinalOrder = finalModels.map { it.id },
                )
                newCurrentId = replacement
                newPos = 0L
            }

            val listened = ProgressCalculatorSafe.listened(finalModels, newCurrentId, newPos)
            val now = System.currentTimeMillis()
            bookDao.updateAfterRescan(
                bookId = bookId,
                totalDurationMs = finalModels.sumOf { it.durationMs },
                lastScannedAt = now,
                currentChapterId = newCurrentId,
                currentPositionMs = newPos,
                listenedDurationMs = listened,
            )

            val updated = bookDao.getBook(bookId)!!.toModel()
            RescanApplyResult(
                book = updated,
                chapters = finalModels,
                currentChapterId = newCurrentId,
                currentPositionMs = newPos,
                removedChapterIds = removedIds,
            ) to previousCoverPath
        }.also { invalidateOffsetIndex(bookId) }
    }

    suspend fun reauthBook(
        bookId: Long,
        treeUri: Uri,
        onProgress: (ScanProgress) -> Unit = {},
        acceptedWeak: Map<Long, ScannedChapter> = emptyMap(),
        acceptedAmbiguous: Map<String, Long> = emptyMap(),
        rejectedWeak: Set<Long> = emptySet(),
        rejectedAmbiguous: Set<String> = emptySet(),
        expectedBaseFingerprint: String? = null,
    ): Book {
        val existing = bookDao.getBook(bookId) ?: error("书籍不存在")
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        var permissionTaken = false
        val alreadyHeld = isUriPermissionHeld(treeUri)
        try {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            permissionTaken = true
        } catch (_: SecurityException) {
            if (!alreadyHeld) throw PersistablePermissionException()
        }
        if (!alreadyHeld && !isUriPermissionHeld(treeUri)) {
            if (permissionTaken && bookDao.countByRootUri(treeUri.toString()) == 0) {
                releaseUriPermission(treeUri)
            }
            throw PersistablePermissionException()
        }

        val oldRoot = existing.rootUri
        val newRoot = treeUri.toString()
        val oldChapters = chapterDao.getChapters(bookId).map { it.toModel() }
        if (expectedBaseFingerprint != null && chapterFingerprint(oldChapters) != expectedBaseFingerprint) {
            val count = bookDao.countByRootUri(newRoot)
            if (permissionTaken && !alreadyHeld && count == 0) releaseUriPermission(treeUri)
            throw StaleRescanPreviewException()
        }

        return try {
            val scanned = folderScanner.scanTree(treeUri, onProgress)
            val acceptable = SafPermissionPolicy.isAcceptableReauthTree(
                oldRootUri = oldRoot,
                newRootUri = scanned.rootUri,
                oldFileNames = oldChapters.map { it.fileName },
                newFileNames = scanned.chapters.map { it.fileName },
            )
            if (!acceptable) {
                error("所选目录与原书籍章节不匹配，请选择正确的书目文件夹")
            }

            val plan = RescanPlanner.plan(bookId, oldChapters, scanned.chapters)
            if (plan.hasUserDecisions &&
                acceptedWeak.isEmpty() && acceptedAmbiguous.isEmpty() &&
                rejectedWeak.isEmpty() && rejectedAmbiguous.isEmpty()
            ) {
                val removedIds = plan.removed.map { it.id }
                val affected = countBookmarksForChaptersChunked(removedIds)
                throw ReauthDecisionRequiredException(
                    RescanPreview(
                        bookId = bookId,
                        plan = plan,
                        affectedBookmarkCount = affected,
                        baseChapterFingerprint = chapterFingerprint(oldChapters),
                        scannedCoverPath = scanned.coverPath,
                    ),
                )
            }
            val effectiveFingerprint = expectedBaseFingerprint ?: chapterFingerprint(oldChapters)
            val (result, previousCoverPath) = applyRescanInternal(
                bookId = bookId,
                plan = plan,
                acceptedWeak = acceptedWeak,
                acceptedAmbiguous = acceptedAmbiguous,
                rejectedWeak = rejectedWeak,
                rejectedAmbiguous = rejectedAmbiguous,
                expectedBaseFingerprint = effectiveFingerprint,
                buildReplacementBook = { currentBook ->
                    val replacementCover = if (isManualCover(currentBook.coverPath)) {
                        currentBook.coverPath
                    } else {
                        scanned.coverPath ?: currentBook.coverPath?.takeUnless {
                            oldRoot != scanned.rootUri && it.startsWith("content:")
                        }
                    }
                    currentBook.copy(
                        rootUri = scanned.rootUri,
                        needsReauth = false,
                        coverPath = replacementCover,
                    )
                },
            )
            if (oldRoot != scanned.rootUri) {
                maybeReleaseRootUri(oldRoot, excludeBookId = bookId)
            }
            if (result.book.coverPath != previousCoverPath) deleteLocalCoverIfOwned(previousCoverPath)
            result.book
        } catch (e: Exception) {
            withContext(NonCancellable) {
                val count = bookDao.countByRootUri(newRoot)
                if (
                    SafPermissionPolicy.shouldReleaseAfterFailedTake(
                        rootUri = newRoot,
                        permissionWasNewlyTaken = permissionTaken && !alreadyHeld,
                        booksUsingRoot = count,
                    )
                ) {
                    releaseUriPermission(treeUri)
                }
            }
            throw e
        }
    }

    suspend fun removeBook(bookId: Long) {
        val book = bookDao.getBook(bookId) ?: return
        val root = book.rootUri
        val coverPath = book.coverPath
        val backupCoverPath = OnlineMetaSyncPolicy.decode(book.metaSyncBackup)?.coverPath
        val fileUris = if (root.startsWith("multi://")) {
            chapterDao.getChapters(bookId).map { it.uri }.distinct()
        } else {
            emptyList()
        }
        bookDao.deleteBook(bookId)
        listenSessionDao.deleteForBook(bookId)
        invalidateOffsetIndex(bookId)
        if (book.sourceType == "LOCAL" && !root.startsWith("multi://") && bookDao.countByRootUri(root) == 0) {
            releaseUriPermission(Uri.parse(root))
        }
        fileUris.forEach { uri ->
            if (chapterDao.countByUriExcludingBook(uri, bookId) == 0) {
                releaseUriPermission(Uri.parse(uri))
            }
        }
        deleteLocalCoverIfOwned(coverPath)
        if (backupCoverPath != coverPath) {
            deleteLocalCoverIfOwned(backupCoverPath)
        }
    }

    suspend fun saveProgress(bookId: Long, chapterId: Long, positionMs: Long) {
        val pos = positionMs.coerceAtLeast(0L)
        val index = offsetIndexCache[bookId] ?: rebuildOffsetIndex(bookId)
        val listened = index.linearPositionMs(chapterId, pos)
        val updated = bookDao.updateProgress(
            bookId = bookId,
            chapterId = chapterId,
            positionMs = pos,
            listenedDurationMs = listened,
        )
        if (updated == 0) {
            // A rescan/removal may have invalidated an item that was already queued
            // by PlaybackService. Never resurrect a deleted/cross-book chapter.
            invalidateOffsetIndex(bookId)
        } else if (pos > 0L) {
            chapterDao.markInProgress(chapterId)
        }
    }

    suspend fun setChapterCompleted(chapterId: Long, completed: Boolean) {
        chapterDao.setCompleted(chapterId, completed)
    }

    suspend fun setAllChaptersCompleted(bookId: Long, completed: Boolean) {
        chapterDao.setAllCompleted(bookId, completed)
    }

    /** Batch completion toggle for a multi-select action. */
    suspend fun setChaptersCompleted(chapterIds: Collection<Long>, completed: Boolean) {
        if (chapterIds.isEmpty()) return
        val completedAt = System.currentTimeMillis()
        val chunks = chapterIds.distinct().chunked(SQLITE_BIND_CHUNK_SIZE)
        if (chunks.size == 1) {
            chapterDao.setCompletedForIds(chunks.first(), completed, completedAt)
        } else {
            database.withTransaction {
                chunks.forEach { chunk ->
                    chapterDao.setCompletedForIds(chunk, completed, completedAt)
                }
            }
        }
    }

    suspend fun updateBookMetadata(bookId: Long, title: String, author: String?) {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "书名不能为空" }
        bookDao.updateMetadata(bookId, cleanTitle, author?.trim()?.takeIf { it.isNotEmpty() })
    }

    /**
     * Write online catalogue metadata onto a local book. Blurb, category and word count are
     * always taken from [remote]; the author only when the remote one is non-blank. The cover is
     * replaced when [overwriteCover] is set — the previous cover file is kept on disk so
     * [clearOnlineMeta] can put it back.
     *
     * [chapterTitleUpdates] (chapter id → title) comes from
     * [com.tingxia.app.data.policy.ChapterTitleAligner]; alignment decisions belong to the caller,
     * which can pair by chapter number or by a manual drift. Chapters absent from the map keep
     * their titles, and the original scanned titles always survive in `chapters.title`, so a bad
     * match is never destructive.
     */
    suspend fun applyOnlineMeta(
        bookId: Long,
        remote: FqSearchBook,
        chapterTitleUpdates: Map<Long, String> = emptyMap(),
        overwriteCover: Boolean = true,
    ): OnlineMetaSyncOutcome = database.withTransaction {
        val book = bookDao.getBook(bookId) ?: error("书籍不存在")
        require(book.sourceType == "LOCAL") { "在线书籍无需同步在线信息" }
        val chapters = chapterDao.getChapters(bookId).sortedBy { it.index }
        val known = chapters.mapTo(mutableSetOf()) { it.id }
        val titleUpdates = chapterTitleUpdates.filterKeys { it in known }
        val newCover = remote.coverUrl?.takeIf { overwriteCover && it.isNotBlank() }
        val backup = OnlineMetaSyncPolicy.mergeBackup(
            existing = OnlineMetaSyncPolicy.decode(book.metaSyncBackup),
            currentAuthor = book.author,
            currentCoverPath = book.coverPath,
            currentDescription = book.description,
            currentCategory = book.category,
            currentWordCount = book.wordCount,
            chaptersAboutToChange = chapters
                .filter { it.id in titleUpdates }
                .associate { it.id to it.customTitle },
        )
        bookDao.updateBook(
            book.copy(
                author = remote.author?.trim()?.takeIf { it.isNotEmpty() } ?: book.author,
                coverPath = newCover ?: book.coverPath,
                description = remote.description?.trim()?.takeIf { it.isNotEmpty() },
                category = remote.category?.trim()?.takeIf { it.isNotEmpty() },
                wordCount = remote.wordCount.coerceAtLeast(0L),
                metaSyncSourceId = remote.bookId,
                metaSyncedAt = System.currentTimeMillis(),
                metaSyncBackup = OnlineMetaSyncPolicy.encode(backup),
            ),
        )
        titleUpdates.forEach { (chapterId, title) ->
            chapterDao.updateCustomTitle(chapterId, title)
        }
        OnlineMetaSyncOutcome(
            chapterTitlesApplied = titleUpdates.size,
            coverReplaced = newCover != null && newCover != book.coverPath,
        )
    }

    /** Undo [applyOnlineMeta], restoring the pre-sync author, cover, blurb and chapter titles. */
    suspend fun clearOnlineMeta(bookId: Long) {
        val orphanedBackupCover = database.withTransaction {
            val book = bookDao.getBook(bookId) ?: return@withTransaction null
            val backup = OnlineMetaSyncPolicy.decode(book.metaSyncBackup)
            // Only take the cover back if the synced online artwork is still in place; a cover the
            // user picked after the sync stays.
            val coverStillFromSync = book.coverPath == null || book.coverPath.startsWith("http")
            bookDao.updateBook(
                book.copy(
                    author = backup?.author,
                    coverPath = if (coverStillFromSync) backup?.coverPath else book.coverPath,
                    description = backup?.description,
                    category = backup?.category,
                    wordCount = backup?.wordCount ?: 0L,
                    metaSyncSourceId = null,
                    metaSyncedAt = 0L,
                    metaSyncBackup = null,
                ),
            )
            backup?.chapterCustomTitles?.forEach { (chapterId, title) ->
                chapterDao.updateCustomTitle(chapterId, title)
            }
            if (!coverStillFromSync && backup?.coverPath != book.coverPath) backup?.coverPath else null
        }
        if (orphanedBackupCover != null) {
            deleteLocalCoverIfOwned(orphanedBackupCover)
        }
    }

    suspend fun updateBookCover(bookId: Long, source: Uri?) {
        val book = bookDao.getBook(bookId) ?: return
        val oldCover = book.coverPath
        val newCover = if (source == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                val coversDir = context.filesDir.resolve("covers").apply { mkdirs() }
                val target = coversDir.resolve("manual_cover_${bookId}_${System.currentTimeMillis()}.img")
                try {
                    context.contentResolver.openInputStream(source)?.use { input ->
                        FileOutputStream(target).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var total = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= MAX_MANUAL_COVER_BYTES) { "封面图片不能超过 15 MB" }
                                output.write(buffer, 0, count)
                            }
                            require(total > 0L) { "无法读取封面图片" }
                        }
                    } ?: error("无法读取封面图片")
                    target.absolutePath
                } catch (error: Exception) {
                    target.delete()
                    throw error
                }
            }
        }
        bookDao.updateCover(bookId, newCover)
        if (oldCover != newCover) deleteLocalCoverIfOwned(oldCover)
    }

    suspend fun updateChapterTitle(chapterId: Long, title: String?) {
        chapterDao.updateCustomTitle(chapterId, title?.trim()?.takeIf { it.isNotEmpty() })
    }

    suspend fun setBookPlaybackSpeed(bookId: Long, speed: Float?) {
        bookDao.updatePlaybackSpeed(bookId, speed)
    }

    suspend fun setAutoPlayNext(bookId: Long, autoPlayNext: Boolean) {
        bookDao.updateAutoPlayNext(bookId, autoPlayNext)
    }

    suspend fun setSkipOffsets(bookId: Long, skipIntroMs: Long, skipOutroMs: Long) {
        require(skipIntroMs in 0L..MAX_SKIP_OFFSET_MS) { "片头跳过时间必须在 0 到 300 秒之间" }
        require(skipOutroMs in 0L..MAX_SKIP_OFFSET_MS) { "片尾跳过时间必须在 0 到 300 秒之间" }
        bookDao.updateSkipOffsets(bookId, skipIntroMs, skipOutroMs)
    }

    suspend fun markNeedsReauth(bookId: Long, needs: Boolean) {
        val book = bookDao.getBook(bookId) ?: return
        if (book.sourceType == "LOCAL") bookDao.setNeedsReauth(bookId, needs)
    }

    suspend fun checkBookAccess(bookId: Long): Boolean = withContext(Dispatchers.IO) {
        val book = bookDao.getBook(bookId) ?: return@withContext false
        if (book.sourceType != "LOCAL") {
            if (book.needsReauth) bookDao.setNeedsReauth(bookId, false)
            return@withContext true
        }
        val ok = if (book.rootUri.startsWith("multi://")) {
            chapterDao.getChapters(bookId).all { canAccessUri(Uri.parse(it.uri)) }
        } else {
            canAccessUri(Uri.parse(book.rootUri))
        }
        if (!ok && !book.needsReauth) {
            bookDao.setNeedsReauth(bookId, true)
        } else if (ok && book.needsReauth) {
            bookDao.setNeedsReauth(bookId, false)
        }
        ok
    }

    fun canAccessUri(uri: Uri): Boolean {
        return try {
            val treeId = try {
                DocumentsContract.getTreeDocumentId(uri)
            } catch (_: Exception) {
                null
            }
            val queryUri = if (treeId != null) {
                DocumentsContract.buildDocumentUriUsingTree(uri, treeId)
            } else {
                uri
            }
            context.contentResolver.query(
                queryUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
            )?.use { cursor -> cursor.moveToFirst() } ?: false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun rebuildOffsetIndex(bookId: Long): ChapterOffsetIndex {
        val chapters = chapterDao.getChapters(bookId).map { it.toModel() }
        val index = ChapterOffsetIndex(chapters)
        offsetIndexCache[bookId] = index
        return index
    }

    fun invalidateAllOffsetIndices() { offsetIndexCache.clear() }

    private fun invalidateOffsetIndex(bookId: Long) {
        offsetIndexCache.remove(bookId)
    }

    private fun chapterFingerprint(chapters: List<Chapter>): String {
        val payload = chapters.sortedBy { it.id }.joinToString("\n") {
            "${it.id}|${it.uri}|${it.relativePath}|${it.fileSize}|${it.durationMs}|${it.stableKey.orEmpty()}|${it.clipStartMs ?: -1L}|${it.clipEndMs ?: -1L}"
        }
        return java.security.MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private fun scannedIdentity(chapter: ScannedChapter): String =
        ChapterIdentity.scannedKey(chapter)

    private fun isUriPermissionHeld(uri: Uri): Boolean {
        val target = uri.toString()
        return context.contentResolver.persistedUriPermissions.any {
            it.uri.toString() == target && it.isReadPermission
        }
    }

    private fun releaseUriPermission(uri: Uri) {
        try {
            context.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: Exception) {
        }
    }

    private suspend fun maybeReleaseRootUri(rootUri: String, excludeBookId: Long) {
        val remaining = bookDao.countByRootUriExcluding(rootUri, excludeBookId)
        if (remaining == 0) {
            releaseUriPermission(Uri.parse(rootUri))
        }
    }

    private suspend fun deleteLocalCoverIfOwned(coverPath: String?) {
        if (coverPath.isNullOrBlank()) return
        if (coverPath.startsWith("content:") || coverPath.startsWith("http")) return
        // Restored covers are deduplicated, so several books can own the same file.
        if (bookDao.countByCoverPath(coverPath) > 0) return
        try {
            val coversDir = context.filesDir.resolve("covers").canonicalFile
            val file = java.io.File(coverPath).canonicalFile
            if (file.toPath().startsWith(coversDir.toPath()) && file.isFile) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun isManualCover(coverPath: String?): Boolean =
        coverPath?.let { java.io.File(it).name.startsWith("manual_cover_") } == true

    private suspend fun countBookmarksForChaptersChunked(chapterIds: Collection<Long>): Int {
        if (chapterIds.isEmpty()) return 0
        return chapterIds.distinct().chunked(SQLITE_BIND_CHUNK_SIZE).sumOf { chunk ->
            bookmarkDao.countForChapters(chunk)
        }
    }

    private companion object {
        const val MAX_MANUAL_COVER_BYTES = 15L * 1024L * 1024L
        const val MAX_SKIP_OFFSET_MS = 300_000L
        const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}

/** Local helper to avoid circular imports in transaction. */
private object ProgressCalculatorSafe {
    fun listened(chapters: List<Chapter>, currentChapterId: Long?, positionMs: Long): Long {
        return com.tingxia.app.data.model.ProgressCalculator.linearPositionMs(
            chapters, currentChapterId, positionMs,
        )
    }
}

/** Episode positions are one-based. Preserve the relative order of untouched pages. */
internal fun mergeEpisodeOrder(rows: List<ChapterEntity>, positions: Map<String, Int>): List<ChapterEntity> {
    val (located, others) = rows.partition { positions.containsKey(it.remoteItemId) }
    val pending = ArrayDeque(others)
    return buildList {
        for (row in located.sortedBy { positions[it.remoteItemId] }) {
            val index = positions.getValue(requireNotNull(row.remoteItemId)) - 1
            while (size < index && pending.isNotEmpty()) add(pending.removeFirst())
            add(row)
        }
        addAll(pending)
    }
}
