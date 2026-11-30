package com.fsck.k9.ui.autocalendar

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarProcessor
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarScanPlan
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarScanner
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.ScheduleDecision
import net.thunderbird.legacy.logging.Log

private const val TAG = "AutoCalendarWorker"

/**
 * Periodic check for bills in new messages. Reads the local database only, so it needs no network.
 *
 * Applies the local pre-filter, then asks the AI about the candidates and adds or suggests the due dates, as the mode
 * of the settings says. Only the AI call uses the network.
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
    private val processor: AutoCalendarProcessor,
) : CoroutineWorker(context, parameters) {

    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        val settings = settingsRepository.settings.first()
        val decision = AutoCalendarScanPlan.scheduleFor(availability.isAvailable(AiFeature.AutoCalendar), settings)
        if (decision == ScheduleDecision.Cancel) return Result.success()

        return try {
            val now = System.currentTimeMillis()
            val summary = scanner.scan(settings, now)
            val result = processor.process(settings, Instant.ofEpochMilli(now), ZoneId.systemDefault())
            // Counts only, never message data.
            Log.v(TAG, "scanned=%d candidates=%d", summary.scanned, summary.candidates)
            Log.v(
                TAG,
                "processed=%d added=%d suggested=%d discarded=%d cancelled=%d",
                result.processed,
                result.added,
                result.suggested,
                result.discarded,
                result.cancelled,
            )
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
