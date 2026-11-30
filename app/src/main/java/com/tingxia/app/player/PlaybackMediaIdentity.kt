package com.tingxia.app.player

fun isMusicMediaId(mediaId: String?): Boolean = mediaId?.startsWith("music:") == true

/** Music must never enter the legacy book/chapter write paths, even with stale extras. */
fun bookMediaIds(mediaId: String, bookId: Long? = null, chapterId: Long? = null): Pair<Long, Long>? {
    if (isMusicMediaId(mediaId)) return null
    val book = bookId ?: mediaId.substringBefore('_').toLongOrNull() ?: return null
    val chapter = chapterId ?: mediaId.substringAfter('_', "").toLongOrNull() ?: return null
    return if (book > 0 && chapter > 0) book to chapter else null
}
