package com.tingxia.app.data.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tingxia.app.data.model.ShelfFilter
import com.tingxia.app.data.model.ShelfSort
import com.tingxia.app.player.BookAudioEnhanceMode
import com.tingxia.app.player.SeekOffsets
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class PlaybackErrorPolicy { STOP, SKIP }

data class PreferencesSnapshot(
    val themeMode: ThemeMode,
    val defaultSpeed: Float,
    val shelfSort: ShelfSort,
    val shelfFilter: ShelfFilter,
    val playbackErrorPolicy: PlaybackErrorPolicy,
    val shelfListView: Boolean = false,
    val readingFontSize: Float = 17f,
    val updateCheckEnabled: Boolean = true,
    val updateCheckIntervalHours: Int? = null,
    val downloadWifiOnly: Boolean? = null,
    val downloadSaveText: Boolean? = null,
    val musicLyricFontSize: Int? = null,
    val appTextScale: Float? = null,
    val bookAudioEnhanceMode: String? = null,
    val bookNavigationAutoPause: Boolean? = null,
    val headsetSkipSeekMode: Boolean? = null,
    val sleepShakeToExtend: Boolean? = null,
    val sleepFadeOutEnabled: Boolean? = null,
    val seekForwardSeconds: Int? = null,
    val seekBackwardSeconds: Int? = null,
    val skipSilenceEnabled: Boolean? = null,
    val smartRewindEnabled: Boolean? = null,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaPreferences: MediaPreferencesRepository,
) {
    private val preferencesFlow = context.dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val lastBackupAt: Flow<Long> = preferencesFlow.map { it[Keys.LAST_BACKUP_AT] ?: 0L }
    suspend fun setLastBackupAt(at: Long) { context.dataStore.edit { it[Keys.LAST_BACKUP_AT] = at } }

    private object Keys {
        val LAST_BACKUP_AT = androidx.datastore.preferences.core.longPreferencesKey("last_backup_at")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val OLED_BLACK = booleanPreferencesKey("oled_black")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val APP_TEXT_SCALE = floatPreferencesKey("app_text_scale")
        val SHELF_LIST_VIEW = booleanPreferencesKey("shelf_list_view")
        val READING_FONT_SIZE = floatPreferencesKey("reading_font_size")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val SHELF_SORT = stringPreferencesKey("shelf_sort")
        val SHELF_FILTER = stringPreferencesKey("shelf_filter")
        val PLAYBACK_ERROR_POLICY = stringPreferencesKey("playback_error_policy")
        val ONLINE_SEARCH_HISTORY = stringPreferencesKey("online_search_history")
        val UPDATE_CHECK_ENABLED = booleanPreferencesKey("update_check_enabled")
        val UPDATE_CHECK_INTERVAL_HOURS = intPreferencesKey("update_check_interval_hours")
        val LAST_UPDATE_SWEEP_AT = androidx.datastore.preferences.core.longPreferencesKey("last_update_sweep_at")
        val XIMALAYA_HISTORY_SYNC = booleanPreferencesKey("ximalaya_history_sync")
        val SKIP_SILENCE_ENABLED = booleanPreferencesKey("skip_silence_enabled")
        val SMART_REWIND_ENABLED = booleanPreferencesKey("smart_rewind_enabled")
        val SEEK_BACKWARD_SECONDS = intPreferencesKey("seek_backward_seconds")
        val SEEK_FORWARD_SECONDS = intPreferencesKey("seek_forward_seconds")
        val HEADSET_SKIP_SEEK_MODE = booleanPreferencesKey("headset_skip_seek_mode")
        val BOOK_NAVIGATION_AUTO_PAUSE = booleanPreferencesKey("book_navigation_auto_pause")
        val BOOK_AUDIO_ENHANCE_MODE = stringPreferencesKey("book_audio_enhance_mode")
        val SLEEP_FADE_OUT_ENABLED = booleanPreferencesKey("sleep_fade_out_enabled")
        val SLEEP_SHAKE_TO_EXTEND = booleanPreferencesKey("sleep_shake_to_extend")
        val APP_UPDATE_AUTO_CHECK = booleanPreferencesKey("app_update_auto_check")
        val APP_UPDATE_IGNORED_VERSION = stringPreferencesKey("app_update_ignored_version")
        val APP_UPDATE_LAST_CHECKED_AT = androidx.datastore.preferences.core.longPreferencesKey("app_update_last_checked_at")
        val APP_UPDATE_MIRROR_PREFIX = stringPreferencesKey("app_update_mirror_prefix")
    }

    val themeMode: Flow<ThemeMode> = preferencesFlow.map { prefs ->
        prefs[Keys.THEME_MODE]?.let { stored ->
            runCatching { ThemeMode.valueOf(stored) }.getOrNull()
        } ?: if (prefs.contains(Keys.DARK_THEME)) {
            if (prefs[Keys.DARK_THEME] == true) ThemeMode.DARK else ThemeMode.LIGHT
        } else {
            ThemeMode.SYSTEM
        }
    }

    /**
     * Deliberately kept out of [PreferencesSnapshot]: wallpaper-derived colour is a property of
     * the device it was enabled on, so restoring it onto another phone carries no meaning.
     */
    val dynamicColor: Flow<Boolean> = preferencesFlow.map { prefs ->
        prefs[Keys.DYNAMIC_COLOR] ?: false
    }

    val oledBlack: Flow<Boolean> = preferencesFlow.map { prefs ->
        prefs[Keys.OLED_BLACK] ?: false
    }

    val accentPreset: Flow<String?> = preferencesFlow.map { prefs ->
        prefs[Keys.ACCENT_PRESET]
    }

    val appTextScale: Flow<Float> = preferencesFlow.map { prefs ->
        (prefs[Keys.APP_TEXT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.30f)
    }

    val shelfListView: Flow<Boolean> = preferencesFlow.map { it[Keys.SHELF_LIST_VIEW] ?: false }
    val readingFontSize: Flow<Float> = preferencesFlow.map { (it[Keys.READING_FONT_SIZE] ?: 17f).coerceIn(12f, 26f) }
    suspend fun setShelfListView(value: Boolean) { context.dataStore.edit { it[Keys.SHELF_LIST_VIEW] = value } }
    suspend fun setReadingFontSize(value: Float) { context.dataStore.edit { it[Keys.READING_FONT_SIZE] = value.coerceIn(12f, 26f) } }

    val defaultSpeed: Flow<Float> = preferencesFlow.map { prefs ->
        prefs[Keys.DEFAULT_SPEED] ?: 1.0f
    }

    val shelfSort: Flow<ShelfSort> = preferencesFlow.map { prefs ->
        runCatching { ShelfSort.valueOf(prefs[Keys.SHELF_SORT] ?: ShelfSort.RECENT.name) }
            .getOrDefault(ShelfSort.RECENT)
    }

    val shelfFilter: Flow<ShelfFilter> = preferencesFlow.map { prefs ->
        runCatching { ShelfFilter.valueOf(prefs[Keys.SHELF_FILTER] ?: ShelfFilter.ALL.name) }
            .getOrDefault(ShelfFilter.ALL)
    }

    val playbackErrorPolicy: Flow<PlaybackErrorPolicy> = preferencesFlow.map { prefs ->
        runCatching {
            PlaybackErrorPolicy.valueOf(
                prefs[Keys.PLAYBACK_ERROR_POLICY] ?: PlaybackErrorPolicy.STOP.name,
            )
        }.getOrDefault(PlaybackErrorPolicy.STOP)
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit {
            it[Keys.THEME_MODE] = mode.name
            it.remove(Keys.DARK_THEME)
        }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.DEFAULT_SPEED] = speed }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setOledBlack(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OLED_BLACK] = enabled }
    }

    suspend fun setAccentPreset(key: String?) {
        context.dataStore.edit { prefs ->
            if (key.isNullOrBlank()) prefs.remove(Keys.ACCENT_PRESET)
            else prefs[Keys.ACCENT_PRESET] = key
        }
    }

    suspend fun setAppTextScale(scale: Float) {
        context.dataStore.edit { it[Keys.APP_TEXT_SCALE] = scale.coerceIn(0.85f, 1.30f) }
    }

    suspend fun setShelfSort(sort: ShelfSort) {
        context.dataStore.edit { it[Keys.SHELF_SORT] = sort.name }
    }

    suspend fun setShelfFilter(filter: ShelfFilter) {
        context.dataStore.edit { it[Keys.SHELF_FILTER] = filter.name }
    }

    suspend fun setPlaybackErrorPolicy(policy: PlaybackErrorPolicy) {
        context.dataStore.edit { it[Keys.PLAYBACK_ERROR_POLICY] = policy.name }
    }

    /** Most recent online-search terms, newest first. */
    val onlineSearchHistory: Flow<List<String>> = preferencesFlow.map { prefs ->
        prefs[Keys.ONLINE_SEARCH_HISTORY]
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }

    suspend fun rememberOnlineSearch(keyword: String, limit: Int = 12) {
        val normalized = keyword.trim()
        if (normalized.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.ONLINE_SEARCH_HISTORY]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val merged = (listOf(normalized) + current.filter { !it.equals(normalized, ignoreCase = true) })
                .take(limit)
            prefs[Keys.ONLINE_SEARCH_HISTORY] = merged.joinToString("\n")
        }
    }

    suspend fun clearOnlineSearchHistory() {
        context.dataStore.edit { it.remove(Keys.ONLINE_SEARCH_HISTORY) }
    }

    /** Whether online books are checked for new chapters in the background. */
    val updateCheckEnabled: Flow<Boolean> = preferencesFlow.map { prefs ->
        prefs[Keys.UPDATE_CHECK_ENABLED] ?: true
    }

    suspend fun setUpdateCheckEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.UPDATE_CHECK_ENABLED] = enabled }
    }

    /** Minimum interval (in hours) between automatic serial audiobook update checks. */
    val updateCheckIntervalHours: Flow<Int> = preferencesFlow.map { prefs ->
        sanitizeUpdateCheckIntervalHours(
            prefs[Keys.UPDATE_CHECK_INTERVAL_HOURS] ?: DEFAULT_UPDATE_CHECK_INTERVAL_HOURS,
        )
    }

    suspend fun setUpdateCheckIntervalHours(hours: Int) {
        context.dataStore.edit {
            it[Keys.UPDATE_CHECK_INTERVAL_HOURS] = sanitizeUpdateCheckIntervalHours(hours)
        }
    }

    val lastUpdateSweepAt: Flow<Long> = preferencesFlow.map { prefs ->
        prefs[Keys.LAST_UPDATE_SWEEP_AT] ?: 0L
    }

    suspend fun setLastUpdateSweepAt(value: Long) {
        context.dataStore.edit { it[Keys.LAST_UPDATE_SWEEP_AT] = value }
    }

    /** Whether Ximalaya cloud history sync (resume + progress upload) is enabled. */
    val ximalayaHistorySyncEnabled: Flow<Boolean> = preferencesFlow.map { prefs ->
        prefs[Keys.XIMALAYA_HISTORY_SYNC] ?: true
    }

    suspend fun setXimalayaHistorySyncEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.XIMALAYA_HISTORY_SYNC] = enabled }
    }

    /** Audiobook playback enhancements & controls. */
    val skipSilenceEnabled: Flow<Boolean> = preferencesFlow.map { it[Keys.SKIP_SILENCE_ENABLED] ?: false }
    suspend fun setSkipSilenceEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SKIP_SILENCE_ENABLED] = enabled }
    }

    val smartRewindEnabled: Flow<Boolean> = preferencesFlow.map { it[Keys.SMART_REWIND_ENABLED] ?: true }
    suspend fun setSmartRewindEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SMART_REWIND_ENABLED] = enabled }
    }

    val seekBackwardSeconds: Flow<Int> = preferencesFlow.map {
        SeekOffsets.clampSeconds(it[Keys.SEEK_BACKWARD_SECONDS] ?: SeekOffsets.DEFAULT_BACKWARD_SECONDS)
    }
    suspend fun setSeekBackwardSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.SEEK_BACKWARD_SECONDS] = SeekOffsets.clampSeconds(seconds) }
    }

    val seekForwardSeconds: Flow<Int> = preferencesFlow.map {
        SeekOffsets.clampSeconds(it[Keys.SEEK_FORWARD_SECONDS] ?: SeekOffsets.DEFAULT_FORWARD_SECONDS)
    }
    suspend fun setSeekForwardSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.SEEK_FORWARD_SECONDS] = SeekOffsets.clampSeconds(seconds) }
    }

    val headsetSkipSeekMode: Flow<Boolean> = preferencesFlow.map { it[Keys.HEADSET_SKIP_SEEK_MODE] ?: false }
    suspend fun setHeadsetSkipSeekMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HEADSET_SKIP_SEEK_MODE] = enabled }
    }

    /**
     * Default false keeps wide-band AUDIO_CONTENT_TYPE_MUSIC for better audiobook fidelity on Bluetooth;
     * enabling switches audiobooks to AUDIO_CONTENT_TYPE_SPEECH so navigation prompts auto-pause instead of ducking.
     */
    val bookNavigationAutoPause: Flow<Boolean> = preferencesFlow.map { it[Keys.BOOK_NAVIGATION_AUTO_PAUSE] ?: false }
    suspend fun setBookNavigationAutoPause(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BOOK_NAVIGATION_AUTO_PAUSE] = enabled }
    }

    val bookAudioEnhanceMode: Flow<BookAudioEnhanceMode> = preferencesFlow.map {
        BookAudioEnhanceMode.fromKey(it[Keys.BOOK_AUDIO_ENHANCE_MODE])
    }
    suspend fun setBookAudioEnhanceMode(mode: BookAudioEnhanceMode) {
        context.dataStore.edit { it[Keys.BOOK_AUDIO_ENHANCE_MODE] = mode.key }
    }

    val sleepFadeOutEnabled: Flow<Boolean> = preferencesFlow.map { it[Keys.SLEEP_FADE_OUT_ENABLED] ?: true }
    suspend fun setSleepFadeOutEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SLEEP_FADE_OUT_ENABLED] = enabled }
    }

    val sleepShakeToExtend: Flow<Boolean> = preferencesFlow.map { it[Keys.SLEEP_SHAKE_TO_EXTEND] ?: true }
    suspend fun setSleepShakeToExtend(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SLEEP_SHAKE_TO_EXTEND] = enabled }
    }

    val appUpdateAutoCheck: Flow<Boolean> = preferencesFlow.map { it[Keys.APP_UPDATE_AUTO_CHECK] ?: true }
    suspend fun setAppUpdateAutoCheck(enabled: Boolean) {
        context.dataStore.edit { it[Keys.APP_UPDATE_AUTO_CHECK] = enabled }
    }

    val appUpdateIgnoredVersion: Flow<String> = preferencesFlow.map { it[Keys.APP_UPDATE_IGNORED_VERSION].orEmpty() }
    suspend fun setAppUpdateIgnoredVersion(version: String) {
        context.dataStore.edit { it[Keys.APP_UPDATE_IGNORED_VERSION] = version.trim() }
    }

    val appUpdateLastCheckedAt: Flow<Long> = preferencesFlow.map { it[Keys.APP_UPDATE_LAST_CHECKED_AT] ?: 0L }
    suspend fun setAppUpdateLastCheckedAt(atMs: Long) {
        context.dataStore.edit { it[Keys.APP_UPDATE_LAST_CHECKED_AT] = atMs }
    }

    val appUpdateMirrorPrefix: Flow<String> = preferencesFlow.map { it[Keys.APP_UPDATE_MIRROR_PREFIX].orEmpty() }
    suspend fun setAppUpdateMirrorPrefix(prefix: String) {
        context.dataStore.edit { it[Keys.APP_UPDATE_MIRROR_PREFIX] = prefix.trim() }
    }

    suspend fun snapshot(): PreferencesSnapshot {
        val prefs = preferencesFlow.first()
        fun <T : Enum<T>> choice(key: Preferences.Key<String>, fallback: T, parse: (String) -> T): T =
            prefs[key]?.let { runCatching { parse(it) }.getOrDefault(fallback) } ?: fallback
        return PreferencesSnapshot(
            themeMode = choice(Keys.THEME_MODE,
                if (prefs.contains(Keys.DARK_THEME)) { if (prefs[Keys.DARK_THEME] == true) ThemeMode.DARK else ThemeMode.LIGHT } else ThemeMode.SYSTEM,
                ThemeMode::valueOf),
            defaultSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1f,
            shelfSort = choice(Keys.SHELF_SORT, ShelfSort.RECENT, ShelfSort::valueOf),
            shelfFilter = choice(Keys.SHELF_FILTER, ShelfFilter.ALL, ShelfFilter::valueOf),
            playbackErrorPolicy = choice(Keys.PLAYBACK_ERROR_POLICY, PlaybackErrorPolicy.STOP, PlaybackErrorPolicy::valueOf),
            shelfListView = prefs[Keys.SHELF_LIST_VIEW] ?: false,
            readingFontSize = (prefs[Keys.READING_FONT_SIZE] ?: 17f).coerceIn(12f, 26f),
            updateCheckEnabled = prefs[Keys.UPDATE_CHECK_ENABLED] ?: true,
            updateCheckIntervalHours = sanitizeUpdateCheckIntervalHours(
                prefs[Keys.UPDATE_CHECK_INTERVAL_HOURS] ?: DEFAULT_UPDATE_CHECK_INTERVAL_HOURS,
            ),
            downloadWifiOnly = mediaPreferences.wifiOnly.value,
            downloadSaveText = mediaPreferences.saveText.value,
            musicLyricFontSize = mediaPreferences.lyricFontSize.value,
            appTextScale = prefs[Keys.APP_TEXT_SCALE] ?: 1.0f,
            bookAudioEnhanceMode = BookAudioEnhanceMode.fromKey(prefs[Keys.BOOK_AUDIO_ENHANCE_MODE]).key,
            bookNavigationAutoPause = prefs[Keys.BOOK_NAVIGATION_AUTO_PAUSE] ?: false,
            headsetSkipSeekMode = prefs[Keys.HEADSET_SKIP_SEEK_MODE] ?: false,
            sleepShakeToExtend = prefs[Keys.SLEEP_SHAKE_TO_EXTEND] ?: true,
            sleepFadeOutEnabled = prefs[Keys.SLEEP_FADE_OUT_ENABLED] ?: true,
            seekForwardSeconds = prefs[Keys.SEEK_FORWARD_SECONDS] ?: SeekOffsets.DEFAULT_FORWARD_SECONDS,
            seekBackwardSeconds = prefs[Keys.SEEK_BACKWARD_SECONDS] ?: SeekOffsets.DEFAULT_BACKWARD_SECONDS,
            skipSilenceEnabled = prefs[Keys.SKIP_SILENCE_ENABLED] ?: false,
            smartRewindEnabled = prefs[Keys.SMART_REWIND_ENABLED] ?: true,
        )
    }

    suspend fun restore(snapshot: PreferencesSnapshot) {
        context.dataStore.edit {
            it[Keys.THEME_MODE] = snapshot.themeMode.name
            it[Keys.DEFAULT_SPEED] = snapshot.defaultSpeed
            it[Keys.SHELF_SORT] = snapshot.shelfSort.name
            it[Keys.SHELF_FILTER] = snapshot.shelfFilter.name
            it[Keys.PLAYBACK_ERROR_POLICY] = snapshot.playbackErrorPolicy.name
            it[Keys.SHELF_LIST_VIEW] = snapshot.shelfListView
            it[Keys.READING_FONT_SIZE] = snapshot.readingFontSize.coerceIn(12f, 26f)
            it[Keys.UPDATE_CHECK_ENABLED] = snapshot.updateCheckEnabled
            snapshot.appTextScale?.let { value -> it[Keys.APP_TEXT_SCALE] = value.coerceIn(0.85f, 1.30f) }
            snapshot.bookAudioEnhanceMode?.let { value -> it[Keys.BOOK_AUDIO_ENHANCE_MODE] = BookAudioEnhanceMode.fromKey(value).key }
            snapshot.bookNavigationAutoPause?.let { value -> it[Keys.BOOK_NAVIGATION_AUTO_PAUSE] = value }
            snapshot.headsetSkipSeekMode?.let { value -> it[Keys.HEADSET_SKIP_SEEK_MODE] = value }
            snapshot.sleepShakeToExtend?.let { value -> it[Keys.SLEEP_SHAKE_TO_EXTEND] = value }
            snapshot.sleepFadeOutEnabled?.let { value -> it[Keys.SLEEP_FADE_OUT_ENABLED] = value }
            snapshot.seekForwardSeconds?.let { value -> it[Keys.SEEK_FORWARD_SECONDS] = SeekOffsets.clampSeconds(value) }
            snapshot.seekBackwardSeconds?.let { value -> it[Keys.SEEK_BACKWARD_SECONDS] = SeekOffsets.clampSeconds(value) }
            snapshot.skipSilenceEnabled?.let { value -> it[Keys.SKIP_SILENCE_ENABLED] = value }
            snapshot.smartRewindEnabled?.let { value -> it[Keys.SMART_REWIND_ENABLED] = value }
            snapshot.updateCheckIntervalHours?.let { hours ->
                it[Keys.UPDATE_CHECK_INTERVAL_HOURS] = sanitizeUpdateCheckIntervalHours(hours)
            }
            it.remove(Keys.DARK_THEME)
        }
        mediaPreferences.restore(snapshot)
    }

    companion object {
        const val DEFAULT_UPDATE_CHECK_INTERVAL_HOURS = 6
        val UPDATE_CHECK_INTERVAL_OPTIONS = listOf(1, 3, 6, 12, 24)

        fun sanitizeUpdateCheckIntervalHours(hours: Int): Int =
            UPDATE_CHECK_INTERVAL_OPTIONS.minByOrNull { kotlin.math.abs(it - hours) }
                ?: DEFAULT_UPDATE_CHECK_INTERVAL_HOURS
    }
}
