package com.fsck.k9.ui.autocalendar

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarScanPlan
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.ScheduleDecision

/**
 * Keeps the periodic [AutoCalendarWorker] in line with the settings: scheduled with the chosen interval while the
 * feature is available and enabled, cancelled otherwise, and rescheduled when the settings change.
 *
 * No network constraint: the worker only reads the local database.
 */
class AutoCalendarScheduler(
    private val workManager: WorkManager,
    private val settingsRepository: AutoCalendarSettingsRepository,
    private val availability: AiFeatureAvailability,
) {
    fun start(scope: CoroutineScope) {
        val available = availability.isAvailable(AiFeature.AutoCalendar)
        settingsRepository.settings
            .map { settings -> AutoCalendarScanPlan.scheduleFor(available, settings) }
            .distinctUntilChanged()
            .onEach(::apply)
            .launchIn(scope)
    }

    private fun apply(decision: ScheduleDecision) {
        when (decision) {
            is ScheduleDecision.Schedule -> {
                val request = PeriodicWorkRequestBuilder<AutoCalendarWorker>(
                    decision.intervalMinutes.toLong(),
                    TimeUnit.MINUTES,
                )
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build()
                // UPDATE keeps the running schedule when only unrelated settings change.
                workManager.enqueueUniquePeriodicWork(
                    AutoCalendarWorker.WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
            }

            ScheduleDecision.Cancel -> workManager.cancelUniqueWork(AutoCalendarWorker.WORK_NAME)
        }
    }
}
