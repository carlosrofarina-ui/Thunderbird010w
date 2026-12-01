package com.fsck.k9.ui.briefing

import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.briefing.DailyBriefingSchedule
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings
import net.thunderbird.feature.ai.briefing.DailyBriefingSettingsRepository

/**
 * Keeps the daily briefing worker in line with the settings: one run a day, at the chosen time, while the feature is
 * available and enabled. Turning it off cancels the work.
 *
 * The first decision of a process uses `KEEP`, so opening the app does not move the run that is already scheduled.
 * Later changes (a new time) replace it.
 */
class DailyBriefingScheduler(
    private val workManager: WorkManager,
    private val settingsRepository: DailyBriefingSettingsRepository,
    private val availability: AiFeatureAvailability,
) {
    private var hasApplied = false

    fun start(scope: CoroutineScope) {
        settingsRepository.settings
            .map { settings -> Decision(availability.isAvailable(AiFeature.Briefing), settings) }
            .distinctUntilChanged()
            .onEach(::apply)
            .launchIn(scope)
    }

    private fun apply(decision: Decision) {
        if (!decision.available || !decision.settings.enabled || !decision.settings.isValid) {
            workManager.cancelUniqueWork(DailyBriefingWorker.WORK_NAME)
            hasApplied = true
            return
        }

        val delay = DailyBriefingSchedule.nextDelayMillis(
            now = java.time.Instant.now(),
            zoneId = ZoneId.systemDefault(),
            hour = decision.settings.hour,
            minute = decision.settings.minute,
        )
        val request = PeriodicWorkRequestBuilder<DailyBriefingWorker>(PERIOD_HOURS, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        val policy = if (hasApplied) {
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
        } else {
            ExistingPeriodicWorkPolicy.KEEP
        }
        workManager.enqueueUniquePeriodicWork(DailyBriefingWorker.WORK_NAME, policy, request)
        hasApplied = true
    }

    private data class Decision(
        val available: Boolean,
        val settings: DailyBriefingSettings,
    )

    private companion object {
        const val PERIOD_HOURS = 24L
    }
}
