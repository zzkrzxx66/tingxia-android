package io.github.marckuku.listentime.core.account

import io.github.marckuku.listentime.core.model.Credentials
import io.github.marckuku.listentime.core.model.Quota
import io.github.marckuku.listentime.core.model.XmlyException
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Outcome of one [AccountRepository.topUp] pass so schedulers can apply appropriate backoff. */
enum class TopUpOutcome {
    SKIPPED_INELIGIBLE,
    SUFFICIENT,
    CLAIMED,
    NO_GROWTH,
    PAUSED,
    EXPIRED,
    QUERY_FAILED,
}

/**
 * One application-scoped writer. Verification never mounts a candidate account. Persist first,
 * publish second: failed validation/storage leaves the previous selection and credentials intact.
 * Media and ledger integrations must pause/settle their producers before invoking removal or renewal.
 */
class AccountRepository(
    private val store: AccountStore,
    private val quotaReader: QuotaReader,
    private val rewards: RewardClaimer,
    private val locks: BalanceLocks = BalanceLocks(),
    private val pauseBetweenClaims: suspend () -> Unit = {
        delay(Random.nextLong(MinClaimIntervalMs, MaxClaimIntervalMs + 1L))
    },
) : UsageStore {
    private val mutex = Mutex()
    // Written only under [mutex]; the automatic top-up reads it without the lock to notice a change of mind.
    @Volatile private var snapshot: AccountSnapshot? = null
    private val expired: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val mutableState = MutableStateFlow<AccountsState>(AccountsState.Loading)
    val state = mutableState.asStateFlow()

    suspend fun load() = mutex.withLock {
        if (snapshot != null) return@withLock
        mutableState.value = AccountsState.Loading
        try {
            val loaded = store.read()
            AccountSnapshotCodec.validate(loaded)
            snapshot = loaded
            publish(loaded)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Corruption/key loss is not a first run. Preserve the file and prohibit writes.
            mutableState.value = AccountsState.Unavailable
        }
    }

    /**
     * The primary account's login, for reads that differ by account. Null when there is none or its login has
     * expired; callers then browse anonymously. The login never leaves the process.
     */
    suspend fun primaryCredentials(): Credentials? = mutex.withLock {
        val current = snapshot ?: return@withLock null
        current.records.firstOrNull { it.identity == current.primaryIdentity && it.identity !in expired }?.credentials
    }

    suspend fun importCredentials(input: String, makePrimary: Boolean, recoveryIdentity: String? = null) =
        importCredentials(Credentials.parse(input), makePrimary, recoveryIdentity)

    suspend fun importCredentials(credentials: Credentials, makePrimary: Boolean, recoveryIdentity: String? = null) = mutex.withLock {
        val before = loaded()
        if (recoveryIdentity != null) {
            active(recoveryIdentity)
            if (credentials.identity != recoveryIdentity) throw XmlyException("credential_mismatch", definitive = true)
        }
        val quota = quotaReader.query(credentials)
        currentCoroutineContext().ensureActive()
        val previous = before.records.firstOrNull { it.identity == credentials.identity }
        val record = AccountRecord(
            identity = credentials.identity,
            uid = credentials.uid,
            deviceHint = if (credentials.deviceId.length <= 4) "****" else "…" + credentials.deviceId.takeLast(4),
            credentials = credentials,
            quota = quota,
            rewardPaused = previous?.rewardPaused ?: false,
            usage = previous?.usage ?: UsageState(),
            retained = previous?.retained ?: kotlinx.serialization.json.JsonObject(emptyMap()),
        )
        val records = before.records.toMutableList()
        val index = records.indexOfFirst { it.identity == record.identity }
        if (index < 0) records.add(record) else records[index] = record
        val primary = if (recoveryIdentity == null && (makePrimary || before.primaryIdentity == null)) record.identity else before.primaryIdentity
        commit(before.copy(records = records.toList(), primaryIdentity = primary), clearExpiry = record.identity)
    }

    suspend fun setPrimary(identity: String) = mutex.withLock {
        val before = loaded()
        active(identity)
        if (before.primaryIdentity != identity) commit(before.copy(primaryIdentity = identity))
    }

    suspend fun remove(identity: String) = mutex.withLock {
        val before = loaded()
        active(identity)
        // Keep the record, including future ledger/library metadata; revoke only the login.
        val records = before.records.map { if (it.identity == identity) it.copy(credentials = null) else it }
        val remaining = records.filter { it.credentials != null }
        val primary = if (before.primaryIdentity == identity) {
            (remaining.firstOrNull { it.identity !in expired } ?: remaining.firstOrNull())?.identity
        } else before.primaryIdentity
        commit(before.copy(records = records, primaryIdentity = primary), clearExpiry = identity)
    }

    /**
     * Marks an active account's login as expired (e.g. when playback, library, or profile calls
     * receive `login_expired`) and publishes the updated state to UI observers. When
     * [expectedCacheIdentity] is provided, only expires the account if its current credentials
     * still match that token, preventing stale in-flight requests from invalidating a renewed login.
     */
    suspend fun markExpired(identity: String, expectedCacheIdentity: String? = null) = mutex.withLock {
        val current = snapshot ?: return@withLock
        val record = current.records.firstOrNull { it.identity == identity && it.credentials != null }
            ?: return@withLock
        if (expectedCacheIdentity != null && record.credentials?.cacheIdentity != expectedCacheIdentity) {
            return@withLock
        }
        if (expired.add(identity)) {
            publish(current)
        }
    }

    suspend fun refreshQuota(identity: String) = locks.withLock(identity) {
        val credentials = mutex.withLock {
            val record = active(identity)
            if (identity in expired) throw XmlyException("login_expired", definitive = true)
            requireNotNull(record.credentials)
        }
        // Keep the account store available for playback saves during the network read.
        val quota = try {
            quotaReader.query(credentials)
        } catch (failure: XmlyException) {
            if (failure.code == "login_expired") markExpired(identity, credentials.cacheIdentity)
            throw failure
        }
        mutex.withLock {
            if (active(identity).credentials?.cacheIdentity != credentials.cacheIdentity) {
                throw XmlyException("account_mismatch", definitive = true)
            }
            commit(loaded().withQuota(identity, quota))
        }
    }

    override val identities: List<String> get() = snapshot?.records?.map { it.identity }.orEmpty()

    override fun usage(identity: String): UsageState? = snapshot?.records?.firstOrNull { it.identity == identity }?.usage

    override fun credentials(identity: String): Credentials? = snapshot?.records?.firstOrNull { it.identity == identity }?.credentials

    override suspend fun updateUsage(
        identity: String,
        quota: Quota?,
        expectedCacheIdentity: String?,
        update: (UsageState) -> UsageState,
    ) = mutex.withLock {
        val before = loaded()
        val record = before.records.firstOrNull { it.identity == identity } ?: throw XmlyException("missing_account", definitive = true)
        val next = update(record.usage)
        // A renewed login may have a newer balance. Always finish the journal, even for a stale reply.
        val confirmed = quota?.takeIf {
            record.credentials != null && record.credentials.cacheIdentity == expectedCacheIdentity &&
                !it.checkedAt.isBefore(record.quota.checkedAt)
        } ?: record.quota
        // Avoid rewriting the encrypted file on each unchanged pre-flight balance check.
        if (next == record.usage && confirmed.remainingSeconds == record.quota.remainingSeconds &&
            confirmed.newDevice == record.quota.newDevice) return@withLock
        val updated = record.copy(usage = next, quota = confirmed)
        commit(before.copy(records = before.records.map { if (it.identity == identity) updated else it }))
    }

    suspend fun setAutoClaim(enabled: Boolean) = mutex.withLock {
        val before = loaded()
        if (before.autoClaim != enabled) commit(before.copy(autoClaim = enabled))
    }

    /** The user has checked the official app; claiming may run again. */
    suspend fun resumeRewards(identity: String) = mutex.withLock {
        val before = loaded()
        if (active(identity).rewardPaused) commit(before.withPaused(identity, false))
    }

    /**
     * One claim request, never repeated. Whatever goes wrong after it started, the outcome is unknown, so claiming
     * pauses for this account until [resumeRewards].
     */
    suspend fun claimOnce(identity: String) {
        // The account lock is only ever held briefly: the ledger writes under it while holding the balance lock.
        val credentials = mutex.withLock {
            val record = active(identity)
            if (identity in expired) throw XmlyException("login_expired", definitive = true)
            if (record.rewardPaused) throw XmlyException("reward_paused", definitive = true)
            requireNotNull(record.credentials)
        }
        try {
            locks.withLock(identity) {
                // A claim that failed while this one waited has paused the account.
                if (snapshot?.records?.firstOrNull { it.identity == identity }?.rewardPaused == true) {
                    throw XmlyException("reward_paused", definitive = true)
                }
                rewards.claim(credentials)
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable) { mutex.withLock { recordFailure(identity, failure) } }
            throw failure
        }
        val refreshed = try {
            quotaReader.query(credentials)
        } catch (failure: XmlyException) {
            if (failure.code == "login_expired") {
                withContext(NonCancellable) { mutex.withLock { recordFailure(identity, failure) } }
            }
            throw failure
        }
        mutex.withLock {
            currentCoroutineContext().ensureActive()
            commit(loaded().withQuota(identity, refreshed))
        }
    }
    /**
     * Tops [identity] up from below [LowSeconds] towards [TargetSeconds] while automatic claiming stays enabled and
     * the login is unchanged. Each claim is a single request: a failure stops the loop and pauses the account. The
     * network work runs outside [mutex], so account screens stay responsive while this runs. Consecutive claims are
     * spaced by [pauseBetweenClaims] to avoid burst request patterns.
     */
    suspend fun topUp(identity: String): TopUpOutcome = topUp(identity, MaxClaims)

    suspend fun topUp(identity: String, maxClaims: Int): TopUpOutcome {
        val credentials = mutex.withLock { loaded().eligibleCredentials(identity) }
            ?: return TopUpOutcome.SKIPPED_INELIGIBLE
        fun allowed() = snapshot?.eligibleCredentials(identity)?.cacheIdentity == credentials.cacheIdentity
        var quota = try {
            quotaReader.query(credentials)
        } catch (failure: XmlyException) {
            if (failure.code == "login_expired") withContext(NonCancellable) { mutex.withLock { recordFailure(identity, failure) } }
            throw failure
        }
        if (!allowed()) return TopUpOutcome.SKIPPED_INELIGIBLE
        if (quota.remainingSeconds >= LowSeconds) {
            mutex.withLock {
                if (allowed()) {
                    val saved = loaded().records.firstOrNull { it.identity == identity }?.quota
                    if (saved == null || saved.remainingSeconds != quota.remainingSeconds || saved.newDevice != quota.newDevice) {
                        commit(loaded().withQuota(identity, quota))
                    }
                }
            }
            return TopUpOutcome.SUFFICIENT
        }
        val claimLimit = maxClaims.coerceIn(1, MaxClaims)
        var claimedAny = false
        var noGrowth = false
        var queryFailed = false
        // At most MaxClaims per run, so a one-second reward cannot keep this loop going for ever.
        for (count in 0 until claimLimit) {
            if (!allowed() || quota.remainingSeconds >= TargetSeconds) break
            if (count > 0) {
                pauseBetweenClaims()
                if (!allowed()) break
            }
            val previous = quota.remainingSeconds
            val claimed = try {
                locks.withLock(identity) {
                    if (!allowed()) return@withLock false
                    rewards.claim(credentials)
                    true
                }
            } catch (cancelled: CancellationException) {
                // The listener left; that says nothing about the claim, so it is not held against the account.
                throw cancelled
            } catch (failure: Throwable) {
                withContext(NonCancellable) { mutex.withLock { recordFailure(identity, failure) } }
                if (claimedAny) {
                    mutex.withLock {
                        val current = loaded()
                        if (current.records.any { it.identity == identity }) {
                            commit(current.withQuota(identity, quota))
                        }
                    }
                }
                return if ((failure as? XmlyException)?.code == "login_expired") {
                    TopUpOutcome.EXPIRED
                } else {
                    TopUpOutcome.PAUSED
                }
            }
            if (!claimed) break
            quota = try {
                quotaReader.query(credentials)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: XmlyException) {
                if (failure.code == "login_expired") {
                    withContext(NonCancellable) { mutex.withLock { recordFailure(identity, failure) } }
                    return TopUpOutcome.EXPIRED
                }
                // Claim already confirmed by server; transient balance-read failure must not permanently pause rewards.
                queryFailed = true
                break
            } catch (_: Throwable) {
                queryFailed = true
                break
            }
            if (quota.remainingSeconds <= previous) {
                noGrowth = true
                break
            }
            claimedAny = true
        }
        mutex.withLock { if (allowed()) commit(loaded().withQuota(identity, quota)) }
        return when {
            claimedAny -> TopUpOutcome.CLAIMED
            noGrowth -> TopUpOutcome.NO_GROWTH
            queryFailed -> TopUpOutcome.QUERY_FAILED
            else -> TopUpOutcome.SUFFICIENT
        }
    }

    /** Caller holds [mutex]. */
    private suspend fun recordFailure(identity: String, failure: Throwable) {
        withContext(NonCancellable) {
            val current = loaded()
            if ((failure as? XmlyException)?.code == "login_expired") {
                // Definitely not applied: the login needs renewing, not the user's check of the official app.
                expired.add(identity)
                publish(current)
            } else if (current.records.any { it.identity == identity }) {
                commit(current.withPaused(identity, true))
            }
        }
    }
    private fun AccountSnapshot.eligibleCredentials(identity: String): Credentials? {
        if (!autoClaim || identity in expired) return null
        return records.firstOrNull { it.identity == identity && !it.rewardPaused }?.credentials
    }

    private fun AccountSnapshot.withPaused(identity: String, paused: Boolean) =
        copy(records = records.map { if (it.identity == identity) it.copy(rewardPaused = paused) else it })

    private fun AccountSnapshot.withQuota(identity: String, quota: Quota) =
        copy(records = records.map {
            if (it.identity == identity && !quota.checkedAt.isBefore(it.quota.checkedAt)) it.copy(quota = quota) else it
        })

    private fun loaded() = snapshot ?: throw XmlyException("account_read_failed")

    private fun active(identity: String) = loaded().records.firstOrNull {
        it.identity == identity && it.credentials != null
    } ?: throw XmlyException("missing_account", definitive = true)

    suspend fun exportSnapshot(): AccountSnapshot = mutex.withLock {
        loaded()
    }

    /** Replaces the entire account snapshot from a validated backup archive, clearing stale expiry markers. */
    suspend fun restoreSnapshot(incoming: AccountSnapshot) = mutex.withLock {
        AccountSnapshotCodec.validate(incoming)
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            store.write(incoming)
            snapshot = incoming
            expired.clear()
            publish(incoming)
        }
    }

    private suspend fun commit(next: AccountSnapshot, clearExpiry: String? = null) {
        AccountSnapshotCodec.validate(next)
        currentCoroutineContext().ensureActive()
        // Cancellation may stop verification, but cannot split the short durable local commit.
        withContext(NonCancellable) {
            store.write(next)
            snapshot = next
            expired.removeAll(listOfNotNull(clearExpiry).toSet())
            publish(next)
        }
    }

    private fun publish(value: AccountSnapshot) {
        mutableState.value = AccountsState.Ready(value.records.filter { it.credentials != null }.map {
            AccountSummary(it.identity, it.uid, it.deviceHint, it.quota,
                it.identity == value.primaryIdentity, it.identity in expired, it.rewardPaused)
        }, value.autoClaim)
    }

    private companion object {
        const val LowSeconds = 7_200
        const val TargetSeconds = 14_400
        const val MaxClaims = 64
        const val MinClaimIntervalMs = 2_500L
        const val MaxClaimIntervalMs = 5_500L
    }
}
