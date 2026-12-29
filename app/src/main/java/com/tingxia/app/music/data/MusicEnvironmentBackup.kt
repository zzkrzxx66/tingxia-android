package com.tingxia.app.music.data

import android.content.Context
import com.tingxia.app.music.download.MusicDownloadRepository
import com.tingxia.app.music.provider.MusicPluginRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.marckuku.listentime.core.plugin.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The installed music environment, including local plugin files, follows a user-initiated backup. */
@Singleton
class MusicEnvironmentBackup @Inject constructor(@ApplicationContext private val context: Context,
    private val plugins: MusicPluginRepository, private val catalog: MusicCatalogStore,
    private val downloads: MusicDownloadRepository, private val preferences: com.tingxia.app.data.repo.MediaPreferencesRepository, private val audio: com.tingxia.app.music.audio.MusicAudioSettings) {
    suspend fun export(): String = withContext(Dispatchers.IO) {
        plugins.start(); catalog.start(); downloads.start()
        val folder = File(context.filesDir, "plugins").canonicalFile
        buildJsonObject {
            put("version", 2)
            put("audio", audio.export())
            put("plugins", JsonArray(plugins.plugins.value.orEmpty().map { plugin -> buildJsonObject {
                val file = File(folder, plugin.file).canonicalFile
                require(file.parentFile == folder && file.length() <= 8 * 1024 * 1024)
                put("platform", plugin.platform); put("file", plugin.file); put("code", file.readText())
                put("enabled", plugin.enabled); put("alternative", plugin.meta.alternative?.let(::JsonPrimitive) ?: JsonNull)
                put("variables", JsonObject(plugin.meta.variables.mapValues { JsonPrimitive(it.value) }))
            } }))
            put("subscriptions", JsonArray(plugins.manager.subscriptions.value.map { buildJsonObject { put("name", it.name); put("url", it.url) } }))
            put("favorites", JsonArray(catalog.favorites.value.map { it.toJson() }))
            put("cellularQuality", preferences.cellularPluginQuality.value)
            put("playQuality", preferences.pluginQuality.value); put("downloadQuality", downloads.quality.value)
            put("wifiOnly", downloads.wifiOnly.value); put("cacheLimit", downloads.audio.limit)
            put("builtinSeeded", context.getSharedPreferences("builtin-music-sources", Context.MODE_PRIVATE).getBoolean("common-v1", false))
        }.toString().also(::validate)
    }
    suspend fun restore(value: String) = withContext(Dispatchers.IO) {
        validate(value)
        val root = Json.parseToJsonElement(value).jsonObject
        plugins.start(); catalog.start(); downloads.start()
        val installed = root["plugins"]!!.jsonArray.map { it.jsonObject }
        // Install through the normal version/runtime validation; never write paths from a backup.
        val results = plugins.manager.installFiles(installed.map { it.getValue("file").jsonPrimitive.content to it.getValue("code").jsonPrimitive.content })
        check(results.none { it is InstallResult.Failed && it.reason != InstallFailure.LowerVersion }) { "部分音乐源未能恢复，请在音乐源管理中重试" }
        results.zip(installed).forEach { (result, raw) ->
            val expected = raw.getValue("platform").jsonPrimitive.content
            val actual = when (result) {
                is InstallResult.Installed -> result.platform
                is InstallResult.AlreadyInstalled -> result.platform
                is InstallResult.Failed -> plugins.plugins.value.orEmpty().firstOrNull { it.platform == expected }?.platform
            }
            check(actual == expected) { "音乐源名称与备份不符，请检查备份文件" }
        }
        installed.forEach { raw ->
            val platform = raw.getValue("platform").jsonPrimitive.content
            if (plugins.plugins.value.orEmpty().any { it.platform == platform }) {
                plugins.manager.setVariables(platform, raw["variables"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content })
                plugins.manager.setEnabled(platform, raw.getValue("enabled").jsonPrimitive.boolean)
                plugins.manager.setAlternative(platform, raw["alternative"]?.jsonPrimitive?.contentOrNull?.takeIf { it != "null" })
            }
        }
        val order = installed.map { it.getValue("platform").jsonPrimitive.content }
        plugins.manager.reorder(order + plugins.plugins.value.orEmpty().map { it.platform }.filterNot { it in order })
        val subs = root["subscriptions"]!!.jsonArray.map { it.jsonObject.let { PluginSubscription(it.getValue("name").jsonPrimitive.content, it.getValue("url").jsonPrimitive.content) } }
        plugins.manager.setSubscriptions((plugins.manager.subscriptions.value + subs).distinctBy { it.url })
        catalog.restore(root["favorites"]!!.jsonArray.mapNotNull { collectionFromJson(it.jsonObject) })
        root["audio"]?.jsonPrimitive?.content?.let { audio.restore(it) }
        root["cellularQuality"]?.jsonPrimitive?.content?.let { preferences.setCellularPluginQuality(it) }
        root["playQuality"]?.jsonPrimitive?.content?.let { preferences.setPluginQuality(it) }
        root["downloadQuality"]?.jsonPrimitive?.content?.let { downloads.setQuality(it) }
        root["wifiOnly"]?.jsonPrimitive?.boolean?.let { downloads.setWifiOnly(it) }
        root["cacheLimit"]?.jsonPrimitive?.long?.let { downloads.audio.setLimit(it) }
        if (root["builtinSeeded"]?.jsonPrimitive?.boolean == true) {
            check(context.getSharedPreferences("builtin-music-sources", Context.MODE_PRIVATE).edit().putBoolean("common-v1", true).commit())
        }
    }
    companion object {
        fun validate(value: String) {
            require(value.toByteArray().size <= 16 * 1024 * 1024) { "音乐源备份过大" }
            val root = Json.parseToJsonElement(value).jsonObject
            require(root["version"]?.jsonPrimitive?.int in 1..2)
            root["audio"]?.jsonPrimitive?.content?.let(com.tingxia.app.music.audio.MusicAudioSettings::decode)
            val plugins = root["plugins"]!!.jsonArray
            require(plugins.size <= 200)
            require(plugins.map { it.jsonObject.getValue("platform").jsonPrimitive.content }.distinct().size == plugins.size)
            plugins.forEach { element ->
                val raw = element.jsonObject
                require(raw.getValue("platform").jsonPrimitive.content.length in 1..256)
                val name = raw.getValue("file").jsonPrimitive.content
                require(name.length <= 300 && !name.contains('/') && !name.contains('\\') && name.endsWith(".js"))
                require(raw.getValue("code").jsonPrimitive.content.toByteArray().size <= 8 * 1024 * 1024)
                require(raw.getValue("variables").jsonObject.size <= 100)
                raw.getValue("variables").jsonObject.forEach { (key, entry) -> require(key.length <= 256 && entry.jsonPrimitive.content.length <= 4096) }
                raw.getValue("enabled").jsonPrimitive.boolean
            }
            require(root["subscriptions"]!!.jsonArray.size <= 200)
            root["subscriptions"]!!.jsonArray.forEach { element ->
                val raw = element.jsonObject
                val url = raw.getValue("url").jsonPrimitive.content
                require(url.length <= 4096 && java.net.URI(url).scheme in listOf("https", "http") && !java.net.URI(url).host.isNullOrBlank())
            }
            val favorites = root["favorites"]!!.jsonArray
            require(favorites.size <= 100)
            favorites.forEach { require(collectionFromJson(it.jsonObject) != null && it.toString().toByteArray().size <= 128 * 1024) }
            root["cellularQuality"]?.jsonPrimitive?.content?.let { value ->
                require(com.tingxia.app.music.model.MusicQuality.entries.any { it.key == value })
            }
            listOf("playQuality", "downloadQuality").forEach { key -> require(com.tingxia.app.music.model.MusicQuality.fromKey(root.getValue(key).jsonPrimitive.content) != null) }
            require(root.getValue("cacheLimit").jsonPrimitive.long in com.tingxia.app.music.playback.MusicAudioStore.limits)
        }
    }
}
