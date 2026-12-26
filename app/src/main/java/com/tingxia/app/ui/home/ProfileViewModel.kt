package com.tingxia.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.tingxia.app.download.DownloadRepository
import com.tingxia.app.download.OfflineDownload
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class BookDownloadBrief(
    val completedChapters: Int = 0,
    val activeCount: Int = 0,
    val downloadedBytes: Long = 0L,
)

@androidx.annotation.OptIn(UnstableApi::class)
@HiltViewModel
class ProfileViewModel @Inject constructor(
    downloadRepository: DownloadRepository,
) : ViewModel() {

    val bookDownloadBrief: StateFlow<BookDownloadBrief> = downloadRepository.entries
        .map { rows -> summarizeBookDownloads(rows) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BookDownloadBrief())

    companion object {
        internal fun summarizeBookDownloads(rows: List<OfflineDownload>): BookDownloadBrief =
            BookDownloadBrief(
                completedChapters = rows.count { it.state == OfflineDownload.COMPLETED },
                activeCount = rows.count {
                    it.state == OfflineDownload.QUEUED || it.state == OfflineDownload.RUNNING
                },
                downloadedBytes = rows.sumOf { it.bytes.coerceAtLeast(0L) },
            )
    }
}
