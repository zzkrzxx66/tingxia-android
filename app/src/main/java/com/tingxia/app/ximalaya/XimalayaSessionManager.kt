package com.tingxia.app.ximalaya

import android.content.Context
import android.util.Log
import com.tingxia.app.BuildConfig
import com.tingxia.app.data.repo.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.marckuku.listentime.core.account.AccountRepository
import io.github.marckuku.listentime.core.account.AccountsState
import io.github.marckuku.listentime.core.account.BalanceLocks
import io.github.marckuku.listentime.core.account.DebitEntry
import io.github.marckuku.listentime.core.account.TopUpOutcome
import io.github.marckuku.listentime.core.account.UsageLedger
import io.github.marckuku.listentime.core.account.UsageService
import io.github.marckuku.listentime.core.model.AlbumSkip
import io.github.marckuku.listentime.core.model.Credentials
import io.github.marckuku.listentime.core.model.Quota
import io.github.marckuku.listentime.core.model.ReadPolicy
import io.github.marckuku.listentime.core.model.XmlyException
import io.github.marckuku.listentime.core.protocol.PlaybackAuthorization
import io.github.marckuku.listentime.core.protocol.XmlyAlbum
import io.github.marckuku.listentime.core.protocol.XmlyAnchor
import io.github.marckuku.listentime.core.protocol.XmlyBrowse
import io.github.marckuku.listentime.core.protocol.XmlyComments
import io.github.marckuku.listentime.core.protocol.XmlyDiscovery
import io.github.marckuku.listentime.core.protocol.XmlyHistory
import io.github.marckuku.listentime.core.protocol.XmlyHome
import io.github.marckuku.listentime.core.protocol.XmlyHttp
import io.github.marckuku.listentime.core.protocol.XmlyLibrary
import io.github.marckuku.listentime.core.protocol.XmlyLogin
import io.github.marckuku.listentime.core.protocol.XmlyPlayback
import io.github.marckuku.listentime.core.protocol.XmlyProfile
import io.github.marckuku.listentime.core.protocol.XmlyQuotaClient
import io.github.marckuku.listentime.core.protocol.XmlyRewards
import io.github.marckuku.listentime.core.protocol.XmlySearch
import io.github.marckuku.listentime.core.protocol.XmlySkip
import io.github.marckuku.listentime.core.protocol.XmlyTranscript
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.random.Random

/** Live status of background automatic listening-time top-up for UI display. */
data class AutoClaimRuntimeStatus(
    val claiming: Boolean = false,
    val noGrowthBackoffUntilMs: Long = 0L,
)

/**
 * Pure time & anti-risk scheduling rules for Ximalaya Lite listening-time top-up.
 *
 * Ximalaya Lite resets free listening-time quotas at 00:00 Asia/Shanghai (UTC+8).
 */
internal object XimalayaAutoClaimPolicy {
    val BEIJING_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    const val LOW_QUOTA_SECONDS = 7_200L
    const val IDLE_QUOTA_STALE_MS = 30 * 60 * 1_000L
    const val NO_GROWTH_BACKOFF_MS = 30 * 60 * 1_000L
    const val MIDNIGHT_MIN_OFFSET_MS = 8_000L
    const val MIDNIGHT_JITTER_MS = 20_000L

    fun beijingDayKey(nowMs: Long): Long =
        Instant.ofEpochMilli(nowMs).atZone(BEIJING_ZONE).toLocalDate().toEpochDay()

    fun nextBeijingMidnightMs(nowMs: Long): Long {
        val nextDate = Instant.ofEpochMilli(nowMs).atZone(BEIJING_ZONE).toLocalDate().plusDays(1)
        return nextDate.atStartOfDay(BEIJING_ZONE).toInstant().toEpochMilli()
    }

    fun millisUntilNextBeijingMidnightWindow(
        nowMs: Long,
        minAfterMidnightMs: Long = MIDNIGHT_MIN_OFFSET_MS,
        maxJitterMs: Long = MIDNIGHT_JITTER_MS,
        jitterFraction: Double = Random.nextDouble(),
    ): Long {
        val clampedFraction = jitterFraction.coerceIn(0.0, 1.0)
        val targetMs = nextBeijingMidnightMs(nowMs) + minAfterMidnightMs + (maxJitterMs * clampedFraction).toLong()
        return (targetMs - nowMs).coerceAtLeast(1_000L)
    }

    fun computeNoGrowthBackoffUntilMs(
        nowMs: Long,
        backoffMs: Long = NO_GROWTH_BACKOFF_MS,
    ): Long {
        val nextDayUnlockMs = nextBeijingMidnightMs(nowMs) + MIDNIGHT_MIN_OFFSET_MS
        return minOf(nowMs + backoffMs, nextDayUnlockMs)
    }

    fun isNoGrowthBackedOff(recordedDay: Long, untilMs: Long, nowMs: Long): Boolean =
        recordedDay == beijingDayKey(nowMs) && nowMs < untilMs

    fun shouldSkipIdleCheck(
        remainingSeconds: Long,
        checkedAtMs: Long,
        nowMs: Long,
        lowThresholdSeconds: Long = LOW_QUOTA_SECONDS,
        staleAfterMs: Long = IDLE_QUOTA_STALE_MS,
    ): Boolean {
        return remainingSeconds >= lowThresholdSeconds && isQuotaFresh(checkedAtMs, nowMs, staleAfterMs)
    }

