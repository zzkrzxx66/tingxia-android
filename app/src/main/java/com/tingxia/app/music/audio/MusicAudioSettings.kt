package com.tingxia.app.music.audio

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class MusicAudioProfile(val enabled: Boolean = false, val preset: String = "flat", val custom: List<Int> = List(5) { 0 }) {
    val levels get() = MusicAudioSettings.presets[preset] ?: custom
}
data class MusicAudioPreference(val profiles: Map<String, MusicAudioProfile> = emptyMap(), val normalize: Boolean = false,
    val desktopLyrics: Boolean = false, val lyricSize: Int = 18,
    val desktopLyricsLocked: Boolean = false, val desktopLyricsBilingual: Boolean = true)

@Singleton
class MusicAudioSettings @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("music-audio-effects", Context.MODE_PRIVATE)
    private val lock = Mutex()
    val state = MutableStateFlow(runCatching { decode(prefs.getString("settings", "{}")!!) }.getOrDefault(MusicAudioPreference()))
    val output = MutableStateFlow("speaker")
    val equalizerStatus = MutableStateFlow("idle")
    @Volatile var normalizationActive = false
    fun profile(route: String = output.value) = state.value.profiles[route] ?: MusicAudioProfile()
    suspend fun setProfile(profile: MusicAudioProfile, route: String = output.value) = edit { it.copy(profiles = it.profiles + (route to profile)) }
    suspend fun setNormalize(enabled: Boolean) = edit { it.copy(normalize = enabled) }
    suspend fun setDesktopLyrics(enabled: Boolean) = edit { it.copy(desktopLyrics = enabled) }
    suspend fun setDesktopLyricsLocked(locked: Boolean) = edit { it.copy(desktopLyricsLocked = locked) }
    suspend fun setDesktopLyricsBilingual(enabled: Boolean) = edit { it.copy(desktopLyricsBilingual = enabled) }
    suspend fun setLyricSize(size: Int) = edit { it.copy(lyricSize = size) }
    suspend fun restore(value: String) = edit { decode(value) }
    fun export() = encode(state.value)
    private suspend fun edit(block: (MusicAudioPreference) -> MusicAudioPreference) = withContext(Dispatchers.IO) { lock.withLock {
        val next = block(state.value); val raw = encode(next); decode(raw)
        check(prefs.edit().putString("settings", raw).commit()); state.value = next
    } }
    companion object {
        val frequencies = listOf(60, 230, 910, 3600, 14000)
        val presets = linkedMapOf("flat" to listOf(0, 0, 0, 0, 0), "pop" to listOf(-1, 1, 3, 1, -1),
            "rock" to listOf(4, 1, -2, 2, 4), "classical" to listOf(2, 1, 0, 1, 2), "vocal" to listOf(-2, 0, 3, 2, -1), "bass" to listOf(5, 3, 0, -1, -1))
        val labels = mapOf("flat" to "原声", "pop" to "流行", "rock" to "摇滚", "classical" to "古典", "vocal" to "人声", "bass" to "低音", "custom" to "自定义")
        val routes = linkedMapOf("speaker" to "扬声器", "wired" to "有线耳机", "bluetooth" to "蓝牙")
        fun encode(value: MusicAudioPreference): String = JSONObject().put("normalize", value.normalize).put("desktopLyrics", value.desktopLyrics).put("lyricSize", value.lyricSize)
            .put("desktopLyricsLocked", value.desktopLyricsLocked)
            .put("desktopLyricsBilingual", value.desktopLyricsBilingual)
            .put("profiles", JSONObject().apply { value.profiles.forEach { (route, profile) ->
                put(route, JSONObject().put("enabled", profile.enabled).put("preset", profile.preset).put("custom", JSONArray(profile.custom)))
            } }).toString()
        fun decode(value: String): MusicAudioPreference {
            require(value.toByteArray().size <= 8192)
            val root = JSONObject(value); val rows = root.optJSONObject("profiles") ?: JSONObject()
            val profiles = rows.keys().asSequence().associateWith { route ->
                require(route in routes)
                val raw = rows.getJSONObject(route); val preset = raw.optString("preset", "flat").also { require(it in labels) }
                val levels = raw.optJSONArray("custom")?.let { list -> require(list.length() == 5); (0 until 5).map { list.getInt(it).also { level -> require(level in -6..6) } } } ?: List(5) { 0 }
                MusicAudioProfile(raw.optBoolean("enabled"), preset, levels)
            }
            val size = root.optInt("lyricSize", 18).also { require(it in 14..28) }
            return MusicAudioPreference(
                profiles = profiles,
                normalize = root.optBoolean("normalize"),
                desktopLyrics = root.optBoolean("desktopLyrics"),
                lyricSize = size,
                desktopLyricsLocked = root.optBoolean("desktopLyricsLocked", false),
                desktopLyricsBilingual = root.optBoolean("desktopLyricsBilingual", true),
            )
        }
    }
}
