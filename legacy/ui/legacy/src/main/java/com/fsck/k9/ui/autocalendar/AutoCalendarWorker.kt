package com.fsck.k9.ui.autocalendar

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarScanPlan
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarScanner
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.ScheduleDecision
import net.thunderbird.legacy.logging.Log

private const val TAG = "AutoCalendarWorker"

/**
 * Periodic check for bills in new messages. Reads the local database only, so it needs no network.
 *
 * This step only applies the local pre-filter and records the candidates; the AI extraction comes later.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep
 * its name: queued work refers to it by name.
 */
class AutoCalendarWorker(
    context: Context,
    parameters: WorkerParameters,
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AutoCalendarSettingsRepository,
    private val scanner: AutoCalendarScanner,
) : CoroutineWorker(context, parameters) {

    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        val settings = settingsRepository.settings.first()
        val decision = AutoCalendarScanPlan.scheduleFor(availability.isAvailable(AiFeature.AutoCalendar), settings)
        if (decision == ScheduleDecision.Cancel) return Result.success()

        return try {
            val summary = scanner.scan(settings, System.currentTimeMillis())
            // Counts only, never message data.
            Log.v(TAG, "scanned=%d candidates=%d", summary.scanned, summary.candidates)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "scan failed: %s", e.javaClass.simpleName)
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "auto_calendar_scan"
    }
}
