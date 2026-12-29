package com.tingxia.app.ui.home

import com.tingxia.app.data.repo.UserPreferencesRepository
import com.tingxia.app.download.OfflineDownload
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileAndSettingsHelpersTest {

    @Test
    fun sanitizeUpdateCheckIntervalHours_snapsToNearestSupportedOption() {
        assertEquals(1, UserPreferencesRepository.sanitizeUpdateCheckIntervalHours(0))
        assertEquals(1, UserPreferencesRepository.sanitizeUpdateCheckIntervalHours(1))
        assertEquals(3, UserPreferencesRepository.sanitizeUpdateCheckIntervalHours(3))
        assertEquals(6, UserPreferencesRepository.sanitizeUpdateCheckIntervalHours(6))
        assertEquals(6, UserPreferencesRepository.sanitizeUpdateCheckIntervalHours(7))
        assertEquals(12, UserPreferencesRepository.sanitizeUpdateCheckIntervalHours(12))
        assertEquals(24, UserPreferencesRepository.sanitizeUpdateCheckIntervalHours(48))
        assertEquals(6, UserPreferencesRepository.DEFAULT_UPDATE_CHECK_INTERVAL_HOURS)
    }

    @Test
    fun summarizeBookDownloads_countsCompletedActiveAndBytesAccurately() {
        val rows = listOf(
            OfflineDownload(
                key = "k1",
                bookId = 1L,
                chapterId = 10L,
                bookTitle = "三体",
                chapterTitle = "第 1 章",
                audioBookId = "ab1",
                itemId = "i1",
                toneId = "0",
                state = OfflineDownload.COMPLETED,
                bytes = 4_000_000L,
                saveText = false,
            ),
            OfflineDownload(
                key = "k2",
                bookId = 1L,
                chapterId = 11L,
                bookTitle = "三体",
                chapterTitle = "第 2 章",
                audioBookId = "ab1",
                itemId = "i2",
                toneId = "0",
                state = OfflineDownload.RUNNING,
                bytes = 1_500_000L,
                saveText = false,
            ),
            OfflineDownload(
                key = "k3",
                bookId = 2L,
                chapterId = 20L,
                bookTitle = "长安的荔枝",
                chapterTitle = "第 1 章",
                audioBookId = "ab2",
                itemId = "i3",
                toneId = "0",
                state = OfflineDownload.QUEUED,
                bytes = -10L,
                saveText = false,
            ),
            OfflineDownload(
                key = "k4",
                bookId = 2L,
                chapterId = 21L,
                bookTitle = "长安的荔枝",
                chapterTitle = "第 2 章",
                audioBookId = "ab2",
                itemId = "i4",
                toneId = "0",
                state = OfflineDownload.FAILED,
                bytes = 500L,
                saveText = false,
            ),
        )

        val brief = ProfileViewModel.summarizeBookDownloads(rows)
        assertEquals(1, brief.completedChapters)
        assertEquals(2, brief.activeCount)
        assertEquals(5_500_500L, brief.downloadedBytes)
    }

    @Test
    fun durationFormatters_handleZeroMinutesWholeAndFractionalHours() {
        assertEquals("0 分钟", formatProfileDuration(0L))
        assertEquals("<1 分钟", formatProfileDuration(30_000L))
        assertEquals("45 分钟", formatProfileDuration(45 * 60_000L))
        assertEquals("2 小时", formatProfileDuration(2 * 3_600_000L))
        assertEquals("2.5 小时", formatProfileDuration((2.5 * 3_600_000L).toLong()))

        assertEquals("0" to "分钟", splitProfileDuration(0L))
        assertEquals("<1" to "分钟", splitProfileDuration(10_000L))
        assertEquals("18" to "分钟", splitProfileDuration(18 * 60_000L))
        assertEquals("3" to "小时", splitProfileDuration(3 * 3_600_000L))
        assertEquals("1.2" to "小时", splitProfileDuration((1.25 * 3_600_000L).toLong()))
    }

    @Test
    fun formatProfileQuotaDisplay_separatesUnlimitedTodayBadgeCleanly() {
        assertEquals(
            ProfileQuotaDisplay(durationText = "25 小时 18 分钟", unlimitedToday = true),
            formatProfileQuotaDisplay(remainingSeconds = 25 * 3600L + 18 * 60L, newDevice = false),
        )
        assertEquals(
            ProfileQuotaDisplay(durationText = "20 小时", unlimitedToday = true),
            formatProfileQuotaDisplay(remainingSeconds = 20 * 3600L + 1, newDevice = false),
        )
        assertEquals(
            ProfileQuotaDisplay(durationText = "20 小时", unlimitedToday = false),
            formatProfileQuotaDisplay(remainingSeconds = 20 * 3600L, newDevice = false),
        )
        assertEquals(
            ProfileQuotaDisplay(durationText = "14 小时 20 分钟", unlimitedToday = false),
            formatProfileQuotaDisplay(remainingSeconds = 14 * 3600L + 20 * 60L, newDevice = false),
        )
        assertEquals(
            ProfileQuotaDisplay(durationText = "新设备畅听", unlimitedToday = false),
            formatProfileQuotaDisplay(remainingSeconds = 0L, newDevice = true),
        )
        assertEquals(
            ProfileQuotaDisplay(durationText = "0 分钟", unlimitedToday = false),
            formatProfileQuotaDisplay(remainingSeconds = 0L, newDevice = false),
        )
    }
}
