package com.tingxia.app.download

/** A detail page owns only its current book and voice, even when other books are downloading. */
data class BookDownloadSummary(val rows: List<OfflineDownload> = emptyList()) {
    val running get() = rows.count { it.state == OfflineDownload.RUNNING }
    val queued get() = rows.count { it.state == OfflineDownload.QUEUED }
    val paused get() = rows.count { it.state == OfflineDownload.PAUSED }
    val failed get() = rows.count { it.state == OfflineDownload.FAILED }
    val completed get() = rows.count { it.state == OfflineDownload.COMPLETED }
    val activeKeys get() = rows.filter { it.state == OfflineDownload.RUNNING || it.state == OfflineDownload.QUEUED }.mapTo(mutableSetOf()) { it.key }
    val retryKeys get() = rows.filter {
        it.state == OfflineDownload.PAUSED ||
            it.state == OfflineDownload.FAILED ||
            (it.state == OfflineDownload.QUEUED && it.error != null) ||
            it.textError != null
    }.mapTo(mutableSetOf()) { it.key }
    val activeChapterIds get() = rows.filter { it.state == OfflineDownload.RUNNING || it.state == OfflineDownload.QUEUED }
        .mapTo(mutableSetOf()) { it.chapterId }
    val label: String get() = when {
        running > 0 -> "下载中 · $completed/${rows.size}"
        queued > 0 -> "排队中 · $queued 章"
        failed > 0 -> "下载失败 · $failed 章"
        paused > 0 -> "已暂停 · $paused 章"
        rows.any { it.textError != null } -> "正文待重试"
        completed > 0 -> "已下载 · $completed 章"
        else -> "下载"
    }
}

fun summarizeBookDownloads(rows: List<OfflineDownload>, bookId: Long?, toneId: String?): BookDownloadSummary =
    BookDownloadSummary(rows.filter { it.bookId == bookId && it.toneId == (toneId?.takeIf(String::isNotBlank) ?: "0") })
