package com.tingxia.app.music.playback

import kotlin.random.Random

/** Sample the entire library before applying the queue cap. */
internal fun <T> selectMusicQueue(rows: List<T>, index: Int, shuffle: Boolean, random: Random = Random.Default): Pair<List<T>, Int> {
    if (rows.isEmpty()) return emptyList<T>() to 0
    if (shuffle) return rows.shuffled(random).take(MusicQueueSnapshot.MAX_ENTRIES) to 0
    val safe = index.coerceIn(rows.indices)
    // Retain both neighbours, filling the window near either edge.
    val start = (safe - MusicQueueSnapshot.MAX_ENTRIES / 2)
        .coerceIn(0, (rows.size - MusicQueueSnapshot.MAX_ENTRIES).coerceAtLeast(0))
    return rows.drop(start).take(MusicQueueSnapshot.MAX_ENTRIES) to (safe - start)
}