    fun isQuotaFresh(checkedAtMs: Long, nowMs: Long, staleAfterMs: Long = IDLE_QUOTA_STALE_MS): Boolean {
        if (beijingDayKey(checkedAtMs) != beijingDayKey(nowMs)) return false
        val age = nowMs - checkedAtMs
        return age in 0L until staleAfterMs
    }
}

/**
 * Central application-scoped coordinator for Listen Time's Ximalaya protocol, account store,
 * listening-time ledger, authenticated playback authorization, cloud history sync, and rewards.
 */
@Singleton
class XimalayaSessionManager @Inject constructor(
    @ApplicationContext context: Context,
    private val preferences: UserPreferencesRepository,
) {
    val http = XmlyHttp()
    val login = XmlyLogin()
    val quotaClient = XmlyQuotaClient(http)
    val rewards = XmlyRewards(http)
    val playback = XmlyPlayback(http)
    val home = XmlyHome(http)
    val browse = XmlyBrowse(http)
    val discovery = XmlyDiscovery(http)
    val search = XmlySearch(http)
    val album = XmlyAlbum(http)
    val anchor = XmlyAnchor(http)
    val library = XmlyLibrary(http)
    val history = XmlyHistory(http)
    val comments = XmlyComments(http)
    val transcript = XmlyTranscript(http)
    val skip = XmlySkip(http)
    val profile = XmlyProfile(http)

    private val balanceLocks = BalanceLocks()
    private val accountStore = KeystoreAccountStore(context)

    val accountRepository = AccountRepository(
        store = accountStore,
        quotaReader = { creds -> quotaClient.queryQuota(creds) },
        rewards = { creds -> rewards.claim(creds) },
        locks = balanceLocks,
    )

    private val usageService = object : UsageService {
        override suspend fun quota(credentials: Credentials): Quota =
            withContext(ReadPolicy(rateLimitRetries = 0)) {
                quotaClient.queryQuota(credentials)
            }

        override suspend fun debit(credentials: Credentials, seconds: Int, newDevice: Boolean): Quota =
            quotaClient.debit(credentials, seconds, newDevice)
    }

    val usageLedger = UsageLedger(
        store = accountRepository,
        service = usageService,
        locks = balanceLocks,
    )

    val accountsState: StateFlow<AccountsState> = accountRepository.state

    private val _avatars = MutableStateFlow<Map<String, String>>(emptyMap())
    val avatars: StateFlow<Map<String, String>> = _avatars.asStateFlow()

    private val _quotaPauseEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Emitted when listening time runs out mid-playback so PlaybackService pauses cleanly. */
    val quotaPauseEvents: SharedFlow<String> = _quotaPauseEvents.asSharedFlow()

    private val _autoClaimStatus = MutableStateFlow(AutoClaimRuntimeStatus())
    val autoClaimStatus: StateFlow<AutoClaimRuntimeStatus> = _autoClaimStatus.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
    private val visibleQuotaMutex = Mutex()
    @Volatile private var initialized = false

    private data class CachedAuthorization(
        val auth: PlaybackAuthorization,
        val expiresAtMs: Long,
    )

    private val authCache = ConcurrentHashMap<String, CachedAuthorization>()
    private val activeAuthLock = Any()
    private val activeAuthorizations = object : LinkedHashMap<String, PlaybackAuthorization>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PlaybackAuthorization>?): Boolean =
            size > MAX_ACTIVE_AUTH_SIZE
    }
    private val avatarInFlight = ConcurrentHashMap.newKeySet<String>()
    private val avatarRetryAfterMs = ConcurrentHashMap<String, Long>()
    private val activeTopUps = ConcurrentHashMap.newKeySet<String>()
    private val lastTopUpAtMs = ConcurrentHashMap<String, Long>()
    private val quickTopUpMutexes = ConcurrentHashMap<String, Mutex>()
    /** identity -> (beijingDayKey, backoffUntilMs) after a zero-growth claim pass. */
    private val noGrowthBackoffs = ConcurrentHashMap<String, Pair<Long, Long>>()
    /** Conflated wake signal for the background scheduler: true = explicit user nudge, false = timer/state re-check. */
    private val autoClaimNudge = Channel<Boolean>(Channel.CONFLATED)
    @Volatile private var activeWatchIdentity: String? = null
    @Volatile private var activeWatchCacheIdentity: String? = null
    @Volatile private var activeWatchTrackId: String? = null
    @Volatile private var activeWatchSpeed: Double = 1.0
    @Volatile private var lastPlaybackErrorMessage: String? = null
    @Volatile private var lastPlaybackErrorAtMs: Long = 0L

    fun recordLastPlaybackError(message: String?) {
        lastPlaybackErrorMessage = message?.takeIf { it.isNotBlank() }
        lastPlaybackErrorAtMs = if (lastPlaybackErrorMessage != null) System.currentTimeMillis() else 0L
    }

    fun consumeLastPlaybackError(maxAgeMs: Long = 15_000L): String? {
        val msg = lastPlaybackErrorMessage ?: return null
        val age = System.currentTimeMillis() - lastPlaybackErrorAtMs
        lastPlaybackErrorMessage = null
        lastPlaybackErrorAtMs = 0L
        return msg.takeIf { age in 0..maxAgeMs }
    }

    init {
        scope.launch {
            ensureReady()
            var prevAutoClaim: Boolean? = null
            var prevPrimaryId: String? = null
            var prevPrimaryPaused: Boolean? = null
            accountsState.collect { state ->
                if (state is AccountsState.Ready) {
                    refreshAvatars(state)
                    val primary = state.accounts.firstOrNull { it.primary } ?: state.accounts.firstOrNull()
                    val primaryId = primary?.identity
                    val primaryPaused = primary?.rewardPaused
                    val autoTurnedOn = state.autoClaim && prevAutoClaim == false
                    val primaryResumed = state.autoClaim && primaryId != null &&
                        primaryId == prevPrimaryId && prevPrimaryPaused == true && primaryPaused == false
                    val primarySwitched = state.autoClaim && primaryId != null &&
                        prevPrimaryId != null && primaryId != prevPrimaryId
                    val firstReadyWithAuto = state.autoClaim && prevAutoClaim == null
                    prevAutoClaim = state.autoClaim
                    prevPrimaryId = primaryId
                    prevPrimaryPaused = primaryPaused
                    publishAutoClaimStatus(primaryId)
                    if (autoTurnedOn || primaryResumed) {
                        nudgeAutoTopUp(primaryId, resetBackoff = true)
                    } else if (primarySwitched || firstReadyWithAuto) {
                        autoClaimNudge.trySend(false)
                    }
                }
            }
        }
        scope.launch {
            runAutoClaimScheduler()
        }
    }

    /**
     * Wakes the background auto-claim scheduler. When [resetBackoff] is true (e.g. user explicitly
     * toggled auto-claim on or resumed rewards), clears cooldowns so claiming starts promptly.
     */
    fun nudgeAutoTopUp(identity: String? = null, resetBackoff: Boolean = false) {
        if (resetBackoff) {
            if (identity != null) {
                lastTopUpAtMs.remove(identity)
                noGrowthBackoffs.remove(identity)
            } else {
                lastTopUpAtMs.clear()
                noGrowthBackoffs.clear()
            }
            publishAutoClaimStatus(identity ?: currentPrimaryIdentity())
        }
        autoClaimNudge.trySend(resetBackoff)
    }

    suspend fun ensureReady() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            accountRepository.load()
            if (accountRepository.state.value is AccountsState.Ready) {
                runCatching { usageLedger.load() }
                    .onFailure { Log.w(TAG, "UsageLedger load skipped", it) }
                initialized = true
            }
        }
    }

    suspend fun retryLoad() {
        initMutex.withLock {
            initialized = false
            accountRepository.load()
            if (accountRepository.state.value is AccountsState.Ready) {
                runCatching { usageLedger.load() }
                initialized = true
            }
        }
    }

    suspend fun primaryCredentials(): Credentials? {
        ensureReady()
        return accountRepository.primaryCredentials()
    }

    /** Visible pages can refresh an old balance even when the user has disabled automatic rewards. */
    suspend fun refreshVisibleQuota(identity: String) = visibleQuotaMutex.withLock {
        val state = accountsState.value as? AccountsState.Ready ?: return@withLock
        val account = state.accounts.firstOrNull { it.identity == identity && it.primary && !it.expired }
            ?: return@withLock
        if (XimalayaAutoClaimPolicy.isQuotaFresh(account.quota.checkedAt.toEpochMilli(), System.currentTimeMillis())) {
            return@withLock
        }
        try {
            withContext(ReadPolicy(rateLimitRetries = 0)) { accountRepository.refreshQuota(identity) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Retain the last confirmed balance and timestamp while offline. Manual refresh surfaces errors.
        }
    }

    fun isSignedInSync(): Boolean {
        val st = accountsState.value as? AccountsState.Ready ?: return false
        return st.accounts.any { it.primary && !it.expired }
    }

    /**
     * Checks whether [error] (or its cause chain) represents `login_expired`; if so, marks
     * [identity] as expired in [accountRepository] (only if [expectedCacheIdentity] still matches
     * when provided) so UI and playback immediately reflect it.
     */
    suspend fun reportIfLoginExpired(
        identity: String?,
        error: Throwable,
        expectedCacheIdentity: String? = null,
    ): Boolean {
        val id = identity ?: return false
        val xmly = generateSequence(error) { it.cause }
            .firstOrNull { it is XmlyException } as? XmlyException
        if (xmly?.code == "login_expired") {
            accountRepository.markExpired(id, expectedCacheIdentity = expectedCacheIdentity)
            clearUrlCache()
            return true
        }
        return false
    }

    suspend fun reportIfLoginExpired(credentials: Credentials?, error: Throwable): Boolean =
        reportIfLoginExpired(credentials?.identity, error, expectedCacheIdentity = credentials?.cacheIdentity)

    /**
     * Resolves a fresh playable audio URL for [trackId] using the current primary Ximalaya account
     * when signed in (supporting VIP / authorized / listening-time tracks), or anonymously for
     * public free tracks. Automatically triggers background auto-claim top-up when eligible.
     */
    suspend fun resolveTrack(trackId: String, allowCache: Boolean = true): PlaybackAuthorization {
        ensureReady()
        val creds = accountRepository.primaryCredentials()
        val cacheKey = "${creds?.cacheIdentity ?: "anonymous"}:$trackId"
        val now = System.currentTimeMillis()
        if (allowCache) {
            authCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { cached ->
                putActiveAuthorization(trackId, cached.auth)
                return cached.auth
            }
        }
        val auth = try {
            playback.resolve(
                trackId = trackId,
                credentials = creds,
                quota = { identity ->
                    var quota = usageLedger.queryQuota(identity)
                    if (!quota.newDevice && quota.remainingSeconds <= 0L) {
                        val rescued = attemptQuickQuotaRescue(
                            identity = identity,
                            expectedCacheIdentity = creds?.cacheIdentity,
                            minNeededSeconds = 1L,
                            fallbackQuota = quota,
                        )
                        if (rescued != null) quota = rescued
                        if (!quota.newDevice && quota.remainingSeconds > 0L) {
                            maybeAutoTopUp(identity)
                        }
                    } else if (!quota.newDevice && quota.remainingSeconds < LOW_QUOTA_SECONDS) {
                        maybeAutoTopUp(identity)
                    }
                    quota
                },
            )
        } catch (e: XmlyException) {
            reportIfLoginExpired(creds, e)
            throw e
        }
        putAuthCache(cacheKey, CachedAuthorization(auth, now + URL_CACHE_TTL_MS), now)
        putActiveAuthorization(trackId, auth)
        if (auth.requiresListeningTime && creds != null) {
            maybeAutoTopUp(creds.identity)
        }
        return auth
    }

    suspend fun resolveTrackUrl(trackId: String, allowCache: Boolean = true): String {
        val auth = resolveTrack(trackId, allowCache = allowCache)
        return auth.url?.toString()
            ?: throw XmlyException("invalid_media", definitive = true)
    }

    fun invalidateTrackUrlCache(trackId: String) {
        authCache.keys.removeIf { it.endsWith(":$trackId") }
    }

    fun clearUrlCache() {
        authCache.clear()
    }

    /**
     * Checks if [trackId] requires listening time for the current account, and if so prepays
     * [durationSeconds] via [UsageLedger.prepay] before the offline download begins.
     */
    suspend fun prepayDownloadIfNeeded(
        taskId: String,
        trackId: String,
        fallbackDurationSeconds: Double,
    ): DebitEntry? {
        ensureReady()
        val auth = resolveTrack(trackId, allowCache = false)
        if (!auth.requiresListeningTime) return null
        val creds = accountRepository.primaryCredentials()
            ?: throw XmlyException("login_required", definitive = true)
        val durationSec = auth.track.durationSeconds.takeIf { it.isFinite() && it > 0.0 }
            ?: fallbackDurationSeconds.takeIf { it.isFinite() && it > 0.0 }
            ?: 60.0
        val receipt = try {
            usageLedger.prepay(
                identity = creds.identity,
                taskId = taskId,
                trackId = trackId,
                durationSeconds = durationSec,
                requiresReward = true,
                userConfirmed = true,
            )
        } catch (e: XmlyException) {
            reportIfLoginExpired(creds, e)
            throw e
        }
        maybeAutoTopUp(creds.identity)
        return receipt
    }

    /** Starts listening-time metering when a Ximalaya chapter enters playback. */
    suspend fun startPlaybackWatch(
        trackId: String,
        cachedOffline: Boolean,
        speed: Double,
    ) {
        ensureReady()
        if (cachedOffline) {
            activeWatchIdentity = null
            activeWatchCacheIdentity = null
            activeWatchTrackId = null
            runCatching { usageLedger.stopWatch() }
            return
        }
        val auth = getActiveAuthorization(trackId) ?: runCatching { resolveTrack(trackId, allowCache = true) }.getOrNull()
        if (auth == null || !auth.requiresListeningTime) {
            activeWatchIdentity = null
            activeWatchCacheIdentity = null
            activeWatchTrackId = null
            runCatching { usageLedger.stopWatch() }
            return
        }
        val clampedSpeed = speed.coerceIn(0.5, 3.0)
        try {
            usageLedger.startWatch(
                identity = auth.accountIdentity,
                trackId = trackId,
                requiresReward = true,
                prepaid = false,
                speed = clampedSpeed,
            )
            val wasInactive = activeWatchIdentity == null
            activeWatchIdentity = auth.accountIdentity
            activeWatchCacheIdentity = auth.credentialsVersion
            activeWatchTrackId = trackId
            activeWatchSpeed = clampedSpeed
            if (wasInactive) {
                // Recompute scheduler wait so Beijing midnight pre-warm is armed while listening.
                autoClaimNudge.trySend(false)
            }
            maybeAutoTopUp(auth.accountIdentity)
        } catch (e: XmlyException) {
            if (e.code == "insufficient_quota") {
                val needed = (ceil(runCatching { usageLedger.debt(auth.accountIdentity) }.getOrDefault(0.0)).toLong() + 1L)
                    .coerceAtLeast(1L)
                val rescued = runCatching {
                    attemptQuickQuotaRescue(
                        identity = auth.accountIdentity,
                        expectedCacheIdentity = auth.credentialsVersion,
                        minNeededSeconds = needed,
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                }.getOrNull()
                if (rescued != null && (rescued.newDevice || rescued.remainingSeconds >= needed)) {
                    try {
                        usageLedger.startWatch(
                            identity = auth.accountIdentity,
                            trackId = trackId,
                            requiresReward = true,
                            prepaid = false,
                            speed = clampedSpeed,
                        )
                        activeWatchIdentity = auth.accountIdentity
                        activeWatchCacheIdentity = auth.credentialsVersion
                        activeWatchTrackId = trackId
                        activeWatchSpeed = clampedSpeed
                        autoClaimNudge.trySend(false)
                        maybeAutoTopUp(auth.accountIdentity)
                        return
                    } catch (retryErr: XmlyException) {
                        reportIfLoginExpired(auth.accountIdentity, retryErr, expectedCacheIdentity = auth.credentialsVersion)
                        if (retryErr.code == "insufficient_quota" || retryErr.code == "login_expired") {
                            _quotaPauseEvents.tryEmit(XimalayaErrorMapper.messageFor(retryErr))
                        }
                        Log.w(TAG, "startPlaybackWatch retry failed: ${retryErr.code}")
                        return
                    }
                }
            }
            reportIfLoginExpired(auth.accountIdentity, e, expectedCacheIdentity = auth.credentialsVersion)
            if (e.code == "insufficient_quota" || e.code == "login_expired") {
                _quotaPauseEvents.tryEmit(XimalayaErrorMapper.messageFor(e))
            }
            Log.w(TAG, "startPlaybackWatch failed: ${e.code}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "startPlaybackWatch unexpected error", e)
        }
    }

    fun recordPlaybackState(playing: Boolean, buffering: Boolean, speed: Double? = null) {
        val clamped = speed?.coerceIn(0.5, 3.0)
        if (clamped != null) activeWatchSpeed = clamped
        runCatching { usageLedger.recordPlaybackState(playing, buffering, clamped) }
    }

    suspend fun observePlayback(playing: Boolean, buffering: Boolean, speed: Double? = null) {
        val clamped = speed?.coerceIn(0.5, 3.0)
        if (clamped != null) activeWatchSpeed = clamped
        try {
            usageLedger.observe(playing = playing, buffering = buffering, speed = clamped)
        } catch (e: XmlyException) {
            val watchedId = activeWatchIdentity
            val watchedCacheId = activeWatchCacheIdentity
            val watchedTrackId = activeWatchTrackId
            if (e.code == "insufficient_quota" && watchedId != null && watchedTrackId != null) {
                val effectiveSpeed = (clamped ?: activeWatchSpeed).coerceIn(0.5, 3.0)
                val needed = (ceil(runCatching { usageLedger.debt(watchedId) }.getOrDefault(0.0)).toLong() + 1L)
                    .coerceAtLeast(1L)
                val rescued = try {
                    attemptQuickQuotaRescue(
                        identity = watchedId,
                        expectedCacheIdentity = watchedCacheId,
                        minNeededSeconds = needed,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (rescueErr: XmlyException) {
                    if (rescueErr.code == "login_expired") {
                        reportIfLoginExpired(watchedId, rescueErr, expectedCacheIdentity = watchedCacheId)
                        _quotaPauseEvents.tryEmit(XimalayaErrorMapper.messageFor(rescueErr))
                        return
                    }
                    null
                } catch (_: Exception) {
                    null
                }
                if (rescued != null && (rescued.newDevice || rescued.remainingSeconds >= needed)) {
                    try {
                        // startWatch flushes and settles the suspended watch's owed seconds against the new quota.
                        usageLedger.startWatch(
                            identity = watchedId,
                            trackId = watchedTrackId,
                            requiresReward = true,
                            prepaid = false,
                            speed = effectiveSpeed,
                        )
                        usageLedger.recordPlaybackState(playing, buffering, effectiveSpeed)
                        maybeAutoTopUp(watchedId)
                        Log.i(TAG, "Mid-playback quota rescue succeeded (remaining=${rescued.remainingSeconds}s)")
                        return
                    } catch (retryErr: XmlyException) {
                        if (retryErr.code == "login_expired") {
                            reportIfLoginExpired(watchedId, retryErr, expectedCacheIdentity = watchedCacheId)
                        }
                        if (retryErr.code == "insufficient_quota" || retryErr.code == "login_expired") {
                            _quotaPauseEvents.tryEmit(XimalayaErrorMapper.messageFor(retryErr))
                        }
                        Log.w(TAG, "observePlayback rescue retry failed: ${retryErr.code}")
                        return
                    }
                }
            }
            if (e.code == "login_expired") {
                if (watchedId != null) {
                    reportIfLoginExpired(watchedId, e, expectedCacheIdentity = watchedCacheId)
                } else {
                    reportIfLoginExpired(accountRepository.primaryCredentials(), e)
                }
            }
            if (e.code == "insufficient_quota" || e.code == "login_expired") {
                _quotaPauseEvents.tryEmit(XimalayaErrorMapper.messageFor(e))
            }
            Log.w(TAG, "observePlayback failed: ${e.code}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "observePlayback error", e)
        }
    }

    suspend fun stopPlaybackWatch() {
        activeWatchIdentity = null
        activeWatchCacheIdentity = null
        activeWatchTrackId = null
        runCatching { usageLedger.stopWatch() }
    }

    suspend fun settleForExit() {
        activeWatchIdentity = null
        activeWatchCacheIdentity = null
        activeWatchTrackId = null
        runCatching {
            usageLedger.stopWatch()
            usageLedger.settleForExit()
        }
    }

    /** Settles active metering and clears cached URLs around account mutations. */
    suspend fun <T> changeAccount(action: suspend () -> T): T {
        ensureReady()
        val prevIdentity = accountRepository.primaryCredentials()?.identity
        activeWatchIdentity = null
        activeWatchCacheIdentity = null
        activeWatchTrackId = null
        runCatching { usageLedger.stopWatch() }
        if (prevIdentity != null) {
            runCatching { usageLedger.settleBeforeAccountChange(prevIdentity) }
        }
        return try {
            action()
        } finally {
            clearUrlCache()
            clearActiveAuthorizations()
            lastTopUpAtMs.clear()
            noGrowthBackoffs.clear()
            avatarRetryAfterMs.clear()
            publishAutoClaimStatus(currentPrimaryIdentity())
        }
    }

    /** Fetches Ximalaya cloud resume position for [albumId]/[trackId] when cloud sync is enabled. */
    suspend fun fetchCloudResumeMs(albumId: String, trackId: String): Long? {
        if (!preferences.ximalayaHistorySyncEnabled.first()) return null
        val creds = primaryCredentials() ?: return null
        return try {
            history.progress(creds, albumId, trackId)?.positionMs
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reportIfLoginExpired(creds, e)
            null
        }
    }

    /** Uploads playback progress to Ximalaya cloud history asynchronously when enabled. */
    fun uploadCloudProgressAsync(
        albumId: String,
        trackId: String,
        positionMs: Long,
        startedAtMs: Long,
        endedAtMs: Long,
        direction: Int = 0,
    ) {
        if (endedAtMs <= startedAtMs || positionMs < 0L) return
        scope.launch {
            if (!preferences.ximalayaHistorySyncEnabled.first()) return@launch
            val creds = primaryCredentials() ?: return@launch
            try {
                history.upload(
                    credentials = creds,
                    albumId = albumId,
                    trackId = trackId,
                    positionMs = positionMs,
                    startedAtMs = startedAtMs,
                    endedAtMs = endedAtMs,
                    direction = direction.coerceIn(0, 1),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                reportIfLoginExpired(creds, err)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Cloud history upload skipped: ${err.message}")
                }
            }
        }
    }

    /** Returns Ximalaya's official recommended intro/outro skip durations when logged in. */
    suspend fun fetchRecommendedSkip(albumId: String): AlbumSkip? {
        val creds = primaryCredentials() ?: return null
        return try {
            skip.recommendation(creds, albumId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reportIfLoginExpired(creds, e)
            null
        }
    }

    /**
     * Single-flight quick rescue claim (at most 1 claim within [QUICK_TOP_UP_TIMEOUT_MS]) used when
     * playback starts or settles at 0 balance (e.g. right after Beijing 00:00 rollover).
     */
    private suspend fun attemptQuickQuotaRescue(
        identity: String,
        expectedCacheIdentity: String?,
        minNeededSeconds: Long,
        fallbackQuota: Quota? = null,
    ): Quota? {
        if (!isAccountAutoClaimEligible(identity)) return fallbackQuota
        val nowMs = System.currentTimeMillis()
        if (isNoGrowthBackedOff(identity, nowMs)) return fallbackQuota
        val lock = quickTopUpMutexes.computeIfAbsent(identity) { Mutex() }
        return lock.withLock {
            if (!isAccountAutoClaimEligible(identity)) return@withLock fallbackQuota
            val checkNow = System.currentTimeMillis()
            if (isNoGrowthBackedOff(identity, checkNow)) return@withLock fallbackQuota
            var quota = queryQuotaOrPropagateAuth(identity, expectedCacheIdentity, fallbackQuota)
                ?: return@withLock fallbackQuota
            if (quota.newDevice || quota.remainingSeconds >= minNeededSeconds) {
                return@withLock quota
            }
            val outcome = withTimeoutOrNull(QUICK_TOP_UP_TIMEOUT_MS) {
                try {
                    accountRepository.topUp(identity, maxClaims = 1)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: XmlyException) {
                    if (e.code == "login_expired") {
                        reportIfLoginExpired(identity, e, expectedCacheIdentity = expectedCacheIdentity)
                        throw e
                    }
                    TopUpOutcome.QUERY_FAILED
                } catch (_: Exception) {
                    TopUpOutcome.QUERY_FAILED
                }
            }
            if (outcome == TopUpOutcome.NO_GROWTH) {
                recordNoGrowthBackoff(identity, System.currentTimeMillis())
            } else if (outcome == TopUpOutcome.CLAIMED) {
                noGrowthBackoffs.remove(identity)
                publishAutoClaimStatus(identity)
            }
            quota = queryQuotaOrPropagateAuth(identity, expectedCacheIdentity, quota) ?: quota
            quota
        }
    }

    private suspend fun queryQuotaOrPropagateAuth(
        identity: String,
        expectedCacheIdentity: String?,
        fallback: Quota?,
    ): Quota? = try {
        usageLedger.queryQuota(identity)
    } catch (e: CancellationException) {
        throw e
    } catch (e: XmlyException) {
        if (e.code == "login_expired") {
            reportIfLoginExpired(identity, e, expectedCacheIdentity = expectedCacheIdentity)
            throw e
        }
        fallback
    } catch (_: Exception) {
        fallback
    }

    private suspend fun runAutoClaimScheduler() {
        try {
            ensureReady()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Subsequent state updates will nudge once accounts become ready.
        }
        while (true) {
            val waitMs = computeNextSchedulerDelayMs()
            val explicitNudge = withTimeoutOrNull(waitMs) { autoClaimNudge.receive() }
            runScheduledAutoClaimRound(explicitUserNudge = explicitNudge == true)
        }
    }

    private fun computeNextSchedulerDelayMs(): Long {
        val st = accountsState.value as? AccountsState.Ready ?: return IDLE_CHECK_MAX_MS
        if (!st.autoClaim) return IDLE_CHECK_MAX_MS
        val primary = st.accounts.firstOrNull { it.primary && !it.expired && !it.rewardPaused }
            ?: return IDLE_CHECK_MAX_MS
        val nowMs = System.currentTimeMillis()
        val isPlayingPrimary = activeWatchIdentity == primary.identity
        return if (isPlayingPrimary) {
            val regular = Random.nextLong(PLAYING_CHECK_MIN_MS, PLAYING_CHECK_MAX_MS + 1L)
            val untilMidnight = XimalayaAutoClaimPolicy.millisUntilNextBeijingMidnightWindow(nowMs)
            minOf(regular, untilMidnight)
        } else {
            Random.nextLong(IDLE_CHECK_MIN_MS, IDLE_CHECK_MAX_MS + 1L)
        }
    }

    private suspend fun runScheduledAutoClaimRound(explicitUserNudge: Boolean) {
        val st = accountsState.value as? AccountsState.Ready ?: return
        if (!st.autoClaim) return
        // Only auto-claim for the active primary account to avoid multi-account synchronized bursts.
        val primary = st.accounts.firstOrNull { it.primary && !it.expired && !it.rewardPaused } ?: return
        val nowMs = System.currentTimeMillis()
        if (!explicitUserNudge) {
            if (isNoGrowthBackedOff(primary.identity, nowMs)) return
            val isPlayingPrimary = activeWatchIdentity == primary.identity
            if (!isPlayingPrimary && XimalayaAutoClaimPolicy.shouldSkipIdleCheck(
                    remainingSeconds = primary.quota.remainingSeconds,
                    checkedAtMs = primary.quota.checkedAt.toEpochMilli(),
                    nowMs = nowMs,
                )
            ) {
                return
            }
        }
        runBackgroundTopUp(
            identity = primary.identity,
            force = explicitUserNudge,
            maxClaims = BACKGROUND_BATCH_CLAIMS,
        )
    }

    /** Triggers single-flight gentle background automatic top-up for the primary account when enabled. */
    private fun maybeAutoTopUp(identity: String) {
        if (!isAccountAutoClaimEligible(identity)) return
        val nowMs = System.currentTimeMillis()
        if (isNoGrowthBackedOff(identity, nowMs)) return
        val lastFinished = lastTopUpAtMs[identity] ?: 0L
        if (nowMs - lastFinished < AUTO_TOP_UP_COOLDOWN_MS) return
        scope.launch {
            runBackgroundTopUp(identity = identity, force = false, maxClaims = BACKGROUND_BATCH_CLAIMS)
        }
    }

    private suspend fun runBackgroundTopUp(identity: String, force: Boolean, maxClaims: Int) {
        if (!isAccountAutoClaimEligible(identity)) return
        val nowMs = System.currentTimeMillis()
        if (!force) {
            if (isNoGrowthBackedOff(identity, nowMs)) return
            val lastFinished = lastTopUpAtMs[identity] ?: 0L
            if (nowMs - lastFinished < AUTO_TOP_UP_COOLDOWN_MS) return
        }
        if (!activeTopUps.add(identity)) return
        publishAutoClaimStatus(identity)
        var cooldownMs = AUTO_TOP_UP_COOLDOWN_MS
        try {
            when (accountRepository.topUp(identity, maxClaims = maxClaims)) {
                TopUpOutcome.CLAIMED, TopUpOutcome.SUFFICIENT -> {
                    noGrowthBackoffs.remove(identity)
                }
                TopUpOutcome.NO_GROWTH -> {
                    recordNoGrowthBackoff(identity, System.currentTimeMillis())
                }
                TopUpOutcome.QUERY_FAILED -> {
                    cooldownMs = TRANSIENT_ERROR_COOLDOWN_MS
                }
                TopUpOutcome.PAUSED, TopUpOutcome.EXPIRED, TopUpOutcome.SKIPPED_INELIGIBLE -> Unit
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Exception) {
            cooldownMs = TRANSIENT_ERROR_COOLDOWN_MS
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Auto topUp stopped: ${err.message}")
            }
        } finally {
            val finishedAt = System.currentTimeMillis()
            // Store virtual completion timestamp offset so longer backoff delays work uniformly.
            lastTopUpAtMs[identity] = finishedAt + (cooldownMs - AUTO_TOP_UP_COOLDOWN_MS).coerceAtLeast(0L)
            activeTopUps.remove(identity)
            publishAutoClaimStatus(identity)
        }
    }

    private fun isAccountAutoClaimEligible(identity: String): Boolean {
        val st = accountsState.value as? AccountsState.Ready ?: return false
        if (!st.autoClaim) return false
        val summary = st.accounts.firstOrNull { it.identity == identity } ?: return false
        return summary.primary && !summary.expired && !summary.rewardPaused
    }

    private fun isNoGrowthBackedOff(identity: String, nowMs: Long): Boolean {
        val entry = noGrowthBackoffs[identity] ?: return false
        if (XimalayaAutoClaimPolicy.isNoGrowthBackedOff(entry.first, entry.second, nowMs)) {
            return true
        }
        noGrowthBackoffs.remove(identity, entry)
        publishAutoClaimStatus(identity)
        return false
    }

    private fun recordNoGrowthBackoff(identity: String, nowMs: Long) {
        val day = XimalayaAutoClaimPolicy.beijingDayKey(nowMs)
        val until = XimalayaAutoClaimPolicy.computeNoGrowthBackoffUntilMs(nowMs)
        noGrowthBackoffs[identity] = day to until
        publishAutoClaimStatus(identity)
    }

    private fun currentPrimaryIdentity(): String? {
        val st = accountsState.value as? AccountsState.Ready ?: return null
        return (st.accounts.firstOrNull { it.primary } ?: st.accounts.firstOrNull())?.identity
    }

    private fun publishAutoClaimStatus(focusIdentity: String?) {
        val targetId = focusIdentity ?: currentPrimaryIdentity()
        val nowMs = System.currentTimeMillis()
        val backoffUntil = targetId?.let { id ->
            noGrowthBackoffs[id]?.takeIf {
                XimalayaAutoClaimPolicy.isNoGrowthBackedOff(it.first, it.second, nowMs)
            }?.second
        } ?: 0L
        _autoClaimStatus.value = AutoClaimRuntimeStatus(
            claiming = activeTopUps.isNotEmpty(),
            noGrowthBackoffUntilMs = backoffUntil,
        )
    }

    private fun refreshAvatars(state: AccountsState.Ready) {
        val present = state.accounts.map { it.identity }.toSet()
        _avatars.update { it.filterKeys { key -> key in present } }
        avatarInFlight.retainAll(present)
        avatarRetryAfterMs.keys.retainAll(present)
        val now = System.currentTimeMillis()
        for (account in state.accounts) {
            if (account.expired || account.identity in _avatars.value) continue
            val retryAfter = avatarRetryAfterMs[account.identity] ?: 0L
            if (now < retryAfter) continue
            if (!avatarInFlight.add(account.identity)) continue
            val creds = accountRepository.credentials(account.identity)
            if (creds == null) {
                avatarInFlight.remove(account.identity)
                continue
            }
            scope.launch {
                try {
                    val url = profile.avatar(creds)
                    val stillPresent = (accountsState.value as? AccountsState.Ready)?.accounts
                        ?.any { it.identity == account.identity } == true
                    if (url != null && stillPresent) {
                        _avatars.update { it + (account.identity to url) }
                        avatarRetryAfterMs.remove(account.identity)
                    } else {
                        avatarRetryAfterMs[account.identity] = System.currentTimeMillis() + AVATAR_RETRY_BACKOFF_MS
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (err: Exception) {
                    reportIfLoginExpired(creds, err)
                    avatarRetryAfterMs[account.identity] = System.currentTimeMillis() + AVATAR_RETRY_BACKOFF_MS
                } finally {
                    avatarInFlight.remove(account.identity)
                }
            }
        }
    }

    private fun putAuthCache(key: String, entry: CachedAuthorization, nowMs: Long) {
        authCache[key] = entry
        if (authCache.size > MAX_AUTH_CACHE_SIZE) {
            authCache.entries.removeIf { it.value.expiresAtMs <= nowMs }
            val overflow = authCache.size - MAX_AUTH_CACHE_SIZE
            if (overflow > 0) {
                authCache.entries
                    .sortedBy { it.value.expiresAtMs }
                    .take(overflow)
                    .forEach { authCache.remove(it.key, it.value) }
            }
        }
    }

    private fun putActiveAuthorization(trackId: String, auth: PlaybackAuthorization) {
        synchronized(activeAuthLock) {
            activeAuthorizations[trackId] = auth
        }
    }

    private fun getActiveAuthorization(trackId: String): PlaybackAuthorization? =
        synchronized(activeAuthLock) { activeAuthorizations[trackId] }

    private fun clearActiveAuthorizations() {
        synchronized(activeAuthLock) { activeAuthorizations.clear() }
    }

    private companion object {
        const val TAG = "XimalayaSession"
        const val URL_CACHE_TTL_MS = 10 * 60 * 1_000L
        const val MAX_AUTH_CACHE_SIZE = 256
        const val MAX_ACTIVE_AUTH_SIZE = 256
        const val LOW_QUOTA_SECONDS = 7_200L
        const val QUICK_TOP_UP_TIMEOUT_MS = 10_000L
        const val AUTO_TOP_UP_COOLDOWN_MS = 60_000L
        const val TRANSIENT_ERROR_COOLDOWN_MS = 3 * 60_000L
        const val BACKGROUND_BATCH_CLAIMS = 3
        const val PLAYING_CHECK_MIN_MS = 6 * 60_000L
        const val PLAYING_CHECK_MAX_MS = 9 * 60_000L
        const val IDLE_CHECK_MIN_MS = 12 * 60_000L
        const val IDLE_CHECK_MAX_MS = 18 * 60_000L
        const val AVATAR_RETRY_BACKOFF_MS = 60_000L
    }
}
