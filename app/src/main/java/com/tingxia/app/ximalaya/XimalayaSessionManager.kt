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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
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
    private val avatarRequests = ConcurrentHashMap.newKeySet<String>()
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
            accountsState.collect { state ->
                if (state is AccountsState.Ready) {
                    refreshAvatars(state)
                }
            }
        }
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

    fun isSignedInSync(): Boolean {
        val st = accountsState.value as? AccountsState.Ready ?: return false
        return st.accounts.any { it.primary && !it.expired }
    }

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
        val auth = playback.resolve(
            trackId = trackId,
            credentials = creds,
            quota = { identity ->
                var quota = usageLedger.queryQuota(identity)
                val autoClaimOn = (accountsState.value as? AccountsState.Ready)?.autoClaim == true
                if (!quota.newDevice && quota.remainingSeconds <= 0L && autoClaimOn) {
                    runCatching { accountRepository.topUp(identity) }
                    quota = runCatching { usageLedger.queryQuota(identity) }.getOrDefault(quota)
                } else {
                    maybeAutoTopUp(identity)
                }
                quota
            },
        )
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
        val receipt = usageLedger.prepay(
            identity = creds.identity,
            taskId = taskId,
            trackId = trackId,
            durationSeconds = durationSec,
            requiresReward = true,
            userConfirmed = true,
        )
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
            runCatching { usageLedger.stopWatch() }
            return
        }
        val auth = getActiveAuthorization(trackId) ?: runCatching { resolveTrack(trackId, allowCache = true) }.getOrNull()
        if (auth == null || !auth.requiresListeningTime) {
            runCatching { usageLedger.stopWatch() }
            return
        }
        try {
            usageLedger.startWatch(
                identity = auth.accountIdentity,
                trackId = trackId,
                requiresReward = true,
                prepaid = false,
                speed = speed.coerceIn(0.5, 3.0),
            )
            maybeAutoTopUp(auth.accountIdentity)
        } catch (e: XmlyException) {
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
        runCatching { usageLedger.recordPlaybackState(playing, buffering, clamped) }
    }

    suspend fun observePlayback(playing: Boolean, buffering: Boolean, speed: Double? = null) {
        val clamped = speed?.coerceIn(0.5, 3.0)
        try {
            usageLedger.observe(playing = playing, buffering = buffering, speed = clamped)
        } catch (e: XmlyException) {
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
        runCatching { usageLedger.stopWatch() }
    }

    suspend fun settleForExit() {
        runCatching {
            usageLedger.stopWatch()
            usageLedger.settleForExit()
        }
    }

    /** Settles active metering and clears cached URLs around account mutations. */
    suspend fun <T> changeAccount(action: suspend () -> T): T {
        ensureReady()
        val prevIdentity = accountRepository.primaryCredentials()?.identity
        runCatching { usageLedger.stopWatch() }
        if (prevIdentity != null) {
            runCatching { usageLedger.settleBeforeAccountChange(prevIdentity) }
        }
        return try {
            action()
        } finally {
            clearUrlCache()
            clearActiveAuthorizations()
        }
    }

    /** Fetches Ximalaya cloud resume position for [albumId]/[trackId] when cloud sync is enabled. */
    suspend fun fetchCloudResumeMs(albumId: String, trackId: String): Long? {
        if (!preferences.ximalayaHistorySyncEnabled.first()) return null
        val creds = primaryCredentials() ?: return null
        return runCatching {
            history.progress(creds, albumId, trackId)?.positionMs
        }.getOrNull()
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
            runCatching {
                history.upload(
                    credentials = creds,
                    albumId = albumId,
                    trackId = trackId,
                    positionMs = positionMs,
                    startedAtMs = startedAtMs,
                    endedAtMs = endedAtMs,
                    direction = direction.coerceIn(0, 1),
                )
            }.onFailure { err ->
                if (err !is CancellationException && BuildConfig.DEBUG) {
                    Log.d(TAG, "Cloud history upload skipped: ${err.message}")
                }
            }
        }
    }

    /** Returns Ximalaya's official recommended intro/outro skip durations when logged in. */
    suspend fun fetchRecommendedSkip(albumId: String): AlbumSkip? {
        val creds = primaryCredentials() ?: return null
        return runCatching { skip.recommendation(creds, albumId) }.getOrNull()
    }

    /** Triggers background automatic top-up if autoClaim is enabled. */
    private fun maybeAutoTopUp(identity: String) {
        val st = accountsState.value as? AccountsState.Ready ?: return
        if (!st.autoClaim) return
        scope.launch {
            runCatching { accountRepository.topUp(identity) }
                .onFailure { err ->
                    if (err !is CancellationException && BuildConfig.DEBUG) {
                        Log.d(TAG, "Auto topUp stopped: ${err.message}")
                    }
                }
        }
    }

    private fun refreshAvatars(state: AccountsState.Ready) {
        val present = state.accounts.map { it.identity }.toSet()
        _avatars.value = _avatars.value.filterKeys { it in present }
        avatarRequests.retainAll(present)
        for (account in state.accounts) {
            if (account.expired || !avatarRequests.add(account.identity)) continue
            val creds = accountRepository.credentials(account.identity) ?: continue
            scope.launch {
                runCatching { profile.avatar(creds) }
                    .onSuccess { url ->
                        if (url != null && account.identity in avatarRequests) {
                            _avatars.value = _avatars.value + (account.identity to url)
                        }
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
    }
}
