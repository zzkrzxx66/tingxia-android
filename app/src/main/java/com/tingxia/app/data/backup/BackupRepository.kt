package com.tingxia.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.room.withTransaction
import com.tingxia.app.data.db.BookDao
import com.tingxia.app.data.db.BookEntity
import com.tingxia.app.data.db.BookmarkDao
import com.tingxia.app.data.db.BookmarkEntity
import com.tingxia.app.data.db.ChapterDao
import com.tingxia.app.data.db.ChapterEntity
import com.tingxia.app.data.db.ListenSessionDao
import com.tingxia.app.data.db.ListenSessionEntity
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.data.model.toModel
import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.music.data.MusicLibraryRepository
import com.tingxia.app.music.data.MusicPlaylistEntity
import com.tingxia.app.music.data.MusicPlaylistEntry
import com.tingxia.app.music.data.MusicTrackEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@UnstableApi
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: TingXiaDatabase,
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val bookmarkDao: BookmarkDao,
    private val preferences: UserPreferencesRepository,
    private val playerController: com.tingxia.app.player.PlayerController,
    private val bookRepository: com.tingxia.app.data.repo.BookRepository,
    private val coverStore: BackupCoverStore,
    private val downloads: com.tingxia.app.download.DownloadRepository,
    private val cacheManager: com.tingxia.app.player.CacheManager,
    private val musicEnvironment: com.tingxia.app.music.data.MusicEnvironmentBackup,
    private val listenSessionDao: ListenSessionDao,
    private val playlistSync: com.tingxia.app.music.sync.MusicPlaylistSyncRepository,
) {
    private data class ExportSnapshot(
        val books: List<BookEntity>,
        val chaptersByBook: Map<Long, List<ChapterEntity>>,
        val bookmarksByBook: Map<Long, List<BookmarkEntity>>,
        val listeningByBook: Map<Long, List<ListenSessionEntity>>,
        val music: BackupMusic,
    )

    suspend fun exportTo(uri: Uri, includeCovers: Boolean = false) = withContext(Dispatchers.IO) {
        // Keep the DB transaction read-only & fast: batch-load all tables with zero N+1 queries
        // and zero disk/bitmap cover encoding inside the transaction lock.
        val environment = musicEnvironment.export()
        val snapshot = database.withTransaction {
            val books = bookDao.getAll()
            val chaptersByBook = chapterDao.getAll().groupBy { it.bookId }
            val bookmarksByBook = bookmarkDao.getAll().groupBy { it.bookId }
            val listeningByBook = listenSessionDao.getAll().groupBy { it.bookId }
            val music = exportMusic(environment)
            ExportSnapshot(
                books = books,
                chaptersByBook = chaptersByBook,
                bookmarksByBook = bookmarksByBook,
                listeningByBook = listeningByBook,
                music = music,
            )
        }

        // Encode portable covers outside the DB transaction (deduplicating shared cover paths).
        val exportedCovers = if (includeCovers) {
            val cache = HashMap<String, String?>()
            snapshot.books.associate { book ->
                val path = book.coverPath
                book.id to if (path == null) null else cache.getOrPut(path) { coverStore.export(path) }
            }
        } else {
            emptyMap()
        }

        val document = BackupDocument(
            formatVersion = BackupCodec.CURRENT_FORMAT_VERSION,
            exportedAt = System.currentTimeMillis(),
            settings = preferences.snapshot(),
            music = snapshot.music,
            books = snapshot.books.map { book ->
                val chapters = snapshot.chaptersByBook[book.id].orEmpty()
                val chapterById = chapters.associateBy { it.id }
                BackupBook(
                    title = book.title,
                    author = book.author,
                    rootUri = book.rootUri,
                    totalDurationMs = book.totalDurationMs,
                    lastPlayedAt = book.lastPlayedAt,
                    currentChapterKey = book.currentChapterId?.let { chapterById[it]?.let(::chapterKey) },
                    currentPositionMs = book.currentPositionMs,
                    listenedDurationMs = book.listenedDurationMs,
                    createdAt = book.createdAt,
                    playbackSpeed = book.playbackSpeed,
                    autoPlayNext = book.autoPlayNext,
                    lastScannedAt = book.lastScannedAt,
                    skipIntroMs = book.skipIntroMs,
                    skipOutroMs = book.skipOutroMs,
                    sourceType = book.sourceType,
                    remoteBookId = book.remoteBookId,
                    remoteAudioBookId = book.remoteAudioBookId,
                    remoteToneId = book.remoteToneId,
                    description = book.description,
                    category = book.category,
                    wordCount = book.wordCount,
                    metaSyncSourceId = book.metaSyncSourceId,
                    metaSyncedAt = book.metaSyncedAt,
                    metaSyncBackup = BackupCodec.sanitizeMetaSyncBackupForExport(book.metaSyncBackup),
                    remoteScore = book.remoteScore,
                    remoteListenCount = book.remoteListenCount,
                    remoteFinished = book.remoteFinished,
                    remoteLastChapterTitle = book.remoteLastChapterTitle,
                    remoteUpdateCheckedAt = book.remoteUpdateCheckedAt,
                    remoteNewChapterCount = book.remoteNewChapterCount,
                    listening = snapshot.listeningByBook[book.id].orEmpty()
                        .map { BackupListening(it.dayStartMs, it.listenedMs) },
                    coverData = exportedCovers[book.id],
                    coverUri = book.coverPath?.takeIf { it.startsWith("content:") || it.startsWith("http") },
                    chapters = chapters.map { ch ->
                        BackupChapter(
                            key = chapterKey(ch),
                            title = ch.title,
                            uri = ch.uri,
                            relativePath = ch.relativePath.ifBlank { ch.fileName },
                            fileName = ch.fileName,
                            fileSize = ch.fileSize,
                            documentId = ch.documentId,
                            mimeType = ch.mimeType,
                            durationMs = ch.durationMs,
                            index = ch.index,
                            customTitle = ch.customTitle,
                            completionState = ch.completionState,
                            completedAt = ch.completedAt,
                            remoteItemId = ch.remoteItemId,
                            clipStartMs = ch.clipStartMs,
                            clipEndMs = ch.clipEndMs,
                        )
                    },
                    bookmarks = snapshot.bookmarksByBook[book.id].orEmpty().mapNotNull { mark ->
                        chapterById[mark.chapterId]?.let { chapter ->
                            BackupBookmark(
                                chapterKey = chapterKey(chapter),
                                positionMs = mark.positionMs,
                                note = mark.note,
                                createdAt = mark.createdAt,
                            )
                        }
                    },
                )
            },
        )

        // Perform all fallible encoding and validation before opening a user document for writing.
        val staged = java.io.File.createTempFile("backup-", ".json", context.cacheDir)
        try {
            staged.outputStream().use { BackupCodec.encode(document, it, MAX_BACKUP_BYTES) }
            readFrom(Uri.fromFile(staged))
            publishBackup(uri, staged)
        } finally {
            staged.delete()
        }
    }

    private fun publishBackup(uri: Uri, staged: java.io.File) {
        if (uri.scheme == "file") {
            val target = android.util.AtomicFile(java.io.File(requireNotNull(uri.path)))
            val stream = target.startWrite()
            try {
                staged.inputStream().use { it.copyTo(stream) }
                target.finishWrite(stream)
            } catch (error: Throwable) {
                target.failWrite(stream)
                throw error
            }
            return
        }
        // CreateDocument normally returns a new file. A provider may offer an existing target
        // instead. Do not truncate an earlier backup when replacement cannot be atomic.
        val resolver = context.contentResolver
        resolver.openAssetFileDescriptor(uri, "r")?.use { existing ->
            val occupied = when (existing.length) {
                0L -> false
                -1L -> existing.createInputStream().use { it.read() != -1 }
                else -> true
            }
            if (occupied) throw IOException("目标文件已有内容，请另选新文件以保留原备份")
        }
        val output = resolver.openOutputStream(uri, "w") ?: throw IOException("无法打开备份目标")
        output.use { stream -> staged.inputStream().use { it.copyTo(stream) } }
    }

    suspend fun readFrom(uri: Uri): BackupDocument = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法打开备份文件")
        input.use { BackupCodec.decode(it, MAX_BACKUP_BYTES) }.also { document ->
            require(document.books.map { it.rootUri }.distinct().size == document.books.size) { "备份包含重复书籍" }
            document.books.forEach { book ->
                book.coverData?.let(coverStore::validate)
                require(book.chapters.map { it.key }.distinct().size == book.chapters.size) { "备份包含重复章节" }
                require(book.chapters.map { it.index }.distinct().size == book.chapters.size) { "备份章节顺序重复" }
            }
        }
    }

    suspend fun importFrom(uri: Uri): BackupRestoreResult = restore(readFrom(uri))

    private val restoreMutex = kotlinx.coroutines.sync.Mutex()

    suspend fun restore(document: BackupDocument): BackupRestoreResult = restoreMutex.withLock {
        document.music.validate()
        withContext(Dispatchers.IO) {
            val snapshot = withContext(Dispatchers.Main.immediate) {
                playerController.prepareLibraryMutation(-1L, clearPlaylist = true)
            }
            val activeBookId = snapshot.bookId.takeIf { snapshot.wasActive }
            val outcome = downloads.withLibraryMutation {
                runRestoreStages(
                    writeData = {
                        val staged = mutableListOf<java.io.File>()
                        val replacedCovers = mutableListOf<String>()
                        try {
                            val restoredCovers = document.books.map {
                                it.coverData?.let { data -> coverStore.restore(data, staged) }
                            }
                            database.withTransaction {
                                var restoredBooks = 0
                                var createdReauthBooks = 0
                                var restoredChapters = 0
                                var restoredBookmarks = 0
                                val existingBooksByRoot = bookDao.getAll().associateBy { it.rootUri }
                                document.books.forEachIndexed { index, original ->
                                    val backup = original.copy(coverUri = restoredCovers[index] ?: original.coverUri)
                                    val existing = existingBooksByRoot[backup.rootUri]
                                    val restored = if (existing == null) {
                                        createdReauthBooks++
                                        restoreMissingBook(backup)
                                    } else {
                                        restoredBooks++
                                        if (backup.coverUri != null && existing.coverPath != null && backup.coverUri != existing.coverPath) {
                                            replacedCovers += existing.coverPath
                                        }
                                        restoreExistingBook(existing, backup)
                                    }
                                    restoredChapters += restored.first
                                    restoredBookmarks += restored.second
                                }
                                restoreMusic(document.music)
                                BackupRestoreResult(
                                    restoredBooks,
                                    createdReauthBooks,
                                    restoredChapters,
                                    restoredBookmarks,
                                    0,
                                    document.music.tracks.size,
                                    document.music.playlists.size,
                                    warnings = (document.books.sumOf { it.chapters.size } - restoredChapters)
                                        .takeIf { it > 0 }?.let { listOf("有 $it 章未能唯一匹配，已跳过相关进度和书签。") }.orEmpty(),
                                )
                            }.also {
                                if (replacedCovers.isNotEmpty()) {
                                    val referenced = bookDao.getAll().mapNotNullTo(mutableSetOf()) { it.coverPath }
                                    val coverDir = java.io.File(context.filesDir, "covers").canonicalFile.toPath()
                                    replacedCovers.distinct().filterNot(referenced::contains).forEach { path ->
                                        runCatching {
                                            val file = java.io.File(path.removePrefix("file://")).canonicalFile
                                            if (file.toPath().startsWith(coverDir)) file.delete()
                                        }
                                    }
                                }
                            }
                        } catch (error: Throwable) {
                            staged.forEach { runCatching { it.delete() } }
                            throw error
                        }
                    },
                    writeSettings = {
                        preferences.restore(document.settings)
                        document.music.environment?.let { musicEnvironment.restore(it) }
                    },
                    refreshPlayer = {
                        bookRepository.invalidateAllOffsetIndices()
                        runCatching { cacheManager.synchronizeCacheStatus() }
                        if (activeBookId != null) {
                            withContext(NonCancellable + Dispatchers.Main.immediate) {
                                val restored = bookRepository.getBook(activeBookId)
                                if (restored != null) {
                                    playerController.refreshPlaylistAfterRescan(
                                        activeBookId,
                                        restored.currentChapterId,
                                        restored.currentPositionMs,
                                        wasPlaying = false,
                                    )
                                }
                            }
                        }
                    },
                )
            }
            val syncWarning = if (document.music.playlists.any { it.remoteCollection != null && !it.syncPaused }) {
                try {
                    playlistSync.schedule()
                    emptyList()
                } catch (_: Exception) {
                    listOf("订阅已恢复，未能启动定期同步，请重新打开音乐工具。")
                }
            } else emptyList()
            val networkApplied = if (outcome.settingsRestored) {
                withContext(NonCancellable) {
                    try {
                        downloads.syncNetworkPolicy()
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
            } else {
                false
            }
            outcome.data.copy(
                settingsRestored = outcome.settingsRestored && networkApplied,
                warnings = outcome.data.warnings + outcome.warnings + syncWarning + if (outcome.settingsRestored && !networkApplied) {
                    listOf("设置已保存，下载网络调度未更新，可单独重试设置。")
                } else {
                    emptyList()
                },
            )
        }
    }

    private suspend fun exportMusic(environment: String): BackupMusic {
        val dao = database.musicDao()
        val tracks = dao.allTracks()
        val entriesByPlaylist = dao.allEntries().groupBy { it.playlistId }
        val playlists = dao.playlists().map { playlist ->
            BackupMusicPlaylist(
                name = playlist.name,
                createdAt = playlist.createdAt,
                favorite = playlist.id == MusicLibraryRepository.LIKES_ID,
                trackIds = entriesByPlaylist[playlist.id].orEmpty()
                    .filterNot { it.hidden }
                    .map { it.trackId },
                customCover = playlist.customCover,
                sortOrder = playlist.sortOrder,
                remoteCollection = playlist.remoteCollection,
                remoteSeen = playlist.remoteSeen,
                syncPaused = playlist.paused,
            )
        }
        return BackupMusic(
            tracks = tracks,
            playlists = playlists,
            listening = dao.listening(),
            environment = environment,
        )
    }

    /** Merge by source identity and playlist origin; repeated restore does not duplicate entries. */
    private suspend fun restoreMusic(music: BackupMusic) {
        val dao = database.musicDao()
        val existingTracksById = dao.allTracks().associateBy { it.id }
        val tracksToInsert = mutableListOf<MusicTrackEntity>()
        val tracksToUpdate = mutableListOf<MusicTrackEntity>()
        music.tracks.forEach { track ->
            val existing = existingTracksById[track.id]
            if (existing == null) {
                tracksToInsert += track
            } else {
                tracksToUpdate += existing.copy(
                    customTitle = track.customTitle,
                    customArtist = track.customArtist,
                    customCover = track.customCover,
                    matchedCover = track.matchedCover,
                    coverSource = track.coverSource,
                    lyrics = track.lyrics,
                    lyricSource = track.lyricSource,
                    lyricOffsetMs = track.lyricOffsetMs,
                    manualLyrics = track.manualLyrics,
                    autoMatchEnabled = track.autoMatchEnabled,
                    sourceRevision = maxOf(existing.sourceRevision, track.sourceRevision) + 1,
                    pluginData = existing.pluginData ?: track.pluginData,
                    metadataRevision = maxOf(existing.metadataRevision, track.metadataRevision) + 1,
                    lastPlayedAt = maxOf(existing.lastPlayedAt, track.lastPlayedAt),
                )
            }
        }
        if (tracksToInsert.isNotEmpty()) dao.insertTracks(tracksToInsert)
        if (tracksToUpdate.isNotEmpty()) dao.updateTracks(tracksToUpdate)

        // Preload playlists and entries once to avoid O(P^2) queries and O(M^2) scans.
        val allPlaylists = dao.playlists()
        val playlistsById = allPlaylists.associateByTo(HashMap(allPlaylists.size)) { it.id }
        val localPlaylistsByKey = HashMap<Pair<String, Long>, MusicPlaylistEntity>()
        allPlaylists.forEach { p ->
            if (p.id != MusicLibraryRepository.LIKES_ID && p.syncMode == "LOCAL") {
                localPlaylistsByKey.putIfAbsent(p.name to p.createdAt, p)
            }
        }
        val entriesByPlaylist = dao.allEntries().groupBy { it.playlistId }
        val entriesToInsert = mutableListOf<MusicPlaylistEntry>()

        music.playlists.forEach { playlist ->
            val existing = if (playlist.favorite) {
                playlistsById[MusicLibraryRepository.LIKES_ID]
            } else {
                localPlaylistsByKey[playlist.name to playlist.createdAt]
            }
            val current = if (existing != null) {
                existing
            } else {
                val createdEntity = MusicPlaylistEntity(
                    id = if (playlist.favorite) MusicLibraryRepository.LIKES_ID else 0,
                    name = if (playlist.favorite) "我喜欢" else playlist.name,
                    createdAt = playlist.createdAt,
                    customCover = playlist.customCover,
                    sortOrder = playlist.sortOrder,
                )
                val insertedId = dao.insertPlaylist(createdEntity)
                val persisted = createdEntity.copy(id = insertedId)
                playlistsById[insertedId] = persisted
                if (!playlist.favorite) {
                    localPlaylistsByKey[playlist.name to playlist.createdAt] = persisted
                }
                persisted
            }
            val updated = current.copy(
                customCover = playlist.customCover ?: current.customCover,
                sortOrder = playlist.sortOrder,
                remoteCollection = playlist.remoteCollection ?: current.remoteCollection,
                remoteSeen = if (playlist.remoteCollection != null) playlist.remoteSeen else current.remoteSeen,
                paused = if (playlist.remoteCollection != null) playlist.syncPaused else current.paused,
            )
            dao.updatePlaylist(updated)
            playlistsById[updated.id] = updated

            val members = entriesByPlaylist[updated.id].orEmpty()
            val memberTrackIds = members.mapTo(HashSet(members.size)) { it.trackId }
            var position = (members.maxOfOrNull { it.position } ?: -1L) + 1L
            playlist.trackIds.forEach { trackId ->
                if (memberTrackIds.add(trackId)) {
                    entriesToInsert += MusicPlaylistEntry(updated.id, trackId, position++)
                }
            }
        }
        if (entriesToInsert.isNotEmpty()) dao.insertEntries(entriesToInsert)

        music.listening.forEach { row ->
            dao.insertListening(row)
            dao.mergeListening(row.trackId, row.dayStartMs, row.listenedMs)
        }
    }

    private suspend fun restoreMissingBook(backup: BackupBook): Pair<Int, Int> {
        val bookId = bookDao.insertBook(
            BookEntity(
                title = backup.title,
                author = backup.author,
                coverPath = backup.coverUri,
                rootUri = backup.rootUri,
                totalDurationMs = backup.totalDurationMs,
                lastPlayedAt = backup.lastPlayedAt,
                currentChapterId = null,
                currentPositionMs = backup.currentPositionMs,
                listenedDurationMs = backup.listenedDurationMs,
                createdAt = backup.createdAt,
                needsReauth = backup.sourceType == "LOCAL",
                playbackSpeed = backup.playbackSpeed,
                autoPlayNext = backup.autoPlayNext,
                lastScannedAt = backup.lastScannedAt,
                skipIntroMs = backup.skipIntroMs,
                skipOutroMs = backup.skipOutroMs,
                sourceType = backup.sourceType,
                remoteBookId = backup.remoteBookId,
                remoteAudioBookId = backup.remoteAudioBookId,
                remoteToneId = backup.remoteToneId,
                description = backup.description,
                category = backup.category,
                wordCount = backup.wordCount,
                metaSyncSourceId = backup.metaSyncSourceId,
                metaSyncedAt = backup.metaSyncedAt,
                metaSyncBackup = backup.metaSyncBackup,
                remoteScore = backup.remoteScore,
                remoteListenCount = backup.remoteListenCount,
                remoteFinished = backup.remoteFinished,
                remoteLastChapterTitle = backup.remoteLastChapterTitle,
                remoteUpdateCheckedAt = backup.remoteUpdateCheckedAt,
                remoteNewChapterCount = backup.remoteNewChapterCount,
            ),
        )
        val sortedBackupChapters = backup.chapters.sortedBy { it.index }
        val chapters = sortedBackupChapters.map { it.toEntity(bookId) }
        val ids = chapterDao.insertAll(chapters)
        val byKey = sortedBackupChapters.zip(ids).associate { it.first.key to it.second }
        val currentId = backup.currentChapterKey?.let { byKey[it] }
        val currentBook = bookDao.getBook(bookId)!!
        val linear = com.tingxia.app.data.model.ProgressCalculator.linearPositionMs(
            chapters.map { it.toModel() }.zip(ids).map { (chapter, id) -> chapter.copy(id = id) },
            currentId,
            backup.currentPositionMs,
        )
        bookDao.updateBook(currentBook.copy(currentChapterId = currentId, listenedDurationMs = linear))
        restoreListening(bookId, backup)
        val bookmarksToInsert = backup.bookmarks.mapNotNull { mark ->
            byKey[mark.chapterKey]?.let { chapterId -> mark.toEntity(bookId, chapterId) }
        }
        if (bookmarksToInsert.isNotEmpty()) {
            bookmarkDao.insertAll(bookmarksToInsert)
        }
        return chapters.size to bookmarksToInsert.size
    }

    private suspend fun restoreExistingBook(existing: BookEntity, backup: BackupBook): Pair<Int, Int> {
        val current = chapterDao.getForBook(existing.id)
        var nextIndex = (current.maxOfOrNull { it.index } ?: -1) + 1
        val matches = matchBackupChapters(current, backup.chapters, existing.sourceType == "LOCAL")
        var restoredChapters = 0
        val keyToCurrentId = mutableMapOf<String, Long>()
        val chaptersToUpdate = mutableListOf<ChapterEntity>()
        val chaptersToInsert = mutableListOf<Pair<String, ChapterEntity>>()

        backup.chapters.forEach { backupChapter ->
            val target = matches[backupChapter.key]
            if (target != null) {
                chaptersToUpdate += target.copy(
                    title = backupChapter.title,
                    durationMs = if (existing.sourceType != "LOCAL" && backupChapter.durationMs > 0L) backupChapter.durationMs else target.durationMs,
                    customTitle = backupChapter.customTitle,
                    completionState = backupChapter.completionState,
                    completedAt = backupChapter.completedAt,
                )
                keyToCurrentId[backupChapter.key] = target.id
                restoredChapters++
            } else if (existing.sourceType != "LOCAL") {
                chaptersToInsert += backupChapter.key to backupChapter.toEntity(existing.id).copy(index = nextIndex++)
                restoredChapters++
            }
        }
        if (chaptersToUpdate.isNotEmpty()) {
            chapterDao.updateAll(chaptersToUpdate)
        }
        if (chaptersToInsert.isNotEmpty()) {
            val insertedIds = chapterDao.insertAll(chaptersToInsert.map { it.second })
            chaptersToInsert.zip(insertedIds).forEach { (pair, id) ->
                keyToCurrentId[pair.first] = id
            }
        }

        val matchedChapterId = backup.currentChapterKey?.let { keyToCurrentId[it] }
        val currentChapterId = matchedChapterId ?: existing.currentChapterId
        val position = if (matchedChapterId != null) backup.currentPositionMs else existing.currentPositionMs
        val restoredChapterModels = chapterDao.getForBook(existing.id).map { it.toModel() }
        val linearPosition = com.tingxia.app.data.model.ProgressCalculator.linearPositionMs(
            restoredChapterModels,
            currentChapterId,
            position,
        )
        bookDao.updateBook(
            existing.copy(
                title = backup.title,
                author = backup.author,
                coverPath = backup.coverUri ?: existing.coverPath,
                totalDurationMs = if (backup.totalDurationMs > 0L) backup.totalDurationMs else existing.totalDurationMs,
                lastPlayedAt = backup.lastPlayedAt,
                currentChapterId = currentChapterId,
                currentPositionMs = position,
                listenedDurationMs = linearPosition,
                createdAt = backup.createdAt,
                playbackSpeed = backup.playbackSpeed,
                autoPlayNext = backup.autoPlayNext,
                lastScannedAt = backup.lastScannedAt,
                skipIntroMs = backup.skipIntroMs,
                skipOutroMs = backup.skipOutroMs,
                sourceType = existing.sourceType,
                remoteBookId = backup.remoteBookId,
                remoteAudioBookId = backup.remoteAudioBookId,
                remoteToneId = backup.remoteToneId,
                description = backup.description,
                category = backup.category,
                wordCount = backup.wordCount,
                metaSyncSourceId = backup.metaSyncSourceId,
                metaSyncedAt = backup.metaSyncedAt,
                metaSyncBackup = backup.metaSyncBackup,
                remoteScore = backup.remoteScore,
                remoteListenCount = backup.remoteListenCount,
                remoteFinished = backup.remoteFinished,
                remoteLastChapterTitle = backup.remoteLastChapterTitle,
                remoteUpdateCheckedAt = backup.remoteUpdateCheckedAt,
                remoteNewChapterCount = backup.remoteNewChapterCount,
            ),
        )
        restoreListening(existing.id, backup)
        val existingMarks = bookmarkDao.getForBook(existing.id)
            .mapTo(HashSet()) { Triple(it.chapterId, it.positionMs, it.note) }
        val bookmarksToInsert = mutableListOf<BookmarkEntity>()
        backup.bookmarks.forEach { mark ->
            keyToCurrentId[mark.chapterKey]?.let { chapterId ->
                if (existingMarks.add(Triple(chapterId, mark.positionMs, mark.note))) {
                    bookmarksToInsert += mark.toEntity(existing.id, chapterId)
                }
            }
        }
        if (bookmarksToInsert.isNotEmpty()) {
            bookmarkDao.insertAll(bookmarksToInsert)
        }
        return restoredChapters to bookmarksToInsert.size
    }

    private suspend fun restoreListening(bookId: Long, backup: BackupBook) {
        // Repeated imports are idempotent and do not erase newer local listening time.
        val local = listenSessionDao.getForBook(bookId).associate { it.dayStartMs to it.listenedMs }
        backup.listening.groupBy { it.dayStartMs }.forEach { (day, rows) ->
            val total = rows.fold(0L) { acc, row ->
                val next = acc + row.listenedMs.coerceAtLeast(0L)
                if (next < acc) Long.MAX_VALUE else next
            }
            val delta = total - (local[day] ?: 0L)
            if (delta > 0L) {
                listenSessionDao.accumulate(
                    ListenSessionEntity(bookId = bookId, dayStartMs = day, listenedMs = delta),
                )
            }
        }
    }

    private fun BackupChapter.toEntity(bookId: Long) = ChapterEntity(
        bookId = bookId,
        title = title,
        uri = uri,
        index = index,
        durationMs = durationMs,
        fileName = fileName,
        relativePath = relativePath,
        fileSize = fileSize,
        documentId = documentId,
        mimeType = mimeType,
        stableKey = key.takeUnless { it.startsWith("path:") },
        customTitle = customTitle,
        completionState = completionState,
        completedAt = completedAt,
        remoteItemId = remoteItemId,
        clipStartMs = clipStartMs,
        clipEndMs = clipEndMs,
    )

    private fun BackupBookmark.toEntity(bookId: Long, chapterId: Long) = BookmarkEntity(
        bookId = bookId,
        chapterId = chapterId,
        positionMs = positionMs,
        note = note,
        createdAt = createdAt,
    )

    private companion object {
        const val MAX_BACKUP_BYTES = 64L * 1024 * 1024
    }
}
