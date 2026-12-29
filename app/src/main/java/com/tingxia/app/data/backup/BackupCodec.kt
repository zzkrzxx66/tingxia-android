package com.tingxia.app.data.backup

import com.tingxia.app.data.model.ShelfFilter
import com.tingxia.app.data.model.ShelfSort
import com.tingxia.app.data.policy.OnlineMetaSyncPolicy
import com.tingxia.app.data.repo.PlaybackErrorPolicy
import com.tingxia.app.data.repo.PreferencesSnapshot
import com.tingxia.app.data.repo.ThemeMode
import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.music.data.MusicListenDaily
import com.tingxia.app.music.data.MusicTrackEntity
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.Reader
import java.io.StringReader
import java.io.StringWriter
import java.util.Locale
import java.io.Writer as JavaWriter

object BackupCodec {
    const val CURRENT_FORMAT_VERSION = 6

    private const val MAX_JSON_DEPTH = 64
    private const val MAX_BOOKS = 10_000
    private const val MAX_CHAPTERS_TOTAL = 200_000
    private const val MAX_BOOKMARKS_TOTAL = 200_000
    private const val MAX_BOOK_LISTENING_TOTAL = 500_000
    private const val MAX_MUSIC_TRACKS = 50_000
    private const val MAX_MUSIC_PLAYLISTS = 5_000
    private const val MAX_PLAYLIST_TRACK_IDS_TOTAL = 500_000
    private const val MAX_MUSIC_LISTENING_TOTAL = 500_000
    private const val MAX_SKIP_TOKENS = 200_000

    private val DEEZER_SOURCE = Regex("deezer:[1-9][0-9]{0,18}")
    private val LRCLIB_SOURCE = Regex("lrclib:[1-9][0-9]{0,18}")
    private val SAFE_REMOTE_ID = Regex("^[0-9A-Za-z_-]{1,64}$")

    fun encode(document: BackupDocument): String {
        val sw = StringWriter()
        encode(document, sw)
        return sw.toString()
    }

    fun encode(document: BackupDocument, output: OutputStream, maxBytes: Long = Long.MAX_VALUE) {
        val bounded = if (maxBytes < Long.MAX_VALUE) {
            BackupReader.boundedOutputStream(output, maxBytes)
        } else {
            output
        }
        val writer = BufferedWriter(OutputStreamWriter(bounded, Charsets.UTF_8), 16_384)
        encode(document, writer)
        writer.flush()
    }

    fun encode(document: BackupDocument, output: JavaWriter) {
        // Mirror the cumulative budgets enforced by the streaming reader before writing any bytes.
        val books = document.books
        require(books.size <= MAX_BOOKS) { "备份书籍数量过多，最多 $MAX_BOOKS 本" }
        require(books.sumOf { it.chapters.size.toLong() } <= MAX_CHAPTERS_TOTAL) { "备份章节总数过多" }
        require(books.sumOf { it.bookmarks.size.toLong() } <= MAX_BOOKMARKS_TOTAL) { "备份书签总数过多" }
        require(books.sumOf { it.listening.size.toLong() } <= MAX_BOOK_LISTENING_TOTAL) { "备份听书记录过多" }
        require(document.music.listening.size <= MAX_MUSIC_LISTENING_TOTAL) { "备份听歌记录过多" }
        require(document.music.playlists.sumOf { it.trackIds.size.toLong() } <= MAX_PLAYLIST_TRACK_IDS_TOTAL) { "备份歌单歌曲总数过多" }
        require(document.formatVersion >= 4 || document.music.tracks.none { it.platform == "MUSICFREE" }) { "插件曲目需要 v4 备份格式" }
        require(document.formatVersion >= 5 || document.music.environment == null) { "音乐源设置需要 v5 备份格式" }
        require(document.formatVersion >= 6 || (document.music.tracks.none { it.platform == "LOCAL" } && document.music.playlists.none { it.remoteCollection != null })) { "本地音乐和歌单订阅需要 v6 备份格式" }
        val validatedMusic = if (document.formatVersion >= 3) document.music.validate() else null
        JsonStreamWriter(output).apply {
            obj {
                field("formatVersion", document.formatVersion)
                field("exportedAt", document.exportedAt)
                field("settings") { settings(document.settings) }
                if (validatedMusic != null) field("music") { music(validatedMusic) }
                field("books") {
                    array(document.books) { book(it) }
                }
            }
        }
    }

    fun decode(json: String): BackupDocument = decode(StringReader(json))

    fun decode(input: InputStream, maxBytes: Long): BackupDocument {
        val bounded = BackupReader.boundedInputStream(input, maxBytes)
        val reader = BufferedReader(InputStreamReader(bounded, Charsets.UTF_8), 16_384)
        return decode(reader)
    }

    fun decode(reader: Reader): BackupDocument {
        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader, 16_384)
        val jr = JsonStreamReader(buffered)
        var formatVersion: Int? = null
        var exportedAt: Long? = null
        var settings: PreferencesSnapshot? = null
        var music: BackupMusic? = null
        var books: List<BackupBook>? = null
        val budget = DecodeBudget()

        jr.readObject { key ->
            when (key) {
                "formatVersion" -> {
                    val v = jr.nextInt()
                    require(v in 1..CURRENT_FORMAT_VERSION) { "不支持的备份格式：$v" }
                    formatVersion = v
                }
                "exportedAt" -> exportedAt = jr.nextLong()
                "settings" -> settings = readSettings(jr)
                "music" -> music = if (jr.peekNull()) {
                    jr.nextNull()
                    null
                } else {
                    readMusic(jr, budget)
                }
                "books" -> books = readBooks(jr, budget)
                else -> jr.skipValue()
            }
        }
        jr.expectEof()

        val version = formatVersion ?: throw IllegalArgumentException("备份缺少字段：formatVersion")
        require(version in 1..CURRENT_FORMAT_VERSION) { "不支持的备份格式：$version" }
        val expAt = exportedAt ?: throw IllegalArgumentException("备份缺少字段：exportedAt")
        val resolvedSettings = settings ?: throw IllegalArgumentException("备份缺少字段：settings")
        val resolvedBooks = (books ?: throw IllegalArgumentException("备份缺少字段：books")).let { list ->
            if (version == 1) list.map(::upgradePositions) else list
        }
        val resolvedMusic = if (version >= 3 && music != null) music!! else BackupMusic()
        require(version >= 4 || resolvedMusic.tracks.none { it.platform == "MUSICFREE" }) { "插件曲目需要 v4 备份格式" }
        require(version >= 5 || resolvedMusic.environment == null) { "音乐源设置需要 v5 备份格式" }
        require(
            version >= 6 ||
                (resolvedMusic.tracks.none { it.platform == "LOCAL" } && resolvedMusic.playlists.none { it.remoteCollection != null }),
        ) { "本地音乐和歌单订阅需要 v6 备份格式" }

