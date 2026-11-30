package com.tingxia.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.tingxia.app.music.data.*

@Database(
    entities = [BookEntity::class, ChapterEntity::class, BookmarkEntity::class, ListenSessionEntity::class,
        MusicTrackEntity::class, MusicPlaylistEntity::class, MusicPlaylistEntry::class,
        MusicSyncResource::class, MusicSyncOperation::class, MusicSubscription::class,
        MusicQueueEntity::class, MusicListenDaily::class, com.tingxia.app.download.OfflineDownload::class],
    version = 15,
    exportSchema = true,
)
abstract class TingXiaDatabase : RoomDatabase() {
    abstract fun downloadDao(): com.tingxia.app.download.DownloadDao
    abstract fun musicDao(): MusicDao
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun listenSessionDao(): ListenSessionDao
}
