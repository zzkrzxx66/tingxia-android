package com.tingxia.app.music.model

import io.github.marckuku.listentime.core.model.MusicItem as PluginSong
import com.tingxia.app.music.provider.MusicPluginRepository
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

data class AggregatedMusicSong(val key: String, val variants: List<PluginSong>) {
    val preferred get() = variants.maxBy { rank(it) }
    val highestQualityLabel get() = MusicPluginRepository.fromPlugin(preferred).highestQualityLabel
    companion object {
        fun rank(song: PluginSong) = runCatching { MusicPluginRepository.fromPlugin(song).advertisedQualities().maxOfOrNull { it.rank } ?: -1 }.getOrDefault(-1)
    }
}
object MusicAggregation {
    private fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
    private fun artists(value: String) = value.split(Regex("[&,;/、，＋+]" )).map(::normalize).filter { it.isNotBlank() }.sorted().joinToString("|")
    fun sameRecording(first: PluginSong, second: PluginSong): Boolean {
        if (first.platform == second.platform) return first.id == second.id
        val title = normalize(first.title); val artist = artists(first.artist)
        if (title.isBlank() || artist.isBlank() || title != normalize(second.title) || artist != artists(second.artist)) return false
        if (first.durationSeconds > 0 && second.durationSeconds > 0) return abs(first.durationSeconds - second.durationSeconds) <= 3
        val album = normalize(first.album)
        return album.isNotBlank() && album == normalize(second.album)
    }
    fun group(songs: List<PluginSong>): List<AggregatedMusicSong> {
        val groups = mutableListOf<MutableList<PluginSong>>()
        val buckets = mutableMapOf<String, MutableList<MutableList<PluginSong>>>()
        songs.distinctBy { "${it.platform}:${it.id}" }.forEach { song ->
            val candidates = buckets.getOrPut("${normalize(song.title)}:${artists(song.artist)}") { mutableListOf() }
            val matching = candidates.firstOrNull { group -> group.all { sameRecording(it, song) } }
            if (matching == null) { val group = mutableListOf(song); groups += group; candidates += group } else matching += song
        }
        return groups.map { group -> AggregatedMusicSong("${group.first().platform}:${group.first().id}", group) }
    }
}