        return BackupDocument(
            formatVersion = version,
            exportedAt = expAt,
            settings = resolvedSettings,
            music = resolvedMusic,
            books = resolvedBooks,
        )
    }

    private class DecodeBudget {
        var books = 0
        var chapters = 0
        var bookmarks = 0
        var bookListening = 0
        var musicTracks = 0
        var musicPlaylists = 0
        var playlistTrackIds = 0
        var musicListening = 0
    }

    // ---- Streaming writers ----

    private fun JsonStreamWriter.music(music: BackupMusic) = obj {
        field("environment", music.environment)
        field("tracks") {
            array(music.tracks) { track ->
                obj {
                    field("id", track.id); field("platform", track.platform); field("videoId", track.videoId); field("partId", track.partId)
                    field("aid", track.aid); field("title", track.title); field("artist", track.artist); field("creatorId", track.creatorId)
                    field("cover", track.cover); field("durationMs", track.durationMs); field("partIndex", track.partIndex)
                    field("customTitle", track.customTitle); field("customArtist", track.customArtist); field("customCover", track.customCover)
                    field("matchedCover", track.matchedCover); field("coverSource", track.coverSource?.takeIf { DEEZER_SOURCE.matches(it) })
                    val lyricSource = track.lyricSource?.takeIf { it == "local" || it.startsWith("musicfree:") || LRCLIB_SOURCE.matches(it) }
                    field("lyricSource", lyricSource)
                    field("lyrics", track.lyrics?.takeIf { (lyricSource == "local" || lyricSource?.startsWith("musicfree:") == true) && track.manualLyrics })
                    field("manualLyrics", track.manualLyrics); field("lyricOffsetMs", track.lyricOffsetMs)
                    field("autoMatchEnabled", track.autoMatchEnabled); field("sourceRevision", track.sourceRevision)
                    field("metadataRevision", track.metadataRevision); field("lastPlayedAt", track.lastPlayedAt)
                    if (track.pluginData != null) field("pluginData", track.pluginData)
                }
            }
        }
        field("playlists") {
            array(music.playlists) { playlist ->
                obj {
                    field("name", playlist.name); field("createdAt", playlist.createdAt); field("customCover", playlist.customCover); field("sortOrder", playlist.sortOrder); field("favorite", playlist.favorite)
                    field("remoteCollection", playlist.remoteCollection); field("remoteSeen", playlist.remoteSeen); field("syncPaused", playlist.syncPaused)
                    field("trackIds") { array(playlist.trackIds) { writeValue(it) } }
                }
            }
        }
        // Older v6 readers require every row in "listening" to reference a library track.
        val ids = music.tracks.mapTo(hashSetOf()) { it.id }
        val (saved, transient) = music.listening.partition { it.trackId in ids }
        fun writeRows(name: String, rows: List<MusicListenDaily>) = field(name) {
            array(rows) { row ->
                obj {
                    field("trackId", row.trackId); field("dayStartMs", row.dayStartMs); field("listenedMs", row.listenedMs)
                }
            }
        }
        writeRows("listening", saved)
        if (transient.isNotEmpty()) writeRows("transientListening", transient)
    }

    private fun JsonStreamWriter.settings(settings: PreferencesSnapshot) = obj {
        field("themeMode", settings.themeMode.name)
        field("defaultSpeed", settings.defaultSpeed)
        field("shelfSort", settings.shelfSort.name)
        field("shelfFilter", settings.shelfFilter.name)
        field("playbackErrorPolicy", settings.playbackErrorPolicy.name)
        field("shelfListView", settings.shelfListView)
        field("readingFontSize", settings.readingFontSize)
        field("updateCheckEnabled", settings.updateCheckEnabled)
        settings.updateCheckIntervalHours?.let { field("updateCheckIntervalHours", it) }
        settings.downloadWifiOnly?.let { field("downloadWifiOnly", it) }
        settings.downloadSaveText?.let { field("downloadSaveText", it) }
        settings.musicLyricFontSize?.let { field("musicLyricFontSize", it) }
        settings.appTextScale?.let { field("appTextScale", it) }
        settings.bookAudioEnhanceMode?.let { field("bookAudioEnhanceMode", it) }
        settings.bookNavigationAutoPause?.let { field("bookNavigationAutoPause", it) }
        settings.headsetSkipSeekMode?.let { field("headsetSkipSeekMode", it) }
        settings.sleepShakeToExtend?.let { field("sleepShakeToExtend", it) }
        settings.sleepFadeOutEnabled?.let { field("sleepFadeOutEnabled", it) }
        settings.seekForwardSeconds?.let { field("seekForwardSeconds", it) }
        settings.seekBackwardSeconds?.let { field("seekBackwardSeconds", it) }
        settings.skipSilenceEnabled?.let { field("skipSilenceEnabled", it) }
        settings.smartRewindEnabled?.let { field("smartRewindEnabled", it) }
    }

    private fun JsonStreamWriter.book(book: BackupBook) = obj {
        field("title", book.title)
        field("author", book.author)
        field("rootUri", book.rootUri)
        field("totalDurationMs", book.totalDurationMs)
        field("lastPlayedAt", book.lastPlayedAt)
        field("currentChapterKey", book.currentChapterKey)
        field("currentPositionMs", book.currentPositionMs)
        field("listenedDurationMs", book.listenedDurationMs)
        field("createdAt", book.createdAt)
        field("playbackSpeed", book.playbackSpeed)
        field("autoPlayNext", book.autoPlayNext)
        field("lastScannedAt", book.lastScannedAt)
        field("skipIntroMs", book.skipIntroMs)
        field("skipOutroMs", book.skipOutroMs)
        field("coverUri", book.coverUri)
        field("coverData", book.coverData)
        field("sourceType", book.sourceType)
        field("remoteBookId", book.remoteBookId)
        field("remoteAudioBookId", book.remoteAudioBookId)
        field("remoteToneId", book.remoteToneId)
        field("description", book.description)
        field("category", book.category)
        field("wordCount", book.wordCount)
        field("metaSyncSourceId", book.metaSyncSourceId)
        field("metaSyncedAt", book.metaSyncedAt)
        field("metaSyncBackup", book.metaSyncBackup)
        field("remoteScore", book.remoteScore)
        field("remoteListenCount", book.remoteListenCount)
        field("remoteFinished", book.remoteFinished)
        field("remoteLastChapterTitle", book.remoteLastChapterTitle)
        field("remoteUpdateCheckedAt", book.remoteUpdateCheckedAt)
        field("remoteNewChapterCount", book.remoteNewChapterCount)
        field("listening") { array(book.listening) { row -> obj { field("dayStartMs", row.dayStartMs); field("listenedMs", row.listenedMs) } } }
        field("chapters") { array(book.chapters) { chapter(it) } }
        field("bookmarks") { array(book.bookmarks) { bookmark(it) } }
    }

    private fun JsonStreamWriter.chapter(chapter: BackupChapter) = obj {
        field("key", chapter.key)
        field("title", chapter.title)
        field("uri", chapter.uri)
        field("relativePath", chapter.relativePath)
        field("fileName", chapter.fileName)
        field("fileSize", chapter.fileSize)
        field("documentId", chapter.documentId)
        field("mimeType", chapter.mimeType)
        field("durationMs", chapter.durationMs)
        field("index", chapter.index)
        field("customTitle", chapter.customTitle)
        field("completionState", chapter.completionState.coerceIn(0, 2))
        field("completedAt", chapter.completedAt)
        field("remoteItemId", chapter.remoteItemId)
        field("clipStartMs", chapter.clipStartMs)
        field("clipEndMs", chapter.clipEndMs)
    }

    private fun JsonStreamWriter.bookmark(bookmark: BackupBookmark) = obj {
        field("chapterKey", bookmark.chapterKey)
        field("positionMs", bookmark.positionMs.coerceAtLeast(0L))
        field("note", bookmark.note)
        field("createdAt", bookmark.createdAt.coerceAtLeast(0L))
    }

    // ---- Streaming readers ----

    private fun readSettings(jr: JsonStreamReader): PreferencesSnapshot {
        var themeMode: String? = null
        var defaultSpeed: Double? = null
        var shelfSort: String? = null
        var shelfFilter: String? = null
        var playbackErrorPolicy: String? = null
        var shelfListView = false
        var readingFontSize: Double? = null
        var updateCheckEnabled = true
        var updateCheckIntervalHours: Int? = null
        var downloadWifiOnly: Boolean? = null
        var downloadSaveText: Boolean? = null
        var musicLyricFontSize: Double? = null
        var appTextScale: Float? = null
        var bookAudioEnhanceMode: String? = null
        var bookNavigationAutoPause: Boolean? = null
        var headsetSkipSeekMode: Boolean? = null
        var sleepShakeToExtend: Boolean? = null
        var sleepFadeOutEnabled: Boolean? = null
        var seekForwardSeconds: Int? = null
        var seekBackwardSeconds: Int? = null
        var skipSilenceEnabled: Boolean? = null
        var smartRewindEnabled: Boolean? = null

        jr.readObject { key ->
            when (key) {
                "themeMode" -> themeMode = jr.nextString()
                "defaultSpeed" -> defaultSpeed = jr.nextDouble()
                "shelfSort" -> shelfSort = jr.nextString()
                "shelfFilter" -> shelfFilter = jr.nextString()
                "playbackErrorPolicy" -> playbackErrorPolicy = jr.nextString()
                "shelfListView" -> shelfListView = jr.nextBooleanOrNull() ?: false
                "readingFontSize" -> readingFontSize = jr.nextDoubleOrNull()
                "updateCheckEnabled" -> updateCheckEnabled = jr.nextBooleanOrNull() ?: true
                "updateCheckIntervalHours" -> updateCheckIntervalHours = jr.nextIntOrNull()
                "downloadWifiOnly" -> downloadWifiOnly = jr.nextBooleanOrNull()
                "downloadSaveText" -> downloadSaveText = jr.nextBooleanOrNull()
                "musicLyricFontSize" -> musicLyricFontSize = jr.nextDoubleOrNull()
                "appTextScale" -> appTextScale = jr.nextDoubleOrNull()?.toFloat()
                "bookAudioEnhanceMode" -> bookAudioEnhanceMode = jr.nextStringOrNull()
                "bookNavigationAutoPause" -> bookNavigationAutoPause = jr.nextBooleanOrNull()
                "headsetSkipSeekMode" -> headsetSkipSeekMode = jr.nextBooleanOrNull()
                "sleepShakeToExtend" -> sleepShakeToExtend = jr.nextBooleanOrNull()
                "sleepFadeOutEnabled" -> sleepFadeOutEnabled = jr.nextBooleanOrNull()
                "seekForwardSeconds" -> seekForwardSeconds = jr.nextIntOrNull()
                "seekBackwardSeconds" -> seekBackwardSeconds = jr.nextIntOrNull()
                "skipSilenceEnabled" -> skipSilenceEnabled = jr.nextBooleanOrNull()
                "smartRewindEnabled" -> smartRewindEnabled = jr.nextBooleanOrNull()
                else -> jr.skipValue()
            }
        }

        return PreferencesSnapshot(
            themeMode = enumValue(requireField(themeMode, "themeMode"), ThemeMode.SYSTEM),
            defaultSpeed = requireField(defaultSpeed, "defaultSpeed").toFloat().coerceIn(0.25f, 4f),
            shelfSort = enumValue(requireField(shelfSort, "shelfSort"), ShelfSort.RECENT),
            shelfFilter = enumValue(requireField(shelfFilter, "shelfFilter"), ShelfFilter.ALL),
            playbackErrorPolicy = enumValue(requireField(playbackErrorPolicy, "playbackErrorPolicy"), PlaybackErrorPolicy.STOP),
            shelfListView = shelfListView,
            readingFontSize = (readingFontSize?.toFloat() ?: 17f).coerceIn(12f, 26f),
            updateCheckEnabled = updateCheckEnabled,
            updateCheckIntervalHours = updateCheckIntervalHours?.let(
                UserPreferencesRepository::sanitizeUpdateCheckIntervalHours,
            ),
            downloadWifiOnly = downloadWifiOnly,
            downloadSaveText = downloadSaveText,
            musicLyricFontSize = musicLyricFontSize?.coerceIn(18.0, 28.0)?.toInt(),
            appTextScale = appTextScale,
            bookAudioEnhanceMode = bookAudioEnhanceMode,
            bookNavigationAutoPause = bookNavigationAutoPause,
            headsetSkipSeekMode = headsetSkipSeekMode,
            sleepShakeToExtend = sleepShakeToExtend,
            sleepFadeOutEnabled = sleepFadeOutEnabled,
            seekForwardSeconds = seekForwardSeconds,
            seekBackwardSeconds = seekBackwardSeconds,
            skipSilenceEnabled = skipSilenceEnabled,
            smartRewindEnabled = smartRewindEnabled,
        )
    }

    private fun readMusic(jr: JsonStreamReader, budget: DecodeBudget): BackupMusic {
        var tracks: List<MusicTrackEntity>? = null
        var playlists: List<BackupMusicPlaylist>? = null
        var environment: String? = null
        val listening = mutableListOf<MusicListenDaily>()

        jr.readObject { key ->
            when (key) {
                "tracks" -> {
                    val list = mutableListOf<MusicTrackEntity>()
                    jr.readArray {
                        require(++budget.musicTracks <= MAX_MUSIC_TRACKS) { "音乐备份过大" }
                        list += readMusicTrack(jr)
                    }
                    tracks = list
                }
                "playlists" -> {
                    val list = mutableListOf<BackupMusicPlaylist>()
                    jr.readArray {
                        require(++budget.musicPlaylists <= MAX_MUSIC_PLAYLISTS) { "音乐备份过大" }
                        list += readMusicPlaylist(jr, budget)
                    }
                    playlists = list
                }
                "environment" -> environment = jr.nextStringOrNull()
                "listening", "transientListening" -> {
                    if (jr.peekNull()) {
                        jr.nextNull()
                    } else {
                        jr.readArray {
                            require(++budget.musicListening <= MAX_MUSIC_LISTENING_TOTAL) { "备份听歌记录过多" }
                            listening += readMusicListening(jr)
                        }
                    }
                }
                else -> jr.skipValue()
            }
        }

        return BackupMusic(
            tracks = requireField(tracks, "tracks"),
            playlists = requireField(playlists, "playlists"),
            listening = listening,
            environment = environment,
        ).validate()
    }

    private fun readMusicTrack(jr: JsonStreamReader): MusicTrackEntity {
        var id: String? = null
        var platform: String? = null
        var videoId: String? = null
        var partId: String? = null
        var aid = 0L
        var title: String? = null
        var artist = ""
        var creatorId = ""
        var cover = ""
        var durationMs = 0L
        var partIndex = 1
        var customTitle: String? = null
        var customArtist: String? = null
        var customCover: String? = null
        var matchedCover: String? = null
        var coverSource: String? = null
        var rawLyricSource: String? = null
        var rawLyrics: String? = null
        var manualLyrics = false
        var lyricOffsetMs = 0L
        var autoMatchEnabled = true
        var sourceRevision = 0L
        var metadataRevision = 0L
        var lastPlayedAt = 0L
        var pluginData: String? = null

        jr.readObject { key ->
            when (key) {
                "id" -> id = jr.nextString()
                "platform" -> platform = jr.nextString()
                "videoId" -> videoId = jr.nextString()
                "partId" -> partId = jr.nextString()
                "aid" -> aid = jr.nextLongOrNull() ?: 0L
                "title" -> title = jr.nextString()
                "artist" -> artist = jr.nextStringOrNull() ?: ""
                "creatorId" -> creatorId = jr.nextStringOrNull() ?: ""
                "cover" -> cover = jr.nextStringOrNull() ?: ""
                "durationMs" -> durationMs = jr.nextLongOrNull() ?: 0L
                "partIndex" -> partIndex = jr.nextIntOrNull() ?: 1
                "customTitle" -> customTitle = jr.nextStringOrNull()
                "customArtist" -> customArtist = jr.nextStringOrNull()
                "customCover" -> customCover = jr.nextStringOrNull()
                "matchedCover" -> matchedCover = jr.nextStringOrNull()
                "coverSource" -> coverSource = jr.nextStringOrNull()
                "lyricSource" -> rawLyricSource = jr.nextStringOrNull()
                "lyrics" -> rawLyrics = jr.nextStringOrNull()
                "manualLyrics" -> manualLyrics = jr.nextBooleanOrNull() ?: false
                "lyricOffsetMs" -> lyricOffsetMs = jr.nextLongOrNull() ?: 0L
                "autoMatchEnabled" -> autoMatchEnabled = jr.nextBooleanOrNull() ?: true
                "sourceRevision" -> sourceRevision = jr.nextLongOrNull() ?: 0L
                "metadataRevision" -> metadataRevision = jr.nextLongOrNull() ?: 0L
                "lastPlayedAt" -> lastPlayedAt = jr.nextLongOrNull() ?: 0L
                "pluginData" -> pluginData = jr.nextStringOrNull()
                else -> jr.skipValue()
            }
        }

        val validLyricSource = rawLyricSource?.takeIf {
            it == "local" || it.startsWith("musicfree:") || LRCLIB_SOURCE.matches(it)
        }
        val validLyrics = rawLyrics?.takeIf {
            (rawLyricSource == "local" || rawLyricSource?.startsWith("musicfree:") == true) && manualLyrics
        }

        return MusicTrackEntity(
            id = requireField(id, "id"),
            platform = requireField(platform, "platform"),
            videoId = requireField(videoId, "videoId"),
            partId = requireField(partId, "partId"),
            aid = aid,
            title = requireField(title, "title"),
            artist = artist,
            creatorId = creatorId,
            cover = cover.takeIf(::safeMusicCoverUrl).orEmpty(),
            durationMs = durationMs,
            partIndex = partIndex,
            customTitle = customTitle,
            customArtist = customArtist,
            customCover = customCover?.takeIf(::safeMusicCoverUrl),
            matchedCover = matchedCover?.takeIf(::safeMusicCoverUrl),
            coverSource = coverSource?.takeIf { DEEZER_SOURCE.matches(it) },
            lyricSource = validLyricSource,
            lyrics = validLyrics,
            manualLyrics = manualLyrics,
            lyricOffsetMs = lyricOffsetMs,
            autoMatchEnabled = autoMatchEnabled,
            sourceRevision = sourceRevision,
            metadataRevision = metadataRevision,
            lastPlayedAt = lastPlayedAt,
            pluginData = pluginData,
        )
    }

    private fun readMusicPlaylist(jr: JsonStreamReader, budget: DecodeBudget): BackupMusicPlaylist {
        var name: String? = null
        var createdAt: Long? = null
        var favorite = false
        var trackIds: List<String>? = null
        var customCover: String? = null
        var sortOrder = 0L
        var remoteCollection: String? = null
        var remoteSeen = "[]"
        var syncPaused = false

        jr.readObject { key ->
            when (key) {
                "name" -> name = jr.nextString()
                "createdAt" -> createdAt = jr.nextLong()
                "favorite" -> favorite = jr.nextBooleanOrNull() ?: false
                "trackIds" -> {
                    val list = mutableListOf<String>()
                    jr.readArray {
                        require(++budget.playlistTrackIds <= MAX_PLAYLIST_TRACK_IDS_TOTAL) { "备份歌单歌曲总数过多" }
                        list += jr.nextString("歌单成员格式错误")
                    }
                    trackIds = list
                }
                "customCover" -> customCover = jr.nextStringOrNull()
                "sortOrder" -> sortOrder = jr.nextLongOrNull() ?: 0L
                "remoteCollection" -> remoteCollection = jr.nextStringOrNull()
                "remoteSeen" -> remoteSeen = jr.nextStringOrNull() ?: "[]"
                "syncPaused" -> syncPaused = jr.nextBooleanOrNull() ?: false
                else -> jr.skipValue()
            }
        }

        return BackupMusicPlaylist(
            name = requireField(name, "name"),
            createdAt = requireField(createdAt, "createdAt"),
            favorite = favorite,
            trackIds = requireField(trackIds, "trackIds"),
            customCover = customCover?.takeIf(::safeMusicCoverUrl),
            sortOrder = sortOrder,
            remoteCollection = remoteCollection,
            remoteSeen = remoteSeen,
            syncPaused = syncPaused,
        )
    }

    private fun readMusicListening(jr: JsonStreamReader): MusicListenDaily {
        var trackId: String? = null
        var dayStartMs: Long? = null
        var listenedMs: Long? = null
        jr.readObject { key ->
            when (key) {
                "trackId" -> trackId = jr.nextString()
                "dayStartMs" -> dayStartMs = jr.nextLong()
                "listenedMs" -> listenedMs = jr.nextLong()
                else -> jr.skipValue()
            }
        }
        return MusicListenDaily(
            trackId = requireField(trackId, "trackId"),
            dayStartMs = requireField(dayStartMs, "dayStartMs"),
            listenedMs = requireField(listenedMs, "listenedMs"),
        )
    }

    private fun readBooks(jr: JsonStreamReader, budget: DecodeBudget): List<BackupBook> {
        val books = mutableListOf<BackupBook>()
        jr.readArray {
            require(++budget.books <= MAX_BOOKS) { "备份书籍数量过多" }
            books += readBook(jr, budget)
        }
        return books
    }

    private fun readBook(jr: JsonStreamReader, budget: DecodeBudget): BackupBook {
        var title: String? = null
        var author: String? = null
        var rootUri: String? = null
        var totalDurationMs: Long? = null
        var lastPlayedAt: Long? = null
        var currentChapterKey: String? = null
        var currentPositionMs: Long? = null
        var listenedDurationMs: Long? = null
        var createdAt: Long? = null
        var playbackSpeed: Double? = null
        var autoPlayNext = true
        var lastScannedAt = 0L
        var skipIntroMs = 0L
        var skipOutroMs = 0L
        var coverUri: String? = null
        var coverData: String? = null
        var sourceType = "LOCAL"
        var remoteBookId: String? = null
        var remoteAudioBookId: String? = null
        var remoteToneId: String? = null
        var description: String? = null
        var category: String? = null
        var wordCount = 0L
        var metaSyncSourceId: String? = null
        var metaSyncedAt = 0L
        var metaSyncBackup: String? = null
        var remoteScore: String? = null
        var remoteListenCount = 0L
        var remoteFinished: Boolean? = null
        var remoteLastChapterTitle: String? = null
        var remoteUpdateCheckedAt = 0L
        var remoteNewChapterCount = 0
        var listening: List<BackupListening> = emptyList()
        var chapters: List<BackupChapter>? = null
        var bookmarks: List<BackupBookmark>? = null

        jr.readObject { key ->
            when (key) {
                "title" -> title = jr.nextString()
                "author" -> author = jr.nextStringOrNull()
                "rootUri" -> rootUri = jr.nextString()
                "totalDurationMs" -> totalDurationMs = jr.nextLong()
                "lastPlayedAt" -> lastPlayedAt = jr.nextLong()
                "currentChapterKey" -> currentChapterKey = jr.nextStringOrNull()
                "currentPositionMs" -> currentPositionMs = jr.nextLong()
                "listenedDurationMs" -> listenedDurationMs = jr.nextLong()
                "createdAt" -> createdAt = jr.nextLong()
                "playbackSpeed" -> playbackSpeed = jr.nextDoubleOrNull()
                "autoPlayNext" -> autoPlayNext = jr.nextBooleanOrNull() ?: true
                "lastScannedAt" -> lastScannedAt = jr.nextLongOrNull() ?: 0L
                "skipIntroMs" -> skipIntroMs = jr.nextLongOrNull() ?: 0L
                "skipOutroMs" -> skipOutroMs = jr.nextLongOrNull() ?: 0L
                "coverUri" -> coverUri = jr.nextStringOrNull()
                "coverData" -> coverData = jr.nextStringOrNull()
                "sourceType" -> sourceType = jr.nextStringOrNull() ?: "LOCAL"
                "remoteBookId" -> remoteBookId = jr.nextStringOrNull()
                "remoteAudioBookId" -> remoteAudioBookId = jr.nextStringOrNull()
                "remoteToneId" -> remoteToneId = jr.nextStringOrNull()
                "description" -> description = jr.nextStringOrNull()
                "category" -> category = jr.nextStringOrNull()
                "wordCount" -> wordCount = jr.nextLongOrNull() ?: 0L
                "metaSyncSourceId" -> metaSyncSourceId = jr.nextStringOrNull()
                "metaSyncedAt" -> metaSyncedAt = jr.nextLongOrNull() ?: 0L
                "metaSyncBackup" -> metaSyncBackup = jr.nextStringOrNull()
                "remoteScore" -> remoteScore = jr.nextStringOrNull()
                "remoteListenCount" -> remoteListenCount = jr.nextLongOrNull() ?: 0L
                "remoteFinished" -> remoteFinished = jr.nextBooleanOrNull()
                "remoteLastChapterTitle" -> remoteLastChapterTitle = jr.nextStringOrNull()
                "remoteUpdateCheckedAt" -> remoteUpdateCheckedAt = jr.nextLongOrNull() ?: 0L
                "remoteNewChapterCount" -> remoteNewChapterCount = jr.nextIntOrNull() ?: 0
                "listening" -> {
                    if (jr.peekNull()) {
                        jr.nextNull()
                    } else {
                        val list = mutableListOf<BackupListening>()
                        jr.readArray {
                            require(++budget.bookListening <= MAX_BOOK_LISTENING_TOTAL) { "备份听书记录过多" }
                            list += readBookListening(jr)
                        }
                        listening = list
                    }
                }
                "chapters" -> {
                    val list = mutableListOf<BackupChapter>()
                    jr.readArray {
                        require(++budget.chapters <= MAX_CHAPTERS_TOTAL) { "备份章节总数过多" }
                        list += readChapter(jr)
                    }
                    chapters = list
                }
                "bookmarks" -> {
                    val list = mutableListOf<BackupBookmark>()
                    jr.readArray {
                        require(++budget.bookmarks <= MAX_BOOKMARKS_TOTAL) { "备份书签总数过多" }
                        list += readBookmark(jr)
                    }
                    bookmarks = list
                }
                else -> jr.skipValue()
            }
        }

        require(sourceType == "LOCAL" || sourceType == "FQNOVEL" || sourceType == "XIMALAYA") {
            "不支持的书籍来源：$sourceType"
        }
        val resolvedRootUri = requireField(rootUri, "rootUri")
        val trimmedRootUri = resolvedRootUri.trim()
        require(!trimmedRootUri.startsWith("file:", ignoreCase = true) && !trimmedRootUri.startsWith("/")) {
            "无效的书籍目录地址"
        }
        val validatedCoverUri = coverUri?.takeIf { raw ->
            val trimmed = raw.trim()
            !trimmed.startsWith("file:", ignoreCase = true) &&
                !trimmed.startsWith("/") &&
                (trimmed.startsWith("content:") || safeMusicCoverUrl(trimmed))
        }
        val validatedCoverData = coverData?.also { require(it.length <= 349528) { "备份封面过大" } }

        return BackupBook(
            title = requireField(title, "title").takeIf { it.isNotBlank() } ?: "未命名书籍",
            author = author,
            rootUri = resolvedRootUri,
            totalDurationMs = requireField(totalDurationMs, "totalDurationMs").coerceAtLeast(0L),
            lastPlayedAt = requireField(lastPlayedAt, "lastPlayedAt").coerceAtLeast(0L),
            currentChapterKey = currentChapterKey,
            currentPositionMs = requireField(currentPositionMs, "currentPositionMs").coerceAtLeast(0L),
            listenedDurationMs = requireField(listenedDurationMs, "listenedDurationMs").coerceAtLeast(0L),
            createdAt = requireField(createdAt, "createdAt").coerceAtLeast(0L),
            playbackSpeed = playbackSpeed?.toFloat()?.coerceIn(0.25f, 4f),
            autoPlayNext = autoPlayNext,
            lastScannedAt = lastScannedAt.coerceAtLeast(0L),
            skipIntroMs = skipIntroMs.coerceIn(0L, 300_000L),
            skipOutroMs = skipOutroMs.coerceIn(0L, 300_000L),
            coverUri = validatedCoverUri,
            coverData = validatedCoverData,
            sourceType = sourceType,
            remoteBookId = validateRemoteId(remoteBookId, "remoteBookId"),
            remoteAudioBookId = validateRemoteId(remoteAudioBookId, "remoteAudioBookId"),
            remoteToneId = validateRemoteId(remoteToneId, "remoteToneId"),
            description = description,
            category = category,
            wordCount = wordCount.coerceAtLeast(0L),
            metaSyncSourceId = metaSyncSourceId,
            metaSyncedAt = metaSyncedAt.coerceAtLeast(0L),
            metaSyncBackup = validateMetaSyncBackup(metaSyncBackup),
            remoteScore = remoteScore,
            remoteListenCount = remoteListenCount.coerceAtLeast(0L),
            remoteFinished = remoteFinished,
            remoteLastChapterTitle = remoteLastChapterTitle,
            remoteUpdateCheckedAt = remoteUpdateCheckedAt.coerceAtLeast(0L),
            remoteNewChapterCount = remoteNewChapterCount.coerceAtLeast(0),
            listening = listening,
            chapters = requireField(chapters, "chapters"),
            bookmarks = requireField(bookmarks, "bookmarks"),
        )
    }

    private fun readBookListening(jr: JsonStreamReader): BackupListening {
        var dayStartMs: Long? = null
        var listenedMs: Long? = null
        jr.readObject { key ->
            when (key) {
                "dayStartMs" -> dayStartMs = jr.nextLong()
                "listenedMs" -> listenedMs = jr.nextLong()
                else -> jr.skipValue()
            }
        }
        return BackupListening(
            dayStartMs = requireField(dayStartMs, "dayStartMs").coerceAtLeast(0L),
            listenedMs = requireField(listenedMs, "listenedMs").coerceIn(0L, 86_400_000L * 366L),
        )
    }

    private fun readChapter(jr: JsonStreamReader): BackupChapter {
        var key: String? = null
        var title: String? = null
        var uri: String? = null
        var relativePath: String? = null
        var fileName: String? = null
        var fileSize: Long? = null
        var documentId: String? = null
        var mimeType: String? = null
        var durationMs: Long? = null
        var index: Int? = null
        var customTitle: String? = null
        var completionState = 0
        var completedAt: Long? = null
        var remoteItemId: String? = null
        var clipStartMs: Long? = null
        var clipEndMs: Long? = null

        jr.readObject { field ->
            when (field) {
                "key" -> key = jr.nextString()
                "title" -> title = jr.nextString()
                "uri" -> uri = jr.nextString()
                "relativePath" -> relativePath = jr.nextString()
                "fileName" -> fileName = jr.nextString()
                "fileSize" -> fileSize = jr.nextLong()
                "documentId" -> documentId = jr.nextStringOrNull()
                "mimeType" -> mimeType = jr.nextStringOrNull()
                "durationMs" -> durationMs = jr.nextLong()
                "index" -> index = jr.nextInt()
                "customTitle" -> customTitle = jr.nextStringOrNull()
                "completionState" -> completionState = jr.nextIntOrNull() ?: 0
                "completedAt" -> completedAt = jr.nextLongOrNull()
                "remoteItemId" -> remoteItemId = jr.nextStringOrNull()
                "clipStartMs" -> clipStartMs = jr.nextLongOrNull()
                "clipEndMs" -> clipEndMs = jr.nextLongOrNull()
                else -> jr.skipValue()
            }
        }

        val resolvedUri = requireField(uri, "uri")
        val trimmedUri = resolvedUri.trim()
        require(!trimmedUri.startsWith("file:", ignoreCase = true) && !trimmedUri.startsWith("/")) {
            "无效的章节地址"
        }

        return BackupChapter(
            key = requireField(key, "key"),
            title = requireField(title, "title"),
            uri = resolvedUri,
            relativePath = requireField(relativePath, "relativePath"),
            fileName = requireField(fileName, "fileName"),
            fileSize = requireField(fileSize, "fileSize").coerceAtLeast(0L),
            documentId = documentId,
            mimeType = mimeType,
            durationMs = requireField(durationMs, "durationMs").coerceAtLeast(0L),
            index = requireField(index, "index").coerceAtLeast(0),
            customTitle = customTitle,
            completionState = completionState.coerceIn(0, 2),
            completedAt = completedAt?.coerceAtLeast(0L),
            remoteItemId = validateRemoteId(remoteItemId, "remoteItemId"),
            clipStartMs = clipStartMs?.coerceAtLeast(0L),
            clipEndMs = clipEndMs?.coerceAtLeast(0L),
        )
    }

    private fun readBookmark(jr: JsonStreamReader): BackupBookmark {
        var chapterKey: String? = null
        var positionMs: Long? = null
        var note: String? = null
        var createdAt: Long? = null
        jr.readObject { key ->
            when (key) {
                "chapterKey" -> chapterKey = jr.nextString()
                "positionMs" -> positionMs = jr.nextLong()
                "note" -> note = jr.nextStringOrNull()
                "createdAt" -> createdAt = jr.nextLong()
                else -> jr.skipValue()
            }
        }
        return BackupBookmark(
            chapterKey = requireField(chapterKey, "chapterKey"),
            positionMs = requireField(positionMs, "positionMs").coerceAtLeast(0L),
            note = note,
            createdAt = requireField(createdAt, "createdAt").coerceAtLeast(0L),
        )
    }

    // Version 1 stored positions relative to the effective clip window.
    private fun upgradePositions(book: BackupBook): BackupBook {
        val offsets = book.chapters.associate { chapter ->
            val clip = com.tingxia.app.player.chapterClip(chapter.durationMs, book.skipIntroMs, book.skipOutroMs, chapter.clipStartMs, chapter.clipEndMs)
            chapter.key to (clip.startMs - (chapter.clipStartMs ?: 0L))
        }
        return book.copy(
            currentPositionMs = book.currentPositionMs + if (book.lastPlayedAt > 0L) offsets[book.currentChapterKey].orEmptyOffset() else 0L,
            bookmarks = book.bookmarks.map { it.copy(positionMs = it.positionMs + offsets[it.chapterKey].orEmptyOffset()) },
            chapters = if (book.sourceType == "FQNOVEL" && (book.skipIntroMs > 0L || book.skipOutroMs > 0L)) book.chapters.map { it.copy(durationMs = 0L) } else book.chapters,
            totalDurationMs = if (book.sourceType == "FQNOVEL" && (book.skipIntroMs > 0L || book.skipOutroMs > 0L)) 0L else book.totalDurationMs,
        )
    }

    private fun Long?.orEmptyOffset() = this ?: 0L

    private fun safeMusicCoverUrl(value: String): Boolean =
        com.tingxia.app.music.provider.MusicMetadataProvider.safeCoverUrl(value)

    private fun validateRemoteId(value: String?, field: String): String? =
        value?.takeIf { it.isNotBlank() }?.also {
            require(SAFE_REMOTE_ID.matches(it)) { "备份字段格式无效：$field" }
        }

    internal fun sanitizeMetaSyncBackupForExport(value: String?): String? {
        if (value == null) return null
        val parsed = OnlineMetaSyncPolicy.decode(value) ?: return value
        val cover = parsed.coverPath ?: return value
        val trimmed = cover.trim()
        val portable = !trimmed.startsWith("file:", ignoreCase = true) &&
            !trimmed.startsWith("/") &&
            (trimmed.startsWith("content:") || safeMusicCoverUrl(trimmed))
        return if (portable) value else OnlineMetaSyncPolicy.encode(parsed.copy(coverPath = null))
    }

    private fun validateMetaSyncBackup(value: String?): String? {
        if (value == null) return null
        val parsed = OnlineMetaSyncPolicy.decode(value)
        if (parsed != null) {
            val cover = parsed.coverPath
            if (cover != null) {
                val trimmed = cover.trim()
                require(
                    !trimmed.startsWith("file:", ignoreCase = true) &&
                        !trimmed.startsWith("/") &&
                        (trimmed.startsWith("content:") || safeMusicCoverUrl(trimmed)),
                ) { "备份同步快照包含无效封面路径" }
            }
        } else {
            val hasUnsafeCover = value.lineSequence().any { line ->
                val parts = line.split('\t')
                if (parts.size >= 2 && parts[0].trim() == "cover") {
                    val raw = parts[1].removePrefix("!").trim()
                    raw.startsWith("/") || raw.startsWith("file:", ignoreCase = true)
                } else {
                    false
                }
            }
            require(!hasUnsafeCover) { "备份同步快照包含无效封面路径" }
        }
        return value
    }

    private fun <T> requireField(value: T?, name: String): T =
        value ?: throw IllegalArgumentException("备份缺少字段：$name")

    private inline fun <reified T : Enum<T>> enumValue(value: String, fallback: T): T =
        runCatching { enumValueOf<T>(value) }.getOrDefault(fallback)

    // ---- Pure JVM Streaming JSON Writer ----

    private class JsonStreamWriter(private val out: JavaWriter) {
        private var needsComma = false

        fun obj(block: JsonStreamWriter.() -> Unit) {
            out.write('{'.code)
            val previous = needsComma
            needsComma = false
            block()
            needsComma = previous
            out.write('}'.code)
        }

        fun <T> array(values: List<T>, block: JsonStreamWriter.(T) -> Unit) {
            out.write('['.code)
            values.forEachIndexed { index, item ->
                if (index > 0) out.write(','.code)
                block(item)
            }
            out.write(']'.code)
        }

        fun field(name: String, value: Any?) {
            if (needsComma) out.write(','.code) else needsComma = true
            string(name)
            out.write(':'.code)
            writeValue(value)
        }

        fun field(name: String, block: JsonStreamWriter.() -> Unit) {
            if (needsComma) out.write(','.code) else needsComma = true
            string(name)
            out.write(':'.code)
            block()
        }

        fun writeValue(value: Any?) = when (value) {
            null -> out.write("null")
            is String -> string(value)
            is Boolean -> out.write(if (value) "true" else "false")
            is Int -> out.write(value.toString())
            is Long -> out.write(value.toString())
            is Float -> {
                require(value.isFinite()) { "备份字段包含无效浮点数" }
                out.write(value.toString())
            }
            is Double -> {
                require(value.isFinite()) { "备份字段包含无效浮点数" }
                out.write(value.toString())
            }
            else -> throw IllegalArgumentException("不支持的备份字段类型")
        }

        private fun string(value: String) {
            out.write('"'.code)
            for (i in 0 until value.length) {
                when (val ch = value[i]) {
                    '\\' -> out.write("\\\\")
                    '"' -> out.write("\\\"")
                    '\b' -> out.write("\\b")
                    '\u000C' -> out.write("\\f")
                    '\n' -> out.write("\\n")
                    '\r' -> out.write("\\r")
                    '\t' -> out.write("\\t")
                    in '\u0000'..'\u001f' -> out.write(String.format(Locale.ROOT, "\\u%04x", ch.code))
                    else -> out.write(ch.code)
                }
            }
            out.write('"'.code)
        }
    }

    // ---- Pure JVM Streaming JSON Reader ----

    private class JsonStreamReader(private val input: BufferedReader) {
        private var pushed = -2 // -2 = empty, -1 = EOF, >= 0 = char code
        private var depth = 0
        private var skippedTokens = 0

        private fun readChar(): Int {
            if (pushed != -2) {
                val c = pushed
                pushed = -2
                return c
            }
            return input.read()
        }

        private fun peekChar(): Int {
            if (pushed == -2) {
                pushed = input.read()
            }
            return pushed
        }

        private fun skipWhitespace(): Int {
            while (true) {
                val c = peekChar()
                if (c < 0) return -1
                if (c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code) {
                    readChar()
                } else {
                    return c
                }
            }
        }

        private fun enterContainer() {
            require(++depth <= MAX_JSON_DEPTH) { "备份 JSON 嵌套过深" }
        }

        private fun leaveContainer() {
            depth--
        }

        fun expectEof() {
            val c = skipWhitespace()
            require(c == -1) { "备份 JSON 尾部包含无效内容" }
        }

        fun peekNull(): Boolean = skipWhitespace() == 'n'.code

        fun nextNull() {
            require(skipWhitespace() == 'n'.code) { "备份 JSON 字段类型错误" }
            expectLiteral("null")
        }

        fun readObject(onField: (String) -> Unit) {
            require(skipWhitespace() == '{'.code) { "备份对象格式错误" }
            enterContainer()
            try {
                readChar() // consume '{'
                if (skipWhitespace() == '}'.code) {
                    readChar()
                    return
                }
                while (true) {
                    val key = nextString("备份 JSON 键名无效")
                    require(skipWhitespace() == ':'.code) { "备份 JSON 缺少冒号" }
                    readChar()
                    onField(key)
                    val next = skipWhitespace()
                    if (next == '}'.code) {
                        readChar()
                        return
                    }
                    require(next == ','.code) { "备份 JSON 缺少逗号" }
                    readChar()
                }
            } finally {
                leaveContainer()
            }
        }

        fun readArray(onElement: () -> Unit) {
            require(skipWhitespace() == '['.code) { "备份 JSON 数组格式错误" }
            enterContainer()
            try {
                readChar() // consume '['
                if (skipWhitespace() == ']'.code) {
                    readChar()
                    return
                }
                while (true) {
                    onElement()
                    val next = skipWhitespace()
                    if (next == ']'.code) {
                        readChar()
                        return
                    }
                    require(next == ','.code) { "备份 JSON 数组缺少逗号" }
                    readChar()
                }
            } finally {
                leaveContainer()
            }
        }

        fun nextString(errorMessage: String = "备份 JSON 字符串无效"): String {
            require(skipWhitespace() == '"'.code) { errorMessage }
            readChar() // consume opening '"'
            val sb = StringBuilder()
            while (true) {
                val c = readChar()
                require(c >= 0) { "备份 JSON 字符串意外结束" }
                when (c) {
                    '"'.code -> return sb.toString()
                    '\\'.code -> {
                        val esc = readChar()
                        require(esc >= 0) { "备份 JSON 转义无效" }
                        when (esc) {
                            '"'.code, '\\'.code, '/'.code -> sb.append(esc.toChar())
                            'b'.code -> sb.append('\b')
                            'f'.code -> sb.append('\u000C')
                            'n'.code -> sb.append('\n')
                            'r'.code -> sb.append('\r')
                            't'.code -> sb.append('\t')
                            'u'.code -> {
                                var code = 0
                                repeat(4) {
                                    val h = readChar()
                                    val d = when (h) {
                                        in '0'.code..'9'.code -> h - '0'.code
                                        in 'a'.code..'f'.code -> h - 'a'.code + 10
                                        in 'A'.code..'F'.code -> h - 'A'.code + 10
                                        else -> throw IllegalArgumentException("备份 JSON Unicode 转义无效")
                                    }
                                    code = (code shl 4) or d
                                }
                                sb.append(code.toChar())
                            }
                            else -> throw IllegalArgumentException("备份 JSON 转义无效")
                        }
                    }
                    else -> sb.append(c.toChar())
                }
            }
        }

        fun nextStringOrNull(): String? = when (skipWhitespace()) {
            'n'.code -> {
                expectLiteral("null")
                null
            }
            '"'.code -> nextString()
            else -> throw IllegalArgumentException("备份 JSON 字段类型错误")
        }

        fun nextBoolean(): Boolean = when (skipWhitespace()) {
            't'.code -> {
                expectLiteral("true")
                true
            }
            'f'.code -> {
                expectLiteral("false")
                false
            }
            else -> throw IllegalArgumentException("备份 JSON 布尔值无效")
        }

        fun nextBooleanOrNull(): Boolean? = when (skipWhitespace()) {
            'n'.code -> {
                expectLiteral("null")
                null
            }
            't'.code -> {
                expectLiteral("true")
                true
            }
            'f'.code -> {
                expectLiteral("false")
                false
            }
            else -> throw IllegalArgumentException("备份 JSON 字段类型错误")
        }

        private fun readRawNumber(): String {
            val first = skipWhitespace()
            require(first == '-'.code || first in '0'.code..'9'.code) { "备份 JSON 数字无效" }
            val sb = StringBuilder(24)
            if (first == '-'.code) {
                sb.append(readChar().toChar())
            }
            var digits = 0
            while (peekChar() in '0'.code..'9'.code) {
                sb.append(readChar().toChar())
                digits++
                require(sb.length <= 64) { "备份 JSON 数字过长" }
            }
            require(digits > 0) { "备份 JSON 数字无效" }
            if (peekChar() == '.'.code) {
                sb.append(readChar().toChar())
                var frac = 0
                while (peekChar() in '0'.code..'9'.code) {
                    sb.append(readChar().toChar())
                    frac++
                    require(sb.length <= 64) { "备份 JSON 数字过长" }
                }
                require(frac > 0) { "备份 JSON 数字无效" }
            }
            if (peekChar() == 'e'.code || peekChar() == 'E'.code) {
                sb.append(readChar().toChar())
                if (peekChar() == '+'.code || peekChar() == '-'.code) {
                    sb.append(readChar().toChar())
                }
                var exp = 0
                while (peekChar() in '0'.code..'9'.code) {
                    sb.append(readChar().toChar())
                    exp++
                    require(sb.length <= 64) { "备份 JSON 数字过长" }
                }
                require(exp > 0) { "备份 JSON 数字无效" }
            }
            return sb.toString()
        }

        fun nextLong(): Long {
            val raw = readRawNumber()
            if ('.' !in raw && 'e' !in raw && 'E' !in raw) {
                return raw.toLongOrNull() ?: throw IllegalArgumentException("备份 JSON 数字超出范围")
            }
            val parsed = raw.toDoubleOrNull() ?: throw IllegalArgumentException("备份 JSON 数字无效")
            require(parsed.isFinite()) { "备份 JSON 数字超出范围" }
            return parsed.toLong()
        }

        fun nextLongOrNull(): Long? = when (skipWhitespace()) {
            'n'.code -> {
                expectLiteral("null")
                null
            }
            else -> nextLong()
        }

        fun nextInt(): Int = nextLong().toInt()

        fun nextIntOrNull(): Int? = nextLongOrNull()?.toInt()

        fun nextDouble(): Double {
            val raw = readRawNumber()
            val parsed = raw.toDoubleOrNull() ?: throw IllegalArgumentException("备份 JSON 数字无效")
            require(parsed.isFinite()) { "备份 JSON 数字超出范围" }
            return parsed
        }

        fun nextDoubleOrNull(): Double? = when (skipWhitespace()) {
            'n'.code -> {
                expectLiteral("null")
                null
            }
            else -> nextDouble()
        }

        fun skipValue() {
            require(++skippedTokens <= MAX_SKIP_TOKENS) { "备份 JSON 结构过于复杂" }
            when (skipWhitespace()) {
                '{'.code -> readObject { skipValue() }
                '['.code -> readArray { skipValue() }
                '"'.code -> nextString()
                't'.code -> expectLiteral("true")
                'f'.code -> expectLiteral("false")
                'n'.code -> expectLiteral("null")
                '-'.code, in '0'.code..'9'.code -> {
                    val raw = readRawNumber()
                    if ('.' in raw || 'e' in raw || 'E' in raw) {
                        val d = raw.toDoubleOrNull() ?: throw IllegalArgumentException("备份 JSON 数字无效")
                        require(d.isFinite()) { "备份 JSON 数字超出范围" }
                    }
                }
                else -> throw IllegalArgumentException("备份 JSON 字段无效")
            }
        }

        private fun expectLiteral(expected: String) {
            for (i in 0 until expected.length) {
                val c = readChar()
                require(c == expected[i].code) { "备份 JSON 字面量无效" }
            }
        }
    }
}
