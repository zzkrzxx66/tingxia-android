package com.tingxia.app.data.repo

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Shares the existing preference files with older installations; no destructive migration. */
@Singleton
class MediaPreferencesRepository @Inject constructor(@ApplicationContext context: Context) {
    private val downloads = context.getSharedPreferences("download_settings", Context.MODE_PRIVATE)
    private val music = context.getSharedPreferences("music_ui", Context.MODE_PRIVATE)
    private val mutableWifiOnly = MutableStateFlow(downloads.getBoolean("wifiOnly", false))
    private val mutableSaveText = MutableStateFlow(downloads.getBoolean("saveText", true))
    private val mutableLyricFont = MutableStateFlow(music.getInt("lyric_font", 22).coerceIn(18, 28))
    private val mutablePluginQuality = MutableStateFlow(initialPluginQuality(music))
    private val mutableCellularPluginQuality = MutableStateFlow(initialCellularPluginQuality(music))
    val pluginQuality = mutablePluginQuality.asStateFlow()
    val cellularPluginQuality = mutableCellularPluginQuality.asStateFlow()
    val wifiOnly = mutableWifiOnly.asStateFlow()
    val saveText = mutableSaveText.asStateFlow()
    val lyricFontSize = mutableLyricFont.asStateFlow()
    val appliedDownloadWifiOnly get() = downloads.getBoolean("appliedWifiOnly", wifiOnly.value)

    suspend fun setWifiOnly(value: Boolean) = withContext(Dispatchers.IO) {
        check(downloads.edit().putBoolean("appliedWifiOnly", appliedDownloadWifiOnly)
            .putBoolean("wifiOnly", value).commit()) { "无法保存下载网络设置" }
        mutableWifiOnly.value = value
    }

    suspend fun markNetworkPolicyApplied(value: Boolean) = withContext(Dispatchers.IO) {
        check(downloads.edit().putBoolean("appliedWifiOnly", value).commit()) { "无法保存下载调度状态" }
    }

    suspend fun setSaveText(value: Boolean) = withContext(Dispatchers.IO) {
        check(downloads.edit().putBoolean("saveText", value).commit()) { "无法保存正文下载设置" }
        mutableSaveText.value = value
    }

    suspend fun setLyricFontSize(value: Int) = withContext(Dispatchers.IO) {
        val size = value.coerceIn(18, 28)
        check(music.edit().putInt("lyric_font", size).commit()) { "无法保存歌词字号" }
        mutableLyricFont.value = size
    }

    suspend fun setPluginQuality(value: String) = withContext(Dispatchers.IO) {
        require(com.tingxia.app.music.model.MusicQuality.entries.any { it.key == value })
        check(
            music.edit()
                .putString("plugin_quality", value)
                .putBoolean("plugin_quality_explicit", true)
                .putBoolean("quality_default_highest_v1", true)
                .commit(),
        ) { "无法保存插件音质" }
        mutablePluginQuality.value = value
    }

    suspend fun setCellularPluginQuality(value: String) = withContext(Dispatchers.IO) {
        require(com.tingxia.app.music.model.MusicQuality.entries.any { it.key == value })
        check(
            music.edit()
                .putString("cellular_plugin_quality", value)
                .commit(),
        ) { "无法保存移动网络音质" }
        mutableCellularPluginQuality.value = value
    }

    fun effectivePluginQuality(isMetered: Boolean): String =
        if (isMetered) cellularPluginQuality.value else pluginQuality.value

    suspend fun restore(snapshot: PreferencesSnapshot) {
        // Missing keys in v1/v2 and older v3 backups must leave newer preferences untouched.
        snapshot.downloadWifiOnly?.let { setWifiOnly(it) }
        snapshot.downloadSaveText?.let { setSaveText(it) }
        snapshot.musicLyricFontSize?.let { setLyricFontSize(it) }
    }

    private fun initialPluginQuality(prefs: android.content.SharedPreferences): String {
        val saved = prefs.getString("plugin_quality", null)
            ?.takeIf { value -> com.tingxia.app.music.model.MusicQuality.entries.any { it.key == value } }
        if (!prefs.getBoolean("quality_default_highest_v1", false)) {
            val explicit = prefs.getBoolean("plugin_quality_explicit", false)
            val resolved = if (explicit && saved != null) saved else DEFAULT_PLUGIN_QUALITY
            prefs.edit()
                .putString("plugin_quality", resolved)
                .putBoolean("quality_default_highest_v1", true)
                .apply()
            return resolved
        }
        return saved ?: DEFAULT_PLUGIN_QUALITY
    }

    private fun initialCellularPluginQuality(prefs: android.content.SharedPreferences): String {
        val saved = prefs.getString("cellular_plugin_quality", null)
            ?.takeIf { value -> com.tingxia.app.music.model.MusicQuality.entries.any { it.key == value } }
        return saved ?: DEFAULT_CELLULAR_PLUGIN_QUALITY
    }

    companion object {
        const val DEFAULT_PLUGIN_QUALITY = "master"
        const val DEFAULT_CELLULAR_PLUGIN_QUALITY = "high"
    }
}
