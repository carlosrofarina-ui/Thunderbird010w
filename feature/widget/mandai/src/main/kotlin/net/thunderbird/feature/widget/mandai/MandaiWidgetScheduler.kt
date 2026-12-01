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
 * Keeps the periodic widget refresh in line with the feature flag. The worker only reads the local database, so a
 * battery-not-low constraint is enough and no network is requested.
 */
class MandaiWidgetScheduler internal constructor(
    private val workManager: WorkManager,
    private val featureFlagProvider: FeatureFlagProvider,
) {
    fun start() {
        val enabled = featureFlagProvider.provide(GeneratedFeatureFlagKey.HOME_WIDGET).isEnabled()
        if (!enabled) {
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
