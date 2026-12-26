package com.tingxia.app.music.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.tingxia.app.music.model.MusicItem
import com.tingxia.app.music.model.MusicPlatform
import com.tingxia.app.music.model.ResolvedMusicAudio
import com.tingxia.app.player.isMusicMediaId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import javax.inject.Inject
import javax.inject.Singleton

data class MusicResumeSnapshot(val item: MusicItem, val positionMs: Long, val active: Boolean = true)

/** Stable identity and metadata only; no media URL, cookies or request headers. */
object MusicResumeCodec {
    fun encode(snapshot: MusicResumeSnapshot): String = JSONObject().apply {
        put("version", 1); put("active", snapshot.active); put("positionMs", snapshot.positionMs.coerceAtLeast(0))
        val item = snapshot.item
        put("platform", item.platform.name); put("videoId", item.videoId); put("partId", item.partId)
        put("aid", item.aid); put("title", item.title); put("artist", item.artist)
        put("creatorId", item.creatorId); put("cover", item.cover)
        put("durationMs", item.durationMs); put("partIndex", item.partIndex)
        item.pluginData?.let { put("pluginData", it) }
    }.toString()

    fun decode(value: String): MusicResumeSnapshot {
        val json = JSONObject(value)
        require(json.getInt("version") == 1)
        val platform = MusicPlatform.valueOf(json.getString("platform"))
        val videoId = json.getString("videoId")
        require(when (platform) {
            MusicPlatform.LOCAL -> Regex("[a-f0-9]{64}").matches(videoId)
            MusicPlatform.BILIBILI -> Regex("BV[0-9A-Za-z]{10}").matches(videoId)
            MusicPlatform.YOUTUBE -> Regex("[A-Za-z0-9_-]{11}").matches(videoId)
            MusicPlatform.MUSICFREE -> videoId.isNotBlank()
        })
        val partId = json.getString("partId")
        if (platform == MusicPlatform.BILIBILI) require(partId.toLongOrNull()?.let { it > 0 } == true)
        val item = MusicItem(
            platform, videoId, partId, json.getLong("aid"), json.getString("title"),
            json.getString("artist"), json.getString("creatorId"), json.getString("cover"),
            json.getLong("durationMs").coerceAtLeast(0), json.getInt("partIndex").coerceAtLeast(1),
            json.optString("pluginData").takeIf { it.isNotEmpty() },
        )
        com.tingxia.app.music.model.MusicIdentity.validate(item)
        return MusicResumeSnapshot(item, json.getLong("positionMs").coerceAtLeast(0), json.getBoolean("active"))
    }
}

object MusicMediaItems {
    private const val ITEM = "tingxia.music.item"

    internal fun artworkUri(item: MusicItem, context: Context? = null): Uri? {
        val cover = item.cover.trim()
        if (cover.isEmpty()) return null
        if (cover.startsWith("https://", ignoreCase = true) || cover.startsWith("http://", ignoreCase = true)) {
            val parsed = cover.toHttpUrlOrNull() ?: return null
            if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
            return Uri.parse(cover)
        }
        if (item.platform == MusicPlatform.LOCAL) {
            if (cover.startsWith("content://", ignoreCase = true)) {
                return Uri.parse(cover)
            }
            if (cover.startsWith("file://", ignoreCase = true)) {
                val path = Uri.parse(cover).path ?: return null
                if (".." in path) return null
                val file = File(path)
                if (file.name == "${item.videoId}.cover" && file.parentFile?.name == "local-music") {
                    if (context != null && file.isFile) {
                        runCatching {
                            FileProvider.getUriForFile(context, "${context.packageName}.music-files", file)
                        }.getOrNull()?.let { return it }
                    }
                    return Uri.parse(cover)
                }
            }
        }
        return null
    }

    fun create(item: MusicItem, audio: ResolvedMusicAudio, entryId: String, context: Context? = null): MediaItem {
        require(isMusicMediaId(entryId))
        return MediaItem.Builder().setMediaId(entryId).setUri(audio.url).setMimeType(audio.mimeType)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).setArtist(item.artist)
                .setArtworkUri(artworkUri(item, context))
                .setExtras(Bundle().apply { putString(ITEM, MusicResumeCodec.encode(MusicResumeSnapshot(item, 0))) })
                .build()).build()
    }

    fun create(entry: MusicQueueEntry, context: Context? = null): MediaItem = MediaItem.Builder()
        .setMediaId(entry.id).setUri("tingxia-music://queue/${entry.id.removePrefix("music:")}")
        .setMediaMetadata(MediaMetadata.Builder().setTitle(entry.item.title).setArtist(entry.item.artist)
            .setArtworkUri(artworkUri(entry.item, context))
            .setExtras(Bundle().apply { putString(ITEM, MusicResumeCodec.encode(MusicResumeSnapshot(entry.item, 0))) })
            .build()).build()

    fun item(media: MediaItem?): MusicItem? {
        if (!isMusicMediaId(media?.mediaId)) return null
        val value = media?.mediaMetadata?.extras?.getString(ITEM) ?: return null
        return runCatching { MusicResumeCodec.decode(value).item }.getOrNull()
    }
}

