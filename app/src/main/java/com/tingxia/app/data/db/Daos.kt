package com.tingxia.app.data.db

import androidx.room.Transaction
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY id ASC")
    suspend fun getAll(): List<BookEntity>

    @Query("SELECT COUNT(*) FROM books WHERE coverPath = :coverPath")
    suspend fun countByCoverPath(coverPath: String): Int

    @Query("SELECT * FROM books ORDER BY lastPlayedAt DESC, createdAt DESC")
    fun observeBooks(): Flow<List<BookEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM books WHERE needsReauth = 1)")
    fun observeHasReauthBooks(): Flow<Boolean>

    @Query(
        """
        SELECT * FROM books
        WHERE (:query = '' OR title LIKE '%' || :query || '%' ESCAPE '\' OR IFNULL(author, '') LIKE '%' || :query || '%' ESCAPE '\')
          AND (
            :filter = 'ALL'
            OR (:filter = 'NOT_STARTED' AND lastPlayedAt = 0
                AND (
                  NOT EXISTS (SELECT 1 FROM chapters c WHERE c.bookId = books.id)
                  OR EXISTS (SELECT 1 FROM chapters c WHERE c.bookId = books.id AND c.completionState != 2)
                ))
            OR (:filter = 'IN_PROGRESS' AND lastPlayedAt > 0
                AND EXISTS (SELECT 1 FROM chapters c WHERE c.bookId = books.id AND c.completionState != 2))
            OR (:filter = 'COMPLETED'
                AND EXISTS (SELECT 1 FROM chapters c WHERE c.bookId = books.id)
                AND NOT EXISTS (SELECT 1 FROM chapters c WHERE c.bookId = books.id AND c.completionState != 2))
            OR (:filter = 'NEEDS_REAUTH' AND needsReauth = 1)
          )
        ORDER BY
          CASE WHEN :sort = 'RECENT' THEN lastPlayedAt ELSE 0 END DESC,
          CASE WHEN :sort = 'IMPORTED' THEN createdAt ELSE 0 END DESC,
          CASE WHEN :sort = 'TITLE' THEN title ELSE '' END COLLATE NOCASE ASC,
          CASE WHEN :sort = 'PROGRESS' THEN
            CASE WHEN totalDurationMs <= 0 THEN 0.0
                 ELSE (listenedDurationMs * 1.0 / totalDurationMs) END
          ELSE 0 END DESC,
          createdAt DESC
        """
    )
    fun observeBooksFiltered(query: String, sort: String, filter: String): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id")
    fun observeBook(id: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getBook(id: Long): BookEntity?

    @Query("SELECT * FROM books WHERE rootUri = :rootUri LIMIT 1")
    suspend fun getBookByRootUri(rootUri: String): BookEntity?

    @Query(
        """
        SELECT * FROM books
        WHERE lastPlayedAt > 0
        ORDER BY lastPlayedAt DESC
        LIMIT 1
        """
    )
    fun observeRecentBook(): Flow<BookEntity?>

    @Query(
        """
        SELECT * FROM books
        WHERE lastPlayedAt > 0
        ORDER BY lastPlayedAt DESC
        LIMIT 1
        """
    )
    suspend fun getRecentBook(): BookEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity)

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteBook(id: Long)

    @Query(
        """
        UPDATE books SET
            currentChapterId = :chapterId,
            currentPositionMs = :positionMs,
            listenedDurationMs = :listenedDurationMs,
            lastPlayedAt = :playedAt
        WHERE id = :bookId
          AND EXISTS (
            SELECT 1 FROM chapters
            WHERE chapters.id = :chapterId AND chapters.bookId = :bookId
          )
        """
    )
    suspend fun updateProgress(
        bookId: Long,
        chapterId: Long,
        positionMs: Long,
        listenedDurationMs: Long = 0L,
        playedAt: Long = System.currentTimeMillis(),
    ): Int

    @Query("UPDATE books SET needsReauth = :needsReauth WHERE id = :bookId")
    suspend fun setNeedsReauth(bookId: Long, needsReauth: Boolean)

    @Query("UPDATE books SET totalDurationMs = :total WHERE id = :bookId")
    suspend fun updateTotalDuration(bookId: Long, total: Long)

    @Query(
        """
        UPDATE books SET
            playbackSpeed = :speed
        WHERE id = :bookId
        """
    )
    suspend fun updatePlaybackSpeed(bookId: Long, speed: Float?)

    @Query("UPDATE books SET autoPlayNext = :autoPlayNext WHERE id = :bookId")
    suspend fun updateAutoPlayNext(bookId: Long, autoPlayNext: Boolean)

    @Query("UPDATE books SET skipIntroMs = :skipIntroMs, skipOutroMs = :skipOutroMs WHERE id = :bookId")
    suspend fun updateSkipOffsets(bookId: Long, skipIntroMs: Long, skipOutroMs: Long)

    @Query("UPDATE books SET title = :title, author = :author WHERE id = :bookId")
    suspend fun updateMetadata(bookId: Long, title: String, author: String?)

    @Query("UPDATE books SET coverPath = :coverPath WHERE id = :bookId")
    suspend fun updateCover(bookId: Long, coverPath: String?)

    @Query(
        """
        UPDATE books SET
            totalDurationMs = :totalDurationMs,
            lastScannedAt = :lastScannedAt,
            currentChapterId = :currentChapterId,
            currentPositionMs = :currentPositionMs,
            listenedDurationMs = :listenedDurationMs
        WHERE id = :bookId
        """
    )
    suspend fun updateAfterRescan(
        bookId: Long,
        totalDurationMs: Long,
        lastScannedAt: Long,
        currentChapterId: Long?,
        currentPositionMs: Long,
        listenedDurationMs: Long,
    )

    @Query("SELECT COUNT(*) FROM books WHERE rootUri = :rootUri")
    suspend fun countByRootUri(rootUri: String): Int

    @Query("SELECT COUNT(*) FROM books WHERE rootUri = :rootUri AND id != :excludeId")
    suspend fun countByRootUriExcluding(rootUri: String, excludeId: Long): Int

    @Query("SELECT id FROM books WHERE rootUri = :rootUri LIMIT 1")
    suspend fun findIdByRootUri(rootUri: String): Long?

    @Query("SELECT COUNT(*) FROM books")
    suspend fun countAll(): Int

    @Query(
        """
        UPDATE books SET
            remoteScore = :score,
            remoteListenCount = :listenCount,
            remoteFinished = :finished,
            remoteLastChapterTitle = :lastChapterTitle,
            remoteUpdateCheckedAt = :checkedAt
        WHERE id = :bookId
        """
    )
    suspend fun updateRemoteFacts(
        bookId: Long,
        score: String?,
        listenCount: Long,
        finished: Boolean?,
        lastChapterTitle: String?,
        checkedAt: Long,
    )

    @Query("UPDATE books SET remoteNewChapterCount = :count WHERE id = :bookId")
    suspend fun setNewChapterCount(bookId: Long, count: Int)

    @Query("UPDATE books SET remoteNewChapterCount = remoteNewChapterCount + :delta WHERE id = :bookId")
    suspend fun addNewChapterCount(bookId: Long, delta: Int)

    @Query("UPDATE books SET remoteToneId = :toneId WHERE id = :bookId")
    suspend fun updateRemoteToneId(bookId: Long, toneId: String)

    @Query("SELECT * FROM books WHERE sourceType IN ('FQNOVEL', 'XIMALAYA')")
    suspend fun getRemoteBooks(): List<BookEntity>

    @Query(
        """
        SELECT COUNT(*) FROM books
        WHERE EXISTS (SELECT 1 FROM chapters c WHERE c.bookId = books.id)
          AND NOT EXISTS (SELECT 1 FROM chapters c WHERE c.bookId = books.id AND c.completionState != 2)
        """,
    )
    suspend fun countCompleted(): Int
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters ORDER BY bookId ASC, `index` ASC")
    suspend fun getAll(): List<ChapterEntity>

    @Query("SELECT id, bookId, `index`, durationMs, clipStartMs, clipEndMs FROM chapters ORDER BY bookId, `index`")
    fun observeTimings(): kotlinx.coroutines.flow.Flow<List<ChapterTiming>>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    suspend fun getForBook(bookId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    fun observeChapters(bookId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    suspend fun getChapters(bookId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE id = :id")
    suspend fun getChapter(id: Long): ChapterEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(chapter: ChapterEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(chapters: List<ChapterEntity>): List<Long>

    @Update
    suspend fun update(chapter: ChapterEntity)

    @Update
    suspend fun updateAll(chapters: List<ChapterEntity>)

    @Query("UPDATE chapters SET `index` = :index WHERE id = :id")
    suspend fun updateIndex(id: Long, index: Int)

    @Query("DELETE FROM chapters WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: Long)

    @Query("SELECT COUNT(*) FROM chapters WHERE bookId = :bookId")
    suspend fun countForBook(bookId: Long): Int

    @Query("SELECT COUNT(*) FROM bookmarks WHERE chapterId IN (:chapterIds)")
    suspend fun countBookmarksForChapters(chapterIds: List<Long>): Int

    @Query("SELECT COUNT(*) FROM chapters WHERE uri = :uri AND bookId != :excludeBookId")
    suspend fun countByUriExcludingBook(uri: String, excludeBookId: Long): Int

    @Query("UPDATE chapters SET completionState = 1 WHERE id = :chapterId AND completionState = 0")
    suspend fun markInProgress(chapterId: Long)

    @Query(
        """
        UPDATE chapters SET
            completionState = CASE WHEN :completed THEN 2 ELSE 0 END,
            completedAt = CASE WHEN :completed THEN :completedAt ELSE NULL END
        WHERE id = :chapterId
        """
    )
    suspend fun setCompleted(chapterId: Long, completed: Boolean, completedAt: Long = System.currentTimeMillis())

    @Query(
        """
        UPDATE chapters SET
            completionState = CASE WHEN :completed THEN 2 ELSE 0 END,
            completedAt = CASE WHEN :completed THEN :completedAt ELSE NULL END
        WHERE bookId = :bookId
        """
    )
    suspend fun setAllCompleted(bookId: Long, completed: Boolean, completedAt: Long = System.currentTimeMillis())

    @Query(
        """
        UPDATE chapters SET
            completionState = CASE WHEN :completed THEN 2 ELSE 0 END,
            completedAt = CASE WHEN :completed THEN :completedAt ELSE NULL END
        WHERE id IN (:chapterIds)
        """
    )
    suspend fun setCompletedForIds(
        chapterIds: List<Long>,
        completed: Boolean,
        completedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE chapters SET isCached = 0 WHERE bookId = :bookId")
    suspend fun clearCachedFlagForBook(bookId: Long)

    @Query(
        """
        UPDATE chapters SET
            isCached = 0,
            durationMs = 0,
            uri = 'fqnovel://' || :audioBookId || '/' || COALESCE(remoteItemId, '') || '?toneId=' || :toneId,
            stableKey = 'fqnovel:' || :audioBookId || ':' || :toneId || ':' || COALESCE(remoteItemId, '')
        WHERE bookId = :bookId
        """,
    )
    suspend fun switchFqTtsToneForBook(bookId: Long, audioBookId: String, toneId: String)

    @Query(
        """
        SELECT c.id AS chapterId, b.remoteAudioBookId AS audioBookId,
               c.remoteItemId AS itemId,
               COALESCE(NULLIF(TRIM(b.remoteToneId), ''), '0') AS toneId, c.isCached,
               b.sourceType AS sourceType
        FROM chapters c JOIN books b ON b.id = c.bookId
        WHERE b.sourceType IN ('FQNOVEL', 'XIMALAYA')
          AND b.remoteAudioBookId IS NOT NULL AND c.remoteItemId IS NOT NULL
        """,
    )
    suspend fun cacheEntries(): List<ChapterCacheEntry>

    // A voice switch may race with a cache scan. Never apply the old recording's result.
    @Query(
        """
        UPDATE chapters SET isCached = :cached
        WHERE id = :chapterId AND remoteItemId = :itemId AND isCached != :cached
          AND bookId IN (
              SELECT id FROM books WHERE sourceType IN ('FQNOVEL', 'XIMALAYA')
                AND remoteAudioBookId = :audioBookId
                AND COALESCE(NULLIF(TRIM(remoteToneId), ''), '0') = :toneId
          )
        """,
    )
    suspend fun updateCachedRecording(
        chapterId: Long,
        audioBookId: String,
        itemId: String,
        toneId: String,
        cached: Boolean,
    )

    @Query("UPDATE chapters SET customTitle = :customTitle WHERE id = :chapterId")
    suspend fun updateCustomTitle(chapterId: Long, customTitle: String?)

    @Query("UPDATE chapters SET durationMs = :durationMs WHERE id = :chapterId AND bookId = :bookId AND durationMs <= 0")
    suspend fun setDurationIfUnknown(bookId: Long, chapterId: Long, durationMs: Long): Int

    @Query("SELECT COALESCE(SUM(durationMs), 0) FROM chapters WHERE bookId = :bookId")
    suspend fun totalDuration(bookId: Long): Long

    @Query("SELECT EXISTS(SELECT 1 FROM chapters WHERE bookId = :bookId AND durationMs <= 0)")
    suspend fun hasUnknownDurations(bookId: Long): Boolean

    @Query("SELECT COALESCE(MAX(`index`), -1) FROM chapters WHERE bookId = :bookId")
    suspend fun maxIndex(bookId: Long): Int

    @Query("SELECT remoteItemId FROM chapters WHERE bookId = :bookId AND remoteItemId IS NOT NULL")
    suspend fun remoteItemIds(bookId: Long): List<String>

    @Query("SELECT id FROM chapters WHERE bookId = :bookId AND remoteItemId = :remoteItemId LIMIT 1")
    suspend fun findIdByRemoteItemId(bookId: Long, remoteItemId: String): Long?
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY bookId ASC, createdAt ASC, id ASC")
    suspend fun getAll(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt ASC, id ASC")
    suspend fun getForBook(bookId: Long): List<BookmarkEntity>

    @Query(
        """
        SELECT * FROM bookmarks
        WHERE bookId = :bookId
        ORDER BY createdAt DESC
        """
    )
    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>>

    @Query(
        """
        SELECT b.id AS id,
               b.bookId AS bookId,
               b.chapterId AS chapterId,
               b.positionMs AS positionMs,
               b.note AS note,
               b.createdAt AS createdAt,
               COALESCE(NULLIF(TRIM(c.customTitle), ''), c.title) AS chapterTitle,
               c.`index` AS chapterIndex
        FROM bookmarks b
        LEFT JOIN chapters c ON c.id = b.chapterId
        WHERE b.bookId = :bookId
        ORDER BY b.createdAt DESC
        """,
    )
    fun observeBookmarksWithChapter(bookId: Long): Flow<List<BookmarkWithChapter>>

    @Query("SELECT * FROM bookmarks WHERE id = :id")
    suspend fun getBookmark(id: Long): BookmarkEntity?

    @Query(
        """
        SELECT * FROM bookmarks
        WHERE bookId = :bookId AND chapterId = :chapterId
        ORDER BY createdAt DESC
        LIMIT 1
        """
    )
    suspend fun latestForChapter(bookId: Long, chapterId: Long): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(bookmarks: List<BookmarkEntity>): List<Long>

    @Update
    suspend fun update(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM bookmarks WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: Long)

    @Query("SELECT COUNT(*) FROM bookmarks WHERE chapterId IN (:chapterIds)")
    suspend fun countForChapters(chapterIds: List<Long>): Int
}

@Dao
interface ListenSessionDao {
    @Query("SELECT * FROM listen_sessions ORDER BY bookId ASC, dayStartMs ASC")
    suspend fun getAll(): List<ListenSessionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(session: ListenSessionEntity): Long

    @Query("UPDATE listen_sessions SET listenedMs = listenedMs + :delta WHERE bookId = :bookId AND dayStartMs = :dayStartMs")
    suspend fun increment(bookId: Long, dayStartMs: Long, delta: Long)

    @Transaction
    suspend fun accumulate(session: ListenSessionEntity) {
        if (insert(session) == -1L) increment(session.bookId, session.dayStartMs, session.listenedMs)
    }

    @Query("SELECT * FROM listen_sessions WHERE bookId = :bookId ORDER BY dayStartMs")
    suspend fun getForBook(bookId: Long): List<ListenSessionEntity>

    @Query("SELECT COALESCE(SUM(listenedMs), 0) FROM listen_sessions")
    suspend fun totalListenedMs(): Long

    @Query("SELECT COALESCE(SUM(listenedMs), 0) FROM listen_sessions WHERE dayStartMs >= :sinceDayStartMs")
    suspend fun listenedMsSince(sinceDayStartMs: Long): Long

    @Query(
        """
        SELECT dayStartMs, SUM(listenedMs) AS listenedMs
        FROM listen_sessions
        WHERE dayStartMs >= :sinceDayStartMs
        GROUP BY dayStartMs
        ORDER BY dayStartMs ASC
        """,
    )
    suspend fun dailyTotalsSince(sinceDayStartMs: Long): List<DailyListening>

    @Query(
        """
        SELECT ls.bookId AS bookId, b.title AS title, b.coverPath AS coverPath,
               SUM(ls.listenedMs) AS listenedMs
        FROM listen_sessions ls
        INNER JOIN books b ON b.id = ls.bookId
        GROUP BY ls.bookId
        ORDER BY listenedMs DESC
        LIMIT :limit
        """,
    )
    suspend fun topBooks(limit: Int): List<BookListening>

    @Query("DELETE FROM listen_sessions WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: Long)

    @Query("DELETE FROM listen_sessions")
    suspend fun clearAll()
}

data class DailyListening(
    val dayStartMs: Long,
    val listenedMs: Long,
)

data class BookListening(
    val bookId: Long,
    val title: String,
    val coverPath: String?,
    val listenedMs: Long,
)


data class ChapterTiming(val id: Long, val bookId: Long, val index: Int, val durationMs: Long, val clipStartMs: Long?, val clipEndMs: Long?) {
    fun asChapter() = com.tingxia.app.data.model.Chapter(id = id, bookId = bookId, title = "", uri = "", index = index,
        durationMs = durationMs, fileName = "", clipStartMs = clipStartMs, clipEndMs = clipEndMs)
}

data class BookmarkWithChapter(
    val id: Long,
    val bookId: Long,
    val chapterId: Long,
    val positionMs: Long,
    val note: String?,
    val createdAt: Long,
    val chapterTitle: String?,
    val chapterIndex: Int?,
)
