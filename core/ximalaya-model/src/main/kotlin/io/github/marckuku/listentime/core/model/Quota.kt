package io.github.marckuku.listentime.core.model

import java.time.Instant

/** The listening time (听时) left on an account, as last reported by the server. */
class Quota(
    val remainingSeconds: Long,
    val newDevice: Boolean,
    val checkedAt: Instant,
) {
    companion object {
        // Keep the badge in sync with the ledger: exactly 20 hours is still metered.
        const val FREE_DAY_THRESHOLD_SECONDS = 20 * 3600L
        fun isFreeDay(remainingSeconds: Long): Boolean = remainingSeconds > FREE_DAY_THRESHOLD_SECONDS
    }

    init {
        if (remainingSeconds < 0) throw XmlyException("invalid_quota")
    }
}
