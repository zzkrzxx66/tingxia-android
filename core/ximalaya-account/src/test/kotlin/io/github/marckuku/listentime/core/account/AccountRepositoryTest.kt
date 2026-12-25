package io.github.marckuku.listentime.core.account

import io.github.marckuku.listentime.core.model.Credentials
import io.github.marckuku.listentime.core.model.Quota
import io.github.marckuku.listentime.core.model.XmlyException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class AccountRepositoryTest {

    private class InMemoryAccountStore(initial: AccountSnapshot = AccountSnapshot()) : AccountStore {
        var current: AccountSnapshot = initial
        override suspend fun read(): AccountSnapshot = current
        override suspend fun write(snapshot: AccountSnapshot) {
            current = snapshot
        }
    }

    @Test
    fun markExpiredUpdatesStateAndClearsPrimaryCredentialsUntilRecoveredInPlace() = runTest {
        val credsV1 = Credentials("123456&token_v1", "device-orig-001")
        val credsV2SameDevice = Credentials("123456&token_v2", "device-orig-001")
        assertEquals(credsV1.identity, credsV2SameDevice.identity)

        val store = InMemoryAccountStore()
        val repo = AccountRepository(
            store = store,
            quotaReader = { Quota(remainingSeconds = 3600L, newDevice = false, checkedAt = Instant.ofEpochMilli(1_700_000_000_000L)) },
            rewards = {},
        )
        repo.load()
        repo.importCredentials(credsV1, makePrimary = true)

        val before = repo.state.value as AccountsState.Ready
        assertEquals(1, before.accounts.size)
        assertFalse(before.accounts.single().expired)
        assertNotNull(repo.primaryCredentials())

        // Marking an unknown identity is a safe no-op
        repo.markExpired("0".repeat(64))
        assertNotNull(repo.primaryCredentials())

        // Marking the active account expired publishes expired=true and clears primaryCredentials()
        repo.markExpired(credsV1.identity)
        val afterExpired = repo.state.value as AccountsState.Ready
        assertTrue(afterExpired.accounts.single().expired)
        assertNull(repo.primaryCredentials())

        // Recovering with same deviceId updates the account in-place (no duplicate zombie account)
        repo.importCredentials(credsV2SameDevice, makePrimary = false, recoveryIdentity = credsV1.identity)
        val afterRecover = repo.state.value as AccountsState.Ready
        assertEquals(1, afterRecover.accounts.size)
        assertFalse(afterRecover.accounts.single().expired)
        assertEquals(credsV2SameDevice.token, repo.primaryCredentials()?.token)
    }

    @Test
    fun topUpRespectsMaxClaimsLimitForFastPlaybackUnblock() = runTest {
        val creds = Credentials("654321&tok_abc", "device-topup-1")
        var remainingSeconds = 0L
        var claimCalls = 0
        var pauseCalls = 0

        val store = InMemoryAccountStore()
        val repo = AccountRepository(
            store = store,
            quotaReader = {
                Quota(
                    remainingSeconds = remainingSeconds,
                    newDevice = false,
                    checkedAt = Instant.ofEpochMilli(1_700_000_000_000L + claimCalls * 1000L),
                )
            },
            rewards = {
                claimCalls++
                remainingSeconds += 1_800L
            },
            pauseBetweenClaims = { pauseCalls++ },
        )
        repo.load()
        repo.importCredentials(creds, makePrimary = true)
        repo.setAutoClaim(true)

        // Quick top-up with maxClaims = 1 claims only once instead of looping all the way to 14400s
        assertEquals(TopUpOutcome.CLAIMED, repo.topUp(creds.identity, maxClaims = 1))
        assertEquals(1, claimCalls)
        assertEquals(0, pauseCalls)
        assertEquals(1_800L, (repo.state.value as AccountsState.Ready).accounts.single().quota.remainingSeconds)

        // Full background top-up finishes topping up to 14400s (7 more claims)
        assertEquals(TopUpOutcome.CLAIMED, repo.topUp(creds.identity))
        assertEquals(8, claimCalls)
        assertEquals(6, pauseCalls)
        assertEquals(14_400L, (repo.state.value as AccountsState.Ready).accounts.single().quota.remainingSeconds)
    }

    @Test
    fun topUpDoesNotPermanentlyPauseOnTransientPostClaimQueryError() = runTest {
        val creds = Credentials("889900&tok_net", "device-net-1")
        var queryCount = 0
        var claimCalls = 0

        val repo = AccountRepository(
            store = InMemoryAccountStore(),
            quotaReader = {
                queryCount++
                if (queryCount == 3) {
                    // Post-claim balance read fails transiently after import (1) + pre-check (2)
                    throw XmlyException("network_error")
                }
                Quota(remainingSeconds = 0L, newDevice = false, checkedAt = Instant.ofEpochMilli(1_700_000_000_000L))
            },
            rewards = { claimCalls++ },
            pauseBetweenClaims = {},
        )
        repo.load()
        repo.importCredentials(creds, makePrimary = true)
        repo.setAutoClaim(true)

        val outcome = repo.topUp(creds.identity, maxClaims = 3)
        assertEquals(TopUpOutcome.QUERY_FAILED, outcome)
        assertEquals(1, claimCalls)
        assertFalse((repo.state.value as AccountsState.Ready).accounts.single().rewardPaused)
    }

    @Test
    fun topUpPausesOnClaimRejectionAndReturnsNoGrowthWhenBalanceFlat() = runTest {
        val credsFlat = Credentials("111222&tok_flat", "device-flat-1")
        val repoFlat = AccountRepository(
            store = InMemoryAccountStore(),
            quotaReader = { Quota(remainingSeconds = 600L, newDevice = false, checkedAt = Instant.ofEpochMilli(1_700_000_000_000L)) },
            rewards = {},
            pauseBetweenClaims = {},
        )
        repoFlat.load()
        repoFlat.importCredentials(credsFlat, makePrimary = true)
        repoFlat.setAutoClaim(true)
        assertEquals(TopUpOutcome.NO_GROWTH, repoFlat.topUp(credsFlat.identity, maxClaims = 3))
        assertFalse((repoFlat.state.value as AccountsState.Ready).accounts.single().rewardPaused)

        val credsRej = Credentials("333444&tok_rej", "device-rej-1")
        val repoRej = AccountRepository(
            store = InMemoryAccountStore(),
            quotaReader = { Quota(remainingSeconds = 600L, newDevice = false, checkedAt = Instant.ofEpochMilli(1_700_000_000_000L)) },
            rewards = { throw XmlyException("reward_rejected", definitive = true) },
            pauseBetweenClaims = {},
        )
        repoRej.load()
        repoRej.importCredentials(credsRej, makePrimary = true)
        repoRej.setAutoClaim(true)
        assertEquals(TopUpOutcome.PAUSED, repoRej.topUp(credsRej.identity, maxClaims = 3))
        assertTrue((repoRej.state.value as AccountsState.Ready).accounts.single().rewardPaused)
    }

    @Test
    fun markExpiredIgnoresStaleCacheIdentityAfterRenewal() = runTest {
        val credsV1 = Credentials("778899&token_old", "device-same-1")
        val credsV2 = Credentials("778899&token_new", "device-same-1")
        assertEquals(credsV1.identity, credsV2.identity)
        assertTrue(credsV1.cacheIdentity != credsV2.cacheIdentity)

        val store = InMemoryAccountStore()
        val repo = AccountRepository(
            store = store,
            quotaReader = { Quota(remainingSeconds = 7200L, newDevice = false, checkedAt = Instant.ofEpochMilli(1_700_000_000_000L)) },
            rewards = {},
        )
        repo.load()
        repo.importCredentials(credsV1, makePrimary = true)
        repo.importCredentials(credsV2, makePrimary = true, recoveryIdentity = credsV1.identity)

        // Stale in-flight request from V1 reporting login_expired must NOT expire the renewed V2 login
        repo.markExpired(credsV1.identity, expectedCacheIdentity = credsV1.cacheIdentity)
        val afterStale = repo.state.value as AccountsState.Ready
        assertFalse(afterStale.accounts.single().expired)
        assertEquals(credsV2.token, repo.primaryCredentials()?.token)

        // Matching V2 cacheIdentity properly expires the account
        repo.markExpired(credsV2.identity, expectedCacheIdentity = credsV2.cacheIdentity)
        val afterCurrent = repo.state.value as AccountsState.Ready
        assertTrue(afterCurrent.accounts.single().expired)
        assertNull(repo.primaryCredentials())
    }
}
