package com.tingxia.app.download

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Kept independently of books so removed books and old voices remain manageable. */
@Entity(tableName = "offline_downloads", indices = [Index("bookId"), Index("state")])
data class OfflineDownload(
    @PrimaryKey val key: String,
    val bookId: Long,
    val chapterId: Long,
    val bookTitle: String,
    val chapterTitle: String,
    val audioBookId: String,
    val itemId: String,
    val toneId: String,
    val state: String = QUEUED,
    val bytes: Long = 0,
    val saveText: Boolean = true,
    val textSaved: Boolean = false,
    val textSynced: Boolean = false,
    val error: String? = null,
    val textError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val QUEUED = "QUEUED"
        const val RUNNING = "RUNNING"
        const val PAUSED = "PAUSED"
        const val FAILED = "FAILED"
        const val COMPLETED = "COMPLETED"
    }
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM offline_downloads ORDER BY createdAt, key") fun observe(): Flow<List<OfflineDownload>>
    @Query("SELECT * FROM offline_downloads ORDER BY createdAt, key") suspend fun all(): List<OfflineDownload>
    @Query("SELECT * FROM offline_downloads WHERE key=:key") suspend fun get(key: String): OfflineDownload?
    @Query("SELECT * FROM offline_downloads WHERE state='QUEUED' ORDER BY createdAt, key LIMIT 1") suspend fun next(): OfflineDownload?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(row: OfflineDownload)
    @Update suspend fun update(row: OfflineDownload)
    @Query("UPDATE offline_downloads SET state='QUEUED' WHERE state='RUNNING'") suspend fun recoverInterrupted()
    @Query("DELETE FROM offline_downloads WHERE key=:key") suspend fun delete(key: String)
}

val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS offline_downloads (
            `key` TEXT NOT NULL PRIMARY KEY, bookId INTEGER NOT NULL, chapterId INTEGER NOT NULL,
            bookTitle TEXT NOT NULL, chapterTitle TEXT NOT NULL, audioBookId TEXT NOT NULL,
            itemId TEXT NOT NULL, toneId TEXT NOT NULL, state TEXT NOT NULL, bytes INTEGER NOT NULL,
            saveText INTEGER NOT NULL, textSaved INTEGER NOT NULL, textSynced INTEGER NOT NULL, error TEXT, textError TEXT,
            createdAt INTEGER NOT NULL)""")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_offline_downloads_bookId ON offline_downloads(bookId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_offline_downloads_state ON offline_downloads(state)")
    }
}

/** Include old voices and orphans, but never take downloads owned by another live shelf entry. */
internal fun downloadsForBook(rows: List<OfflineDownload>, bookId: Long, audioId: String?, liveBookIds: Set<Long>) =
    rows.filter { it.bookId == bookId || (!audioId.isNullOrBlank() && it.audioBookId == audioId && it.bookId !in liveBookIds) }
