package com.tingxia.app.ximalaya

import com.tingxia.app.data.remote.ximalaya.XimalayaEndpoints
import com.tingxia.app.data.repo.ChapterTextRepository
import io.github.marckuku.listentime.core.account.AccountRecord
import io.github.marckuku.listentime.core.account.AccountSnapshot
import io.github.marckuku.listentime.core.account.AccountSnapshotCodec
import io.github.marckuku.listentime.core.account.BalanceLocks
import io.github.marckuku.listentime.core.account.DebitState
import io.github.marckuku.listentime.core.account.UsageLedger
import io.github.marckuku.listentime.core.account.UsageService
import io.github.marckuku.listentime.core.account.UsageState
import io.github.marckuku.listentime.core.account.UsageStore
import io.github.marckuku.listentime.core.model.Credentials
import io.github.marckuku.listentime.core.model.Quota
import io.github.marckuku.listentime.core.model.XmlyException
import io.github.marckuku.listentime.core.protocol.XmlyCrypto
import io.github.marckuku.listentime.core.protocol.validatePlaybackUrl
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class XimalayaIntegrationTest {

    @Test
    fun endpoints_parseTrackAndAlbumIdFromStreamUri() {
        val uri = XimalayaEndpoints.streamUri("54321", "987654")
        assertEquals("ximalaya://track/987654?albumId=54321", uri)
        assertEquals("987654", XimalayaEndpoints.parseTrackIdFromUri(uri))
        assertEquals("54321", XimalayaEndpoints.parseAlbumIdFromUri(uri))
        assertNull(XimalayaEndpoints.parseAlbumIdFromUri("https://example.com/track/1"))
    }

    @Test
    fun validatePlaybackUrl_upgradesHttpXmcdnToHttpsAndRejectsPreview() {
        val upgraded = validatePlaybackUrl("http://aod.cos.tx.xmcdn.com/storages/test/sample.mp3")
        assertEquals("https", upgraded.scheme)
        assertEquals(443, upgraded.port)
        assertEquals("https://aod.cos.tx.xmcdn.com/storages/test/sample.mp3", upgraded.toString())

        val protocolRelative = validatePlaybackUrl("//audiopay.cos.tx.xmcdn.com/download/1.0.0/demo.m4a")
        assertEquals("https://audiopay.cos.tx.xmcdn.com/download/1.0.0/demo.m4a", protocolRelative.toString())

        var previewCode: String? = null
        try {
            validatePlaybackUrl("http://aod.cos.tx.xmcdn.com/storages/demo_preview_30.mp3")
        } catch (e: XmlyException) {
            previewCode = e.code
        }
        assertEquals("preview_only", previewCode)
    }

    @Test
    fun credentials_parseCookieAndJsonAndRoundTripSnapshotCodec() {
        val fromCookie = Credentials.parse(
            "1&_token=12345678&abc_XYZ-99; 1&_device=android&dev-001-xyz&3.4.10; impl=com.ximalaya.ting.lite",
        )
        assertEquals("12345678", fromCookie.uid)
        assertEquals("dev-001-xyz", fromCookie.deviceId)
        assertTrue(fromCookie.cookie.contains("1&_token=12345678&abc_XYZ-99"))

        val fromJson = Credentials.parse(
            """{"token":"12345678&abc_XYZ-99","device_id":"dev-001-xyz"}""",
        )
        assertEquals(fromCookie.identity, fromJson.identity)

        val record = AccountRecord(
            identity = fromCookie.identity,
            uid = fromCookie.uid,
            deviceHint = "…-xyz",
            credentials = fromCookie,
            quota = Quota(remainingSeconds = 5400L, newDevice = false, checkedAt = Instant.ofEpochMilli(1_700_000_000_000L)),
            rewardPaused = false,
            usage = UsageState(debtSeconds = 12.5),
        )
        val snapshot = AccountSnapshot(
            records = listOf(record),
            primaryIdentity = fromCookie.identity,
            autoClaim = true,
        )
        val encoded = AccountSnapshotCodec.encode(snapshot)
        val decoded = AccountSnapshotCodec.decode(encoded)
        assertEquals(1, decoded.records.size)
        assertEquals(fromCookie.identity, decoded.primaryIdentity)
        assertTrue(decoded.autoClaim)
        assertEquals(5400L, decoded.records.first().quota.remainingSeconds)
        assertEquals(12.5, decoded.records.first().usage.debtSeconds, 0.001)
    }

    @Test
    fun xmlyCrypto_encryptDecryptAndTicketGenerationWork() {
        val payload = buildJsonObject {
            put("trackId", "12345")
            put("ts", 1_700_000_000_000L)
        }
        val cipher = XmlyCrypto.encrypt(payload, XmlyCrypto.PlayKey)
        val decrypted = XmlyCrypto.decrypt(cipher, XmlyCrypto.PlayKey)
        assertTrue(decrypted.contains("\"trackId\":\"12345\""))

        val creds = Credentials("998877&token-val", "device-abc-123")
        val ticket = XmlyCrypto.freshTicket(creds)
        assertTrue(ticket.startsWith("TAC"))
        assertTrue(ticket.length > 60)
    }

    @Test
    fun usageLedger_prepayDebitsListeningTimeOnceAndStoresReceipt() = runBlocking {
        val creds = Credentials("887766&tok123", "device-999")
        var remaining = 3600L
        var debitCalls = 0
        val states = mutableMapOf(creds.identity to UsageState())
        val store = object : UsageStore {
            override val identities: List<String> get() = states.keys.toList()
            override fun usage(identity: String): UsageState? = states[identity]
            override fun credentials(identity: String): Credentials? = if (identity == creds.identity) creds else null
            override suspend fun updateUsage(identity: String, update: (UsageState) -> UsageState) {
                states[identity] = update(states[identity] ?: UsageState())
            }
        }
        val service = object : UsageService {
            override suspend fun quota(credentials: Credentials): Quota =
                Quota(remaining, newDevice = false, checkedAt = Instant.ofEpochMilli(1_700_000_000_000L))

            override suspend fun debit(credentials: Credentials, seconds: Int, newDevice: Boolean): Quota {
                debitCalls++
                remaining = (remaining - seconds).coerceAtLeast(0L)
                return Quota(remaining, newDevice = newDevice, checkedAt = Instant.ofEpochMilli(1_700_000_001_000L))
            }
        }
        val ledger = UsageLedger(store = store, service = service, locks = BalanceLocks())
        ledger.load()

        val receipt = ledger.prepay(
            identity = creds.identity,
            taskId = "ximalaya_111_222",
            trackId = "222",
            durationSeconds = 180.0,
            requiresReward = true,
            userConfirmed = true,
        )
        assertNotNull(receipt)
        assertEquals(DebitState.Confirmed, receipt!!.state)
        assertEquals(180, receipt.seconds)
        assertEquals(3420L, remaining)
        assertEquals(1, debitCalls)

        // Second prepay for same trackId reuses existing receipt without double-charging
        val second = ledger.prepay(
            identity = creds.identity,
            taskId = "ximalaya_111_222",
            trackId = "222",
            durationSeconds = 180.0,
            requiresReward = true,
            userConfirmed = true,
        )
        assertNotNull(second)
        assertEquals(receipt.operationId, second!!.operationId)
        assertEquals(1, debitCalls)
    }

    @Test
    fun manuscriptParser_supportsTimedLrcAndPlainHtmlDraft() {
        val lrc = """
            [00:01.50]大家好，欢迎收听本期节目
            [00:05.20]今天我们聊一聊三体里的黑暗森林法则
            [00:12.00]第一条公理是生存是文明的第一需要
        """.trimIndent()
        val synced = ChapterTextRepository.parseXimalayaManuscript("第一集", lrc)
        assertNotNull(synced)
        assertTrue(synced!!.synced)
        assertEquals(3, synced.paragraphs.size)
        assertEquals(3, synced.sentences.size)
        assertEquals(1_500L, synced.sentences[0].startMs)
        assertEquals(5_200L, synced.sentences[0].endMs)
        assertEquals(5_200L, synced.sentences[1].startMs)

        val htmlDraft = "<p>第一段内容&nbsp;测试</p><br/><p>第二段内容 &amp; 结束</p>"
        val plain = ChapterTextRepository.parseXimalayaManuscript("第二集", htmlDraft)
        assertNotNull(plain)
        assertFalse(plain!!.synced)
        assertEquals(2, plain.paragraphs.size)
        assertEquals("第一段内容 测试", plain.paragraphs[0].text)
        assertEquals("第二段内容 & 结束", plain.paragraphs[1].text)
    }

    @Test
    fun errorMapper_mapsKnownCodesAndFormatsQuota() {
        assertTrue(XimalayaErrorMapper.messageFor(XmlyException("insufficient_quota")).contains("听时余额不足"))
        assertTrue(XimalayaErrorMapper.messageFor(XmlyException("login_expired")).contains("失效"))
        assertEquals("1 小时 30 分钟", XimalayaErrorMapper.formatQuotaSeconds(5400L, newDevice = false))
        assertEquals("新设备畅听", XimalayaErrorMapper.formatQuotaSeconds(0L, newDevice = true))
    }
}
