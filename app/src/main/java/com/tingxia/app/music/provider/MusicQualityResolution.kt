package com.tingxia.app.music.provider

import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.model.ResolvedMusicAudio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** Reserve time for every tier within Media3's 45-second overall source deadline. */
internal suspend fun resolveWithQualityFallback(
    qualities: List<String>,
    onTierFailure: ((quality: String, timedOut: Boolean) -> Unit)? = null,
    onTierError: ((quality: String, timedOut: Boolean, error: Exception?) -> Unit)? = null,
    resolve: suspend (String) -> ResolvedMusicAudio,
): ResolvedMusicAudio {
    val evenShareMs = 36_000L / qualities.size.coerceAtLeast(1)
    var failure: Exception? = null
    for ((index, quality) in qualities.withIndex()) {
        currentCoroutineContext().ensureActive()
        val hasMoreFallbacks = index < qualities.lastIndex
        val tierCapMs = when {
            !hasMoreFallbacks -> 9_500L
            quality in UltraHdQualities -> 3_200L
            else -> 9_000L
        }
        val timeoutMs = minOf(tierCapMs, evenShareMs.coerceAtLeast(3_000L))
        try {
            val audio = withTimeoutOrNull(timeoutMs) { resolve(quality) }
            currentCoroutineContext().ensureActive()
            if (audio != null) return audio
            onTierFailure?.invoke(quality, true)
            onTierError?.invoke(quality, true, null)
            failure = MusicException(MusicFailure.UNAVAILABLE, "此音质解析超时，暂无可播放音源")
        } catch (cancelled: CancellationException) {
            // A replaced song or the outer source deadline must cancel the entire resolution.
            throw cancelled
        } catch (error: Exception) {
            onTierFailure?.invoke(quality, false)
            onTierError?.invoke(quality, false, error)
            failure = error
        }
    }
    throw failure ?: MusicException(MusicFailure.UNAVAILABLE, "此歌曲暂无可播放音源")
}

private val UltraHdQualities = setOf("master", "hires", "atmos", "dolby")
