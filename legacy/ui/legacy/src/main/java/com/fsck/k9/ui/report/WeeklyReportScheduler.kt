package com.fsck.k9.ui.report

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import net.thunderbird.feature.ai.report.WeeklyReportAvailability
import net.thunderbird.feature.ai.report.WeeklyReportSchedule
import net.thunderbird.feature.ai.report.WeeklyReportSettings
import net.thunderbird.feature.ai.report.WeeklyReportSettingsRepository

/**
 * Keeps the weekly report worker in line with the settings: one run a week, at the chosen day and time, while the
 * flag is on and the notification is enabled. Turning either off cancels the work.
 *
 * The first decision of a process uses `KEEP`, so opening the app does not move the run already scheduled. Later
 * changes (a new day or time) replace it.
 */
class WeeklyReportScheduler(
    private val workManager: WorkManager,
    private val settingsRepository: WeeklyReportSettingsRepository,
    private val availability: WeeklyReportAvailability,
) {
    private var hasApplied = false

    fun start(scope: CoroutineScope) {
        settingsRepository.settings
            .map { settings -> Decision(availability.isEnabled(), settings) }
            .distinctUntilChanged()
            .onEach(::apply)
            .launchIn(scope)
    }

    private fun apply(decision: Decision) {
        if (!decision.available || !decision.settings.enabled || !decision.settings.isValid) {
            workManager.cancelUniqueWork(WeeklyReportWorker.WORK_NAME)
            hasApplied = true
            return
        }

        val delay = WeeklyReportSchedule.nextDelayMillis(
            now = Instant.now(),
            zoneId = ZoneId.systemDefault(),
            dayOfWeek = decision.settings.dayOfWeek,
            hour = decision.settings.hour,
            minute = decision.settings.minute,
        )
        val request = PeriodicWorkRequestBuilder<WeeklyReportWorker>(PERIOD_DAYS, TimeUnit.DAYS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        val policy = if (hasApplied) {
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
        } else {
            ExistingPeriodicWorkPolicy.KEEP
        }
        workManager.enqueueUniquePeriodicWork(WeeklyReportWorker.WORK_NAME, policy, request)
        hasApplied = true
    }

    private data class Decision(
        val available: Boolean,
        val settings: WeeklyReportSettings,
    )

    private companion object {
        const val PERIOD_DAYS = 7L
    }
}