data class MusicPlaybackState(
    val item: MusicItem? = null,
    val hasMedia: Boolean = false,
    val isPreparing: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val bufferedMs: Long = 0,
    val durationMs: Long = 0,
    val message: String = "选择歌曲开始播放",
    val error: String? = null,
    val requestedQuality: String? = null,
    val actualAudioFormat: String? = null,
    val qualitySwitching: Boolean = false,
    val qualityError: String? = null,
    val queue: List<MusicQueueEntry> = emptyList(),
    val currentId: String? = null,
    val repeatMode: Int = 0,
    val shuffleEnabled: Boolean = false,
    val canPrevious: Boolean = false,
    val canNext: Boolean = false,
)

/** UI observes this store; the single PlaybackService owns the player and all playback work. */
@Singleton
class MusicPlaybackStore @Inject constructor() {
    private val current = MutableStateFlow(MusicPlaybackState())
    val state = current.asStateFlow()
    private val lines = MutableStateFlow("")
    val report = lines.asStateFlow()
    private val createdAt = SystemClock.elapsedRealtime()
    private var traceId = ""
    private var traceStarted = 0L
    private val sourceQualities = linkedMapOf<Pair<String, Uri?>, String>()
    private var selectedSource: Pair<String, Uri?>? = null
    private val stagedPayloads = ConcurrentHashMap<String, List<MusicItem>>()
    private val stagedOrder = ConcurrentLinkedQueue<String>()

    /**
     * Stages transient playback payloads in-process and hands off only a compact token via MediaSession
     * extras, avoiding Binder TransactionTooLargeException on 500-song playlists with plugin metadata.
     */
    internal fun stageItems(items: List<MusicItem>): String {
        val token = UUID.randomUUID().toString()
        stagedPayloads[token] = items
        stagedOrder.add(token)
        while (stagedOrder.size > MAX_STAGED_PAYLOADS) {
            stagedOrder.poll()?.let(stagedPayloads::remove)
        }
        return token
    }

    internal fun takeItems(token: String): List<MusicItem>? = stagedPayloads.remove(token)

    internal fun discardItems(token: String) {
        stagedPayloads.remove(token)
    }

    private fun sourceKey(media: MediaItem) = media.mediaId to media.localConfiguration?.uri
    internal fun activateSource(media: MediaItem?) { selectedSource = media?.let(::sourceKey) }
    internal fun resolvedQuality(media: MediaItem?): String? = media?.let { sourceQualities[sourceKey(it)] }
    internal fun sourceResolved(media: MediaItem, quality: String) {
        val key = sourceKey(media)
        sourceQualities.remove(key)
        sourceQualities[key] = quality
        while (sourceQualities.size > MusicQueueSnapshot.MAX_ENTRIES * 2) sourceQualities.remove(sourceQualities.keys.first())
        // Standalone source consumers can supply currentId without a coordinator/source selection.
        if (selectedSource == key || selectedSource == null) update { state ->
            if (state.currentId == media.mediaId && !state.qualitySwitching) state.copy(requestedQuality = quality) else state
        }
    }
    internal fun clearSourceQualities() { sourceQualities.clear(); selectedSource = null }

    fun update(transform: (MusicPlaybackState) -> MusicPlaybackState) { current.value = transform(current.value) }
    fun beginTrace(id: String) { traceId = id; traceStarted = SystemClock.elapsedRealtime() }
    fun trace(id: String, message: String, eventAt: Long = SystemClock.elapsedRealtime()) {
        if (id == traceId) record("$message · 累计 ${eventAt - traceStarted} ms", eventAt)
    }
    fun record(message: String, eventAt: Long = SystemClock.elapsedRealtime()) {
        val entry = "${(eventAt - createdAt) / 1000}s · $message"
        lines.update { existing ->
            (existing.lineSequence().filter { it.isNotBlank() }.toList() + entry).takeLast(100).joinToString("\n")
        }
    }

    private companion object {
        const val MAX_STAGED_PAYLOADS = 16
    }
}
