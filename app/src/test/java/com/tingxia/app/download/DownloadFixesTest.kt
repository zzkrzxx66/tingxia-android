package com.tingxia.app.download

import com.tingxia.app.data.remote.FqChapterTimeline
import com.tingxia.app.data.remote.FqTimelineParagraph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFixesTest {

    @Test
    fun offlineTimelineCodec_probeHeaderExtractsSyncedWithoutParsingWholeFile() {
        val hugeParagraphs = (0 until 500).map { i ->
            FqTimelineParagraph(order = i, index = i, isTitle = i == 0, text = "正文段落内容$i " + "x".repeat(400))
        }
        val timeline = FqChapterTimeline(
            title = "第一章 测试",
            synced = true,
            paragraphs = hugeParagraphs,
            sentences = emptyList(),
        )
        val encoded = OfflineTimelineCodec.encode(timeline)
        assertTrue(encoded.length > 100_000)
        assertEquals(timeline, OfflineTimelineCodec.decode(encoded))
        val prefix = encoded.take(4 * 1024)
        val meta = OfflineTimelineCodec.probeHeader(prefix)
        assertNotNull(meta)
        assertTrue(meta!!.synced)

        val unsyncedEncoded = OfflineTimelineCodec.encode(timeline.copy(synced = false))
        val unsyncedMeta = OfflineTimelineCodec.probeHeader(unsyncedEncoded.take(4 * 1024))
        assertNotNull(unsyncedMeta)
        assertFalse(unsyncedMeta!!.synced)
    }

    @Test
    fun offlineTimelineCodec_probeHeaderRejectsUnsupportedVersionOrInvalidPrefix() {
        assertNull(OfflineTimelineCodec.probeHeader("not json"))
        assertNull(OfflineTimelineCodec.probeHeader("""{"version":2,"synced":true}"""))
        assertNull(OfflineTimelineCodec.probeHeader("""{"version":1,"title":"missing synced"}"""))
    }

    @Test
    fun offlineTimelineCodec_isPlausibleJsonTailDetectsTruncatedFiles() {
        assertTrue(OfflineTimelineCodec.isPlausibleJsonTail("""...,"sentences":[]}"""))
        assertTrue(OfflineTimelineCodec.isPlausibleJsonTail("""...,"sentences":[]}  """))
        assertFalse(OfflineTimelineCodec.isPlausibleJsonTail("""...,"sentences":[{"start":0"""))
        assertFalse(OfflineTimelineCodec.isPlausibleJsonTail(""))
    }

    @Test
    fun evaluateNetworkAvailability_handlesWifiOnlyMeteredSwitch() {
        assertEquals(
            DownloadRepository.NetworkCheckResult.METERED_BLOCKED,
            DownloadRepository.evaluateNetworkAvailability(
                hasInternet = true,
                isValidated = true,
                isNotMetered = false,
                wifiOnly = true,
            ),
        )
        assertEquals(
            DownloadRepository.NetworkCheckResult.ALLOWED,
            DownloadRepository.evaluateNetworkAvailability(
                hasInternet = true,
                isValidated = true,
                isNotMetered = false,
                wifiOnly = false,
            ),
        )
        assertEquals(
            DownloadRepository.NetworkCheckResult.ALLOWED,
            DownloadRepository.evaluateNetworkAvailability(
                hasInternet = true,
                isValidated = true,
                isNotMetered = true,
                wifiOnly = true,
            ),
        )
        assertEquals(
            DownloadRepository.NetworkCheckResult.NO_NETWORK,
            DownloadRepository.evaluateNetworkAvailability(
                hasInternet = true,
                isValidated = false,
                isNotMetered = true,
                wifiOnly = false,
            ),
        )
        // Pre-check (requireValidated = false) allows domestic/VPN networks whose gstatic probe failed.
        assertEquals(
            DownloadRepository.NetworkCheckResult.ALLOWED,
            DownloadRepository.evaluateNetworkAvailability(
                hasInternet = true,
                isValidated = false,
                isNotMetered = true,
                wifiOnly = true,
                requireValidated = false,
            ),
        )
        assertEquals(
            DownloadRepository.NetworkCheckResult.METERED_BLOCKED,
            DownloadRepository.evaluateNetworkAvailability(
                hasInternet = true,
                isValidated = false,
                isNotMetered = false,
                wifiOnly = true,
                requireValidated = false,
            ),
        )
    }

    @Test
    fun resolveGroupExpanded_usesExplicitIntentAcrossDefaultFlips() {
        val key = "FQNOVEL/100/0"
        // Initially follows defaultExpanded when no override exists.
        assertTrue(resolveGroupExpanded(key, defaultExpanded = true, overrides = emptyMap()))
        assertFalse(resolveGroupExpanded(key, defaultExpanded = false, overrides = emptyMap()))

        // User explicitly collapsed the group; even if defaultExpanded changes, it stays collapsed.
        val collapsed = mapOf(key to false)
        assertFalse(resolveGroupExpanded(key, defaultExpanded = true, overrides = collapsed))
        assertFalse(resolveGroupExpanded(key, defaultExpanded = false, overrides = collapsed))

        // User explicitly expanded the group; stays expanded regardless of defaultExpanded.
        val expanded = mapOf(key to true)
        assertTrue(resolveGroupExpanded(key, defaultExpanded = false, overrides = expanded))
        assertTrue(resolveGroupExpanded(key, defaultExpanded = true, overrides = expanded))
    }

    @Test
    fun isDownloadFailedRow_matchesFailedAndTextErrorOnly() {
        val base = OfflineDownload(
            key = "fqnovel_1_0_1",
            bookId = 1L,
            chapterId = 1L,
            bookTitle = "Book",
            chapterTitle = "Ch 1",
            audioBookId = "1",
            itemId = "1",
            toneId = "0",
        )
        assertTrue(isDownloadFailedRow(base.copy(state = OfflineDownload.FAILED)))
        assertTrue(isDownloadFailedRow(base.copy(state = OfflineDownload.COMPLETED, textError = "正文未保存")))
        // Transient network-waiting queued rows are NOT failed rows.
        assertFalse(isDownloadFailedRow(base.copy(state = OfflineDownload.QUEUED, error = "等待网络恢复")))
        assertFalse(isDownloadFailedRow(base.copy(state = OfflineDownload.PAUSED)))
        assertFalse(isDownloadFailedRow(base.copy(state = OfflineDownload.COMPLETED)))
    }

    @Test
    fun downloadGroupKeyAndVoiceLabel_preventXimalayaFqNovelCollision() {
        val xmlyRow = OfflineDownload(
            key = "ximalaya_12345_999",
            bookId = 1L,
            chapterId = 10L,
            bookTitle = "喜马拉雅专辑",
            chapterTitle = "第 1 集",
            audioBookId = "12345",
            itemId = "999",
            toneId = "0",
        )
        val fqRow = OfflineDownload(
            key = "fqnovel_12345_0_999",
            bookId = 2L,
            chapterId = 20L,
            bookTitle = "番茄有声书",
            chapterTitle = "第 1 章",
            audioBookId = "12345",
            itemId = "999",
            toneId = "0",
        )
        val fqTtsRow = fqRow.copy(key = "fqnovel_12345_74_999", toneId = "74")

        assertNotEquals(downloadGroupKey(xmlyRow), downloadGroupKey(fqRow))
        assertEquals("XIMALAYA/12345/0", downloadGroupKey(xmlyRow))
        assertEquals("FQNOVEL/12345/0", downloadGroupKey(fqRow))
        assertEquals("喜马拉雅", downloadVoiceLabel(xmlyRow))
        assertEquals("番茄 · 真人演播", downloadVoiceLabel(fqRow))
        assertEquals("番茄 · 朗读音色 74", downloadVoiceLabel(fqTtsRow))
    }
}
