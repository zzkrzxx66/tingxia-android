package io.github.marckuku.listentime.core.account

import io.github.marckuku.listentime.core.model.Credentials
import io.github.marckuku.listentime.core.model.Quota
import io.github.marckuku.listentime.core.model.XmlyException
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageLedgerQuotaTest {
    private class Fixture : AccountStore, UsageService {
        val credentials = Credentials("123456&test", "device-test-001")
        val id = credentials.identity
        val locks = BalanceLocks()
        val repository = AccountRepository(this, { quota(it) }, {}, locks)
        var seconds = 0L
        var balance = 3600L
        var snapshot = AccountSnapshot()
        var writes = 0
        val reports = mutableListOf<Int>()
        var offline = false
        var onDebit: suspend (Int) -> Unit = { balance -= it }
        val ledger = UsageLedger(repository, this, locks, monotonicNanos = { seconds * 1_000_000_000L })
        val shown: Quota get() = (repository.state.value as AccountsState.Ready).accounts.single { it.primary }.quota

        override suspend fun read() = snapshot
        override suspend fun write(snapshot: AccountSnapshot) {
            this.snapshot = snapshot
            writes++
        }

        override suspend fun quota(credentials: Credentials): Quota {
            if (offline) throw XmlyException("network_error")
            return Quota(balance, false, Instant.ofEpochSecond(seconds))
        }
        override suspend fun debit(credentials: Credentials, seconds: Int, newDevice: Boolean): Quota {
            reports += seconds
            onDebit(seconds)
            return quota(credentials)
        }

        suspend fun login() {
            repository.load()
            repository.importCredentials(credentials, makePrimary = true)
            ledger.load()
        }

        suspend fun play() {
            ledger.startWatch(id, "101", requiresReward = true)
            ledger.recordPlaybackState(playing = true, buffering = false)
        }
    }

    @Test
    fun periodicSettlementAndPausePublishConfirmedBalancesAndSurviveRestart() = runTest {
        with(Fixture()) {
            login()
            play()
            seconds = 119
            ledger.sampleCurrentState()
            assertTrue(reports.isEmpty())
            assertEquals(3600L, shown.remainingSeconds)
            seconds = 120
            ledger.sampleCurrentState()
            assertEquals(listOf(120), reports)
            assertEquals(3480L, balance)
            assertEquals(3480L, shown.remainingSeconds)
            assertEquals(Instant.ofEpochSecond(120), shown.checkedAt)
            seconds = 150
            ledger.observe(playing = false, buffering = false)
            seconds = 450
            ledger.stopWatch()
            assertEquals(listOf(120, 30), reports)
            assertEquals(3450L, shown.remainingSeconds)
            val restored = AccountSnapshotCodec.decode(AccountSnapshotCodec.encode(snapshot)).records.single()
            assertEquals(3450L, restored.quota.remainingSeconds)
            assertFalse(restored.usage.blocked)
            assertEquals(0.0, restored.usage.debtSeconds, 0.0)
        }
    }

    @Test
    fun downloadUsesServerBalanceAndDoesNotChargeAgainForTheSameReceipt() = runTest {
        with(Fixture()) {
            login()
            onDebit = { balance = 3555L }
            repeat(2) {
                ledger.prepay(id, "download-101", "101", 90.0, requiresReward = true, userConfirmed = true)
            }
            assertEquals(listOf(90), reports)
            assertEquals(3555L, shown.remainingSeconds)
            assertEquals(3555L, snapshot.records.single().usage.receipts.single().balanceAfter)
        }
    }

    @Test
    fun balanceReadUpdatesOnlyTheMatchingAccountAndSkipsRedundantWrites() = runTest {
        with(Fixture()) {
            login()
            val other = Credentials("654321&test", "device-test-002")
            repository.importCredentials(other, makePrimary = false)
            seconds = 5
            balance = 2400L
            ledger.queryQuota(other.identity)
            val afterRead = writes
            ledger.queryQuota(other.identity)
            assertEquals(afterRead, writes)
            assertEquals(3600L, shown.remainingSeconds)
            assertEquals(2400L, snapshot.records.single { it.identity == other.identity }.quota.remainingSeconds)
        }
    }

    @Test
    fun uncertainReportUsesNextSuccessfulReadWithoutReplayingTheDebit() = runTest {
        with(Fixture()) {
            login()
            play()
            onDebit = {
                balance -= it
                throw XmlyException("network_error")
            }
            seconds = 97
            ledger.observe(playing = false, buffering = false)
            ledger.stopWatch()
            assertEquals(listOf(97), reports)
            assertEquals(3503L, shown.remainingSeconds)
            assertFalse(ledger.isBlocked(id))
        }
    }

    @Test
    fun disconnectedReportKeepsLastKnownBalanceUntilReconciled() = runTest {
        with(Fixture()) {
            login()
            play()
            onDebit = {
                balance -= it
                offline = true
                throw XmlyException("network_error")
            }
            seconds = 100
            ledger.observe(playing = false, buffering = false)
            assertTrue(ledger.isBlocked(id))
            assertEquals(3600L, shown.remainingSeconds)
            offline = false
            seconds = 150
            ledger.queryQuota(id)
            ledger.stopWatch()
            assertEquals(listOf(100), reports)
            assertEquals(3500L, shown.remainingSeconds)
            assertFalse(ledger.isBlocked(id))
        }
    }

    @Test
    fun lateResultDoesNotRollBackRenewedAccountOrReplayTheReport() = runTest {
        with(Fixture()) {
            login()
            play()
            onDebit = {
                balance = 8100L
                repository.importCredentials(Credentials("123456&renewed", "device-test-001"), true)
                balance = 3500L
            }
            seconds = 100
            ledger.observe(playing = false, buffering = false)
            ledger.stopWatch()
            assertEquals(listOf(100), reports)
            assertEquals(8100L, shown.remainingSeconds)
            assertFalse(ledger.isBlocked(id))
        }
    }

    @Test
    fun bufferingIsExcludedAndSpeedChangesUseElapsedPlaybackOnly() = runTest {
        with(Fixture()) {
            login()
            play()
            seconds = 15
            ledger.recordPlaybackState(playing = true, buffering = true)
            seconds = 45
            ledger.recordPlaybackState(playing = true, buffering = false, speed = 2.0)
            seconds = 75
            ledger.stopWatch()
            assertEquals(listOf(75), reports)
            assertEquals(3525L, shown.remainingSeconds)
        }
    }

    @Test
    fun freeAndPrepaidTracksStayUnmeteredAndFreeDayBoundaryFollowsExistingLedgerRule() = runTest {
        with(Fixture()) {
            balance = 72_001L
            login()
            ledger.startWatch(id, "101", requiresReward = false)
            ledger.recordPlaybackState(true, false)
            seconds = 60
            ledger.startWatch(id, "102", requiresReward = true, prepaid = true)
            ledger.recordPlaybackState(true, false)
            seconds = 120
            play()
            seconds = 240
            ledger.sampleCurrentState()
            assertTrue(reports.isEmpty())
            assertEquals(72_001L, shown.remainingSeconds)
            balance = 72_000L
            seconds = 360
            ledger.sampleCurrentState()
            assertEquals(listOf(120), reports)
            assertEquals(71_880L, shown.remainingSeconds)
        }
    }
}
