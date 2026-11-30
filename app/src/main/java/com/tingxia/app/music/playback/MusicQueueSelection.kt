package com.tingxia.app.music.playback

import kotlin.random.Random

/** Sample the entire library before applying the queue cap. */
internal fun <T> selectMusicQueue(rows: List<T>, index: Int, shuffle: Boolean, random: Random = Random.Default): Pair<List<T>, Int> {
    if (rows.isEmpty()) return emptyList<T>() to 0
    if (shuffle) return rows.shuffled(random).take(MusicQueueSnapshot.MAX_ENTRIES) to 0
    val safe = index.coerceIn(rows.indices)
    val start = (safe - MusicQueueSnapshot.MAX_ENTRIES + 1).coerceAtLeast(0)
    return rows.drop(start).take(MusicQueueSnapshot.MAX_ENTRIES) to (safe - start)
}
