package com.fsck.k9.ui.focus

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey

/**
 * Wakes [FocusEndWorker] when a manual focus ends, and every 15 minutes to catch the end of a schedule block. The
 * gate also checks the clock on every message, so a late worker never makes focus last longer than chosen.
 */
class FocusScheduler(
    private val workManager: WorkManager,
    private val featureFlagProvider: FeatureFlagProvider,
) {

    fun scheduleEnd(endMillis: Long, nowMillis: Long) {
        val delay = (endMillis - nowMillis).coerceAtLeast(0L) + END_MARGIN_MILLIS
        val request = OneTimeWorkRequestBuilder<FocusEndWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        workManager.enqueueUniqueWork(END_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelEnd() {
        workManager.cancelUniqueWork(END_WORK_NAME)
    }

    /** Keeps the periodic check in line with the feature flag. */
    fun startTicks() {
        if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.FOCUS_MODE).isEnabled()) {
            stopTicks()
            return
        }
        val request = PeriodicWorkRequestBuilder<FocusEndWorker>(TICK_MINUTES, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        workManager.enqueueUniquePeriodicWork(TICK_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun stopTicks() {
        workManager.cancelUniqueWork(TICK_WORK_NAME)
    }

    private companion object {
        const val END_WORK_NAME = "focus_end"
        const val TICK_WORK_NAME = "focus_tick"
        const val TICK_MINUTES = 15L
        const val END_MARGIN_MILLIS = 1_000L
    }
}
