package net.thunderbird.feature.widget.mandai

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import net.thunderbird.app.common.widget.MandaiWidgetRefreshWorker
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey

/**
 * Keeps the periodic widget refresh in line with the feature flag and with the widget being on a home screen. The
 * worker only reads the local database, so a battery-not-low constraint is enough and no network is requested.
 */
class MandaiWidgetScheduler internal constructor(
    private val workManager: WorkManager,
    private val featureFlagProvider: FeatureFlagProvider,
    private val instanceCount: () -> Int,
) {
    /** Schedules or cancels the refresh. Call again when the first widget is added or the last one is removed. */
    fun start() {
        val enabled = featureFlagProvider.provide(GeneratedFeatureFlagKey.HOME_WIDGET).isEnabled()
        if (!WidgetSchedulePlan.shouldSchedule(flagEnabled = enabled, instanceCount = instanceCount())) {
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }

        val request = PeriodicWorkRequestBuilder<MandaiWidgetRefreshWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .build()
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    companion object {
        const val WORK_NAME = "mandai_home_widget"
        private const val PERIOD_MINUTES = 30L
    }
}

/** Pure rule: the periodic refresh only makes sense with the flag on and at least one widget on a home screen. */
internal object WidgetSchedulePlan {
    fun shouldSchedule(flagEnabled: Boolean, instanceCount: Int): Boolean = flagEnabled && instanceCount > 0
}
