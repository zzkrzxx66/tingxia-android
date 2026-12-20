package com.tingxia.app.music.provider

import android.content.Context
import android.net.Uri
import com.tingxia.app.music.model.*
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.marckuku.listentime.core.model.MusicItem as PluginSong
import io.github.marckuku.listentime.core.plugin.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

const val MUSICFREE_COMMON_SUBSCRIPTION = "https://hebijunge.github.io/musicfree-plugins/sub/padao/main.json"

data class BuiltinSourceState(val installing: Boolean = false, val done: Int = 0,
    val total: Int = 0, val error: String? = null, val installed: Boolean = false)

@Singleton
class MusicPluginRepository private constructor(
    private val context: Context,
    val health: com.tingxia.app.music.health.MusicSourceHealthStore?,
    allowLoopback: Boolean,
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        health: com.tingxia.app.music.health.MusicSourceHealthStore? = null,
    ) : this(context, health, allowLoopback = false)

    // Plugin requests have their own client and cookie store, separate from platform accounts.
    val manager = PluginManager(context, OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS).build(), allowLoopback = allowLoopback)
    val catalog = MusicCatalog(manager)
    private val sources = MusicSources(context, manager)
    val lyrics = MusicLyrics(context, manager, allowLoopback = allowLoopback)
    val plugins = manager.plugins
    private val seedLock = Mutex()
    private val seedPreferences = context.getSharedPreferences("builtin-music-sources", Context.MODE_PRIVATE)
    private var seedAttempted = false
    private val builtin = MutableStateFlow(BuiltinSourceState(installed = seedPreferences.getBoolean("common-v1", false)))
    val builtinState = builtin.asStateFlow()

    suspend fun start() = manager.start()

    suspend fun ensureBuiltinSubscription(retry: Boolean = false) = seedBuiltinSubscription(MUSICFREE_COMMON_SUBSCRIPTION, retry)

    /** Seed once, so later removal or disabling of sources remains the user's choice. */
    internal suspend fun seedBuiltinSubscription(url: String, retry: Boolean = false) = withContext(Dispatchers.IO) {
        seedLock.withLock {
            start()
            if (seedPreferences.getBoolean("common-v1", false) || (seedAttempted && !retry)) return@withLock
            seedAttempted = true
            builtin.value = BuiltinSourceState(installing = true)
            try {
                if (manager.subscriptions.value.none { it.url == url }) {
                    manager.setSubscriptions(manager.subscriptions.value + PluginSubscription("内置常用音乐源", url))
                }
                val results = manager.installLink(url, InstallProgress { done, total, _ ->
                    builtin.value = builtin.value.copy(done = done, total = total)
                })
                val failed = results.count { it is InstallResult.Failed }
                if (results.isNotEmpty() && failed == 0) {
                    check(seedPreferences.edit().putBoolean("common-v1", true).commit())
                    builtin.value = builtin.value.copy(installing = false, installed = true)
                } else {
                    val subscriptionFailed = results.size == 1 &&
                        results.single().let { it is InstallResult.Failed && it.source == url }
                    builtin.value = builtin.value.copy(installing = false, error =
                        when {
                            results.isEmpty() -> "内置订阅未返回音乐源，请稍后重试"
                            subscriptionFailed -> "内置订阅下载失败，请检查网络或代理后重试"
                            else -> "$failed 个内置音乐源安装失败，可重试或在管理页更新订阅"
                        })
                }
            } catch (cancelled: CancellationException) {
                seedAttempted = false
                builtin.value = builtin.value.copy(installing = false)
                throw cancelled
            } catch (_: Exception) {
                builtin.value = builtin.value.copy(installing = false, error = "内置音乐源安装未完成，请检查网络后重试")
            }
        }
    }

    suspend fun importFile(uri: Uri, progress: InstallProgress = InstallProgress.None): List<InstallResult> = withContext(Dispatchers.IO) {
        start()
        val data = context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= 8 * 1024 * 1024) { "插件文件不能超过 8 MB" }
                output.write(buffer, 0, count)
            }
            output.toByteArray().toString(Charsets.UTF_8)
        } ?: error("无法读取插件文件")
        manager.installFiles(listOf("导入的插件.js" to data), progress)
    }

    suspend fun search(platform: String, query: String, page: Int): MusicPage = measure(platform, "search") { pluginCall {
        start()
        requireEnabled(platform)
        val result = catalog.search(platform, query, page, SearchType.Music)
        MusicPage(result.items.filterIsInstance<PluginSong>().map(::fromPlugin),
            if (result.isEnd) null else page + 1)
    } }

    suspend fun qualityInfo(item: MusicItem): MusicItem = pluginCall {
        start()
        requireEnabled(item.partId)
        catalog.musicInfo(toPlugin(item))?.let(::fromPlugin) ?: item
    }

    /** Uses the dedicated playback QuickJS host so playback quality enrichment never queues behind search. */
    suspend fun playbackQualityInfo(item: MusicItem): MusicItem = pluginCall {
        start()
        requireEnabled(item.partId)
        catalog.playbackMusicInfo(toPlugin(item))?.let(::fromPlugin) ?: item
    }

    fun clearLyricCache(item: MusicItem) {
        if (item.platform != MusicPlatform.MUSICFREE) return
        runCatching { lyrics.clearCache(toPlugin(item)) }
    }

    suspend fun resolve(
        item: MusicItem,
        quality: String,
        retryOnFailure: Boolean = true,
    ): ResolvedMusicAudio {
        var activePlatform = resolveHealthPlatform(item.partId)
        var recordedAny = false
        return try {
            pluginCall {
                start()
                requireEnabled(item.partId)
                val source = sources.mediaSource(
                    song = toPlugin(item),
                    quality = quality,
                    refresh = true,
                    retryOnFailure = retryOnFailure,
                    onStart = { platform -> activePlatform = platform },
                    onAttempt = { platform, success, errorMessage ->
                        activePlatform = platform
                        recordedAny = true
                        runCatching { health?.record(platform, "resolve", success, errorMessage) }
                    },
                ) ?: throw MusicException(MusicFailure.UNAVAILABLE, "插件没有返回可播放的音源，可尝试切换音质")
                ResolvedMusicAudio(source.url, null, source.headers, requestedQuality = quality)
            }
        } catch (cancel: CancellationException) {
            if (cancel is kotlinx.coroutines.TimeoutCancellationException && !recordedAny) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    runCatching { health?.record(activePlatform, "resolve", false, "音乐源响应超时") }
                }
            }
            throw cancel
        } catch (error: Exception) {
            if (!recordedAny) {
                runCatching {
                    health?.record(
                        activePlatform,
                        "resolve",
                        false,
                        if (error is java.io.IOException && error !is MusicException) "网络或音源响应异常" else "音乐源调用失败",
                    )
                }
            }
            throw error
        }
    }

    private fun resolveHealthPlatform(platform: String): String {
        val installed = plugins.value.orEmpty()
        val own = installed.firstOrNull { it.platform == platform } ?: return platform
        val alt = own.meta.alternative?.let { name ->
            installed.firstOrNull { it.platform == name && it.enabled && "getMediaSource" in it.info.methods }
        }
        return alt?.platform ?: platform
    }

    suspend fun <T> measure(platform: String, operation: String, block: suspend () -> T): T {
        try {
            val value = block()
            runCatching { health?.record(platform, operation, true) }
            return value
        } catch (cancel: CancellationException) {
            if (cancel is kotlinx.coroutines.TimeoutCancellationException) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { health?.record(platform, operation, false, "音乐源响应超时") }
            }
            throw cancel
        }
        catch (error: Exception) {
            runCatching { health?.record(platform, operation, false, if (error is java.io.IOException) "网络或音源响应异常" else "音乐源调用失败") }
            throw error
        }
    }

    suspend fun lyric(item: MusicItem): String? = pluginCall {
        start()
        requireEnabled(item.partId)
        lyrics.lyric(toPlugin(item))?.let { source ->
            com.tingxia.app.music.lyrics.mergePluginLyrics(source.rawLrc, source.translation)
        }
    }

    private fun requireEnabled(platform: String) {
        if (plugins.value.orEmpty().none { it.platform == platform && it.enabled }) {
            throw MusicException(MusicFailure.UNAVAILABLE, "请先安装并启用「$platform」插件")
        }
    }

    private suspend fun <T> pluginCall(block: suspend () -> T): T = try {
        withContext(Dispatchers.IO) { block() }
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (failure: MusicException) { throw failure }
    catch (failure: Exception) {
        throw MusicException(MusicFailure.UNAVAILABLE, "音乐插件暂时不可用，请检查插件设置或更新后重试",
            failure.javaClass.simpleName).also { it.initCause(failure) }
    }

    companion object {
        internal fun forLoopbackTesting(
            context: Context,
            health: com.tingxia.app.music.health.MusicSourceHealthStore? = null,
        ): MusicPluginRepository = MusicPluginRepository(context, health, allowLoopback = true)

        fun fromPlugin(song: PluginSong): MusicItem = MusicItem(
            platform = MusicPlatform.MUSICFREE, videoId = song.id, partId = song.platform,
            title = song.title.ifBlank { "未命名歌曲" }, artist = song.artist,
            cover = song.artwork.orEmpty().secureMusicArtworkUrl(),
            durationMs = (song.durationSeconds.takeIf { it.isFinite() } ?: 0.0)
                .coerceIn(0.0, 86400.0).times(1000).toLong(),
            pluginData = song.raw.toString(),
        ).also(MusicIdentity::validate)

        fun toPlugin(item: MusicItem): PluginSong {
            MusicIdentity.validate(item)
            require(item.platform == MusicPlatform.MUSICFREE)
            return requireNotNull(PluginSong.from(Json.parseToJsonElement(item.pluginData!!).jsonObject, item.partId))
        }
    }
}
