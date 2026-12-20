package com.tingxia.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "books",
    indices = [
        Index(value = ["rootUri"], unique = true),
        Index(value = ["lastPlayedAt"]),
        Index(value = ["sourceType"]),
    ],
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String? = null,
    val coverPath: String? = null,
    val rootUri: String,
    val totalDurationMs: Long = 0L,
    val lastPlayedAt: Long = 0L,
    val currentChapterId: Long? = null,
    val currentPositionMs: Long = 0L,
    val listenedDurationMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val needsReauth: Boolean = false,
    val playbackSpeed: Float? = null,
    val autoPlayNext: Boolean = true,
    val lastScannedAt: Long = 0L,
    val skipIntroMs: Long = 0L,
    val skipOutroMs: Long = 0L,
    val sourceType: String = "LOCAL",
    val remoteBookId: String? = null,
    val remoteAudioBookId: String? = null,
    val remoteToneId: String? = null,
    val description: String? = null,
    val category: String? = null,
    val wordCount: Long = 0L,
    /** Online catalogue book id this local book is linked to, null when never synced. */
    val metaSyncSourceId: String? = null,
    /** Epoch ms of the last online-metadata sync; 0 = never synced. */
    val metaSyncedAt: Long = 0L,
    /** JSON snapshot of the pre-sync fields, used to undo the sync. */
    val metaSyncBackup: String? = null,
    /** Upstream score of the online edition, e.g. "9.4". */
    val remoteScore: String? = null,
    /** Upstream listen count of the online edition. */
    val remoteListenCount: Long = 0L,
    /** null = unknown, true = 完结, false = 连载. */
    val remoteFinished: Boolean? = null,
    /** Latest chapter title reported upstream at the last update check. */
    val remoteLastChapterTitle: String? = null,
    /** Epoch ms of the last online update check; 0 = never checked. */
    val remoteUpdateCheckedAt: Long = 0L,
    /** Chapters appended by update checks that the user has not opened yet. */
    val remoteNewChapterCount: Int = 0,
)

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index("bookId"),
        Index(value = ["bookId", "index"], unique = true),
        Index("stableKey"),
        Index(value = ["bookId", "completionState"]),
        Index(value = ["bookId", "remoteItemId"]),
    ]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val title: String,
    val uri: String,
    val index: Int,
    val durationMs: Long = 0L,
    val fileName: String,
    val relativePath: String = fileName,
    val fileSize: Long = 0L,
    val documentId: String? = null,
    val mimeType: String? = null,
    val stableKey: String? = null,
    val customTitle: String? = null,
    val completionState: Int = 0,
    val completedAt: Long? = null,
    val remoteItemId: String? = null,
    /** Embedded-chapter clip window inside the source file (m4b). null = whole file. */
    val clipStartMs: Long? = null,
    val clipEndMs: Long? = null,
    /** Fully present in the offline audio cache (online books only). */
    val isCached: Boolean = false,
)

@Entity(
    tableName = "listen_sessions",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("bookId"), Index("dayStartMs"), Index(value = ["bookId", "dayStartMs"], unique = true)],
)
data class ListenSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    /** Epoch ms of the local calendar day this listening time belongs to. */
    val dayStartMs: Long,
    val listenedMs: Long,
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("bookId"),
        Index("chapterId"),
        Index(value = ["bookId", "chapterId", "createdAt"]),
    ],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val chapterId: Long,
    val positionMs: Long,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)
