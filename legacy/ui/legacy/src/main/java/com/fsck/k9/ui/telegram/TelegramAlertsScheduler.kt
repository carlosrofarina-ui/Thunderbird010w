package com.fsck.k9.ui.telegram

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import net.thunderbird.feature.ai.telegram.TelegramScheduler

/**
 * Schedules [TelegramAlertsWorker] every 15 minutes, with network, while Telegram is on and configured, and cancels
 * it otherwise. Called when the AI settings are saved.
 */
class TelegramAlertsScheduler(
    private val workManager: WorkManager,
) : TelegramScheduler {

    override fun apply(enabled: Boolean) {
        if (!enabled) {
            workManager.cancelUniqueWork(TelegramAlertsWorker.WORK_NAME)
            return
        }

        val request = PeriodicWorkRequestBuilder<TelegramAlertsWorker>(INTERVAL_MINUTES, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        // UPDATE keeps the running schedule when the settings are saved again.
        workManager.enqueueUniquePeriodicWork(
            TelegramAlertsWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    private companion object {
        const val INTERVAL_MINUTES = 15L
    }
}
