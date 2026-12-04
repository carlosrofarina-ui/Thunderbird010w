package com.fsck.k9.ui.tasks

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
import net.thunderbird.feature.mail.message.autocalendar.ScheduleDecision
import net.thunderbird.feature.mail.message.autocalendar.TaskScanPlan
import net.thunderbird.feature.mail.message.autocalendar.TaskSettingsRepository

/**
 * Keeps the periodic [TasksWorker] in line with the settings: scheduled while the feature is available and enabled,
 * cancelled otherwise, and rescheduled when the settings change.
 *
 * No network constraint: the worker only reads the local database.
 */
class TasksScheduler(
    private val workManager: WorkManager,
    private val settingsRepository: TaskSettingsRepository,
    private val availability: AiFeatureAvailability,
) {
    fun start(scope: CoroutineScope) {
        val available = availability.isAvailable(AiFeature.Tasks)
        settingsRepository.settings
            .map { settings -> TaskScanPlan.scheduleFor(available, settings) }
            .distinctUntilChanged()
            .onEach(::apply)
            .launchIn(scope)
    }

    private fun apply(decision: ScheduleDecision) {
        when (decision) {
            is ScheduleDecision.Schedule -> {
                val request = PeriodicWorkRequestBuilder<TasksWorker>(
                    decision.intervalMinutes.toLong(),
                    TimeUnit.MINUTES,
                )
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build()
                // UPDATE keeps the running schedule when only unrelated settings change.
                workManager.enqueueUniquePeriodicWork(
                    TasksWorker.WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
            }

            ScheduleDecision.Cancel -> workManager.cancelUniqueWork(TasksWorker.WORK_NAME)
        }
    }
}
