package com.tingxia.app.update

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

private const val AUTO_CHECK_INTERVAL_MS = 24 * 60 * 60 * 1_000L
internal const val APP_UPDATE_RETRY_INTERVAL_MS = 5 * 60 * 1_000L

internal fun isAutomaticAppUpdateCheckDue(lastCheckedAtMs: Long, nowMs: Long): Boolean =
    lastCheckedAtMs <= 0L || nowMs < lastCheckedAtMs || nowMs - lastCheckedAtMs >= AUTO_CHECK_INTERVAL_MS

/** Restarted by the activity on foreground entry; cancelling it stops all scheduled retries. */
internal suspend fun monitorAppUpdateChecks(
    enabled: Flow<Boolean>,
    mirrorPrefix: Flow<String>,
    check: () -> Unit,
) {
    delay(3_000L)
    combine(enabled, mirrorPrefix) { autoCheck, mirror -> autoCheck to mirror }
        .distinctUntilChanged()
        .collectLatest { (autoCheck, _) ->
            if (autoCheck) {
                while (true) {
                    // The repository deduplicates running checks and applies the daily success interval.
                    // Failures do not advance that interval, so an offline launch can recover here.
                    check()
                    delay(APP_UPDATE_RETRY_INTERVAL_MS)
                }
            }
        }
}
