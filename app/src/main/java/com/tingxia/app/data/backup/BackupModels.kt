package com.tingxia.app.data.backup

import com.tingxia.app.data.repo.PreferencesSnapshot

data class BackupDocument(
    val formatVersion: Int,
    val exportedAt: Long,
    val settings: PreferencesSnapshot,
    val books: List<BackupBook>,
    val music: BackupMusic = BackupMusic(),
)

data class BackupBook(
    val title: String,
    val author: String?,
    val rootUri: String,
    val totalDurationMs: Long,
    val lastPlayedAt: Long,
    val currentChapterKey: String?,
    val currentPositionMs: Long,
    val listenedDurationMs: Long,
    val createdAt: Long,
    val playbackSpeed: Float?,
    val autoPlayNext: Boolean,
    val lastScannedAt: Long,
    val coverUri: String?,
    val chapters: List<BackupChapter>,
    val bookmarks: List<BackupBookmark>,
    val skipIntroMs: Long = 0L,
    val skipOutroMs: Long = 0L,
    val sourceType: String = "LOCAL",
    val remoteBookId: String? = null,
    val remoteAudioBookId: String? = null,
    val remoteToneId: String? = null,
    val description: String? = null,
    val category: String? = null,
    val wordCount: Long = 0L,
    val metaSyncSourceId: String? = null,
    val metaSyncedAt: Long = 0L,
    val metaSyncBackup: String? = null,
    val remoteScore: String? = null,
    val remoteListenCount: Long = 0L,
    val remoteFinished: Boolean? = null,
    val remoteLastChapterTitle: String? = null,
    val remoteUpdateCheckedAt: Long = 0L,
    val remoteNewChapterCount: Int = 0,
    val listening: List<BackupListening> = emptyList(),
    val coverData: String? = null,
)

data class BackupListening(val dayStartMs: Long, val listenedMs: Long)

data class BackupChapter(
    val key: String,
    val title: String,
    val uri: String,
    val relativePath: String,
    val fileName: String,
    val fileSize: Long,
    val documentId: String?,
    val mimeType: String?,
    val durationMs: Long,
    val index: Int,
    val customTitle: String?,
    val completionState: Int,
    val completedAt: Long?,
    val remoteItemId: String? = null,
    val clipStartMs: Long? = null,
    val clipEndMs: Long? = null,
)

data class BackupBookmark(
    val chapterKey: String,
    val positionMs: Long,
    val note: String?,
    val createdAt: Long,
)

data class BackupRestoreResult(
    val restoredBooks: Int,
    val createdReauthBooks: Int,
    val restoredChapters: Int,
    val restoredBookmarks: Int,
    val skippedBooks: Int,
    val restoredMusicTracks: Int = 0,
    val restoredMusicPlaylists: Int = 0,
    val settingsRestored: Boolean = true,
    val warnings: List<String> = emptyList(),
)
