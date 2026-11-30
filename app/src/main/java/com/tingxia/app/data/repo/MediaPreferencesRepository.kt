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

    suspend fun restore(snapshot: PreferencesSnapshot) {
        // Missing keys in v1/v2 and older v3 backups must leave newer preferences untouched.
        snapshot.downloadWifiOnly?.let { setWifiOnly(it) }
        snapshot.downloadSaveText?.let { setSaveText(it) }
        snapshot.musicLyricFontSize?.let { setLyricFontSize(it) }
    }
}
