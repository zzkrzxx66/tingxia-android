package com.tingxia.app.music.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE music_tracks ADD COLUMN pluginData TEXT")
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE music_tracks ADD COLUMN autoMatchEnabled INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE music_tracks ADD COLUMN sourceRevision INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE music_tracks ADD COLUMN matchedCover TEXT")
        db.execSQL("ALTER TABLE music_tracks ADD COLUMN coverSource TEXT")
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS music_tracks (id TEXT NOT NULL PRIMARY KEY, platform TEXT NOT NULL, videoId TEXT NOT NULL, partId TEXT NOT NULL, aid INTEGER NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, creatorId TEXT NOT NULL, cover TEXT NOT NULL, durationMs INTEGER NOT NULL, partIndex INTEGER NOT NULL, customTitle TEXT, customArtist TEXT, customCover TEXT, lyrics TEXT, lyricSource TEXT, lyricOffsetMs INTEGER NOT NULL, manualLyrics INTEGER NOT NULL, metadataRevision INTEGER NOT NULL, lastPlayedAt INTEGER NOT NULL)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_music_tracks_platform_videoId_partId ON music_tracks(platform,videoId,partId)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS music_playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, createdAt INTEGER NOT NULL, revision INTEGER NOT NULL, accountId TEXT, remoteFolderId INTEGER, syncMode TEXT NOT NULL, syncStatus TEXT NOT NULL, lastSyncedAt INTEGER NOT NULL, syncError TEXT, baselineReady INTEGER NOT NULL, paused INTEGER NOT NULL)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_music_playlists_accountId_remoteFolderId ON music_playlists(accountId,remoteFolderId)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS music_playlist_entries (playlistId INTEGER NOT NULL, trackId TEXT NOT NULL, position INTEGER NOT NULL, resourceKey TEXT, hidden INTEGER NOT NULL, PRIMARY KEY(playlistId,trackId), FOREIGN KEY(playlistId) REFERENCES music_playlists(id) ON DELETE CASCADE, FOREIGN KEY(trackId) REFERENCES music_tracks(id) ON DELETE RESTRICT)""")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_music_playlist_entries_trackId ON music_playlist_entries(trackId)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS music_sync_resources (playlistId INTEGER NOT NULL, resourceKey TEXT NOT NULL, aid INTEGER NOT NULL, bvid TEXT NOT NULL, title TEXT NOT NULL, cover TEXT NOT NULL, baselinePresent INTEGER NOT NULL, desiredPresent INTEGER NOT NULL, pendingIntent INTEGER NOT NULL, revision INTEGER NOT NULL, playable INTEGER NOT NULL, PRIMARY KEY(playlistId,resourceKey), FOREIGN KEY(playlistId) REFERENCES music_playlists(id) ON DELETE CASCADE)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS music_sync_operations (id TEXT NOT NULL PRIMARY KEY, playlistId INTEGER NOT NULL, resourceKey TEXT NOT NULL, desiredPresent INTEGER NOT NULL, intentRevision INTEGER NOT NULL, state TEXT NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(playlistId) REFERENCES music_playlists(id) ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_music_sync_operations_playlistId ON music_sync_operations(playlistId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS music_subscriptions (creatorId TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, avatar TEXT NOT NULL, createdAt INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS music_queue (id INTEGER NOT NULL PRIMARY KEY, payload TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS music_listen_daily (trackId TEXT NOT NULL, dayStartMs INTEGER NOT NULL, listenedMs INTEGER NOT NULL, PRIMARY KEY(trackId,dayStartMs))")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_music_listen_daily_dayStartMs ON music_listen_daily(dayStartMs)")
    }
}


val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE music_playlists ADD COLUMN customCover TEXT")
        db.execSQL("ALTER TABLE music_playlists ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE music_playlists ADD COLUMN remoteCollection TEXT")
        db.execSQL("ALTER TABLE music_playlists ADD COLUMN remoteSeen TEXT NOT NULL DEFAULT '[]'")
    }
}
