package com.tingxia.app.music.playback

import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import com.tingxia.app.music.model.MusicException

/** Only controlled messages and status codes reach the UI; never signed URLs or response bodies. */
@UnstableApi
internal fun musicPlaybackErrorMessage(error: PlaybackException): String {
    val causes = generateSequence<Throwable>(error) { it.cause }.toList()
    causes.filterIsInstance<MusicException>().firstOrNull()?.let { return it.message ?: "音乐请求失败，请重试" }
    val status = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
    return when (status) {
        401 -> "当前音源需要平台授权（HTTP 401），请尝试其他公开视频"
        403 -> "音源服务器拒绝访问（HTTP 403），请稍后重试或切换网络"
        404, 410 -> "音源地址已失效或不可用（HTTP $status），请重试"
        412, 429 -> "平台暂时限制播放请求（HTTP $status），请稍后重试"
        null -> "音乐播放失败（${error.errorCodeName}），请重试"
        else -> "音源请求失败（HTTP $status），请稍后重试"
    }
}
