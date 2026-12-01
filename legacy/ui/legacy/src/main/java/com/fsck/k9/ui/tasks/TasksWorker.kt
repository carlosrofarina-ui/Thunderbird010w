package com.fsck.k9.ui.tasks

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.ScheduleDecision
import net.thunderbird.feature.mail.message.autocalendar.TaskProcessor
import net.thunderbird.feature.mail.message.autocalendar.TaskReminders
import net.thunderbird.feature.mail.message.autocalendar.TaskScanPlan
import net.thunderbird.feature.mail.message.autocalendar.TaskScanner
import net.thunderbird.feature.mail.message.autocalendar.TaskSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.TaskNotifier
import net.thunderbird.legacy.logging.Log

private const val TAG = "TasksWorker"

/**
 * Periodic check for tasks in new messages. Reads the local database only, so it needs no network except for the AI
 * call of the candidates.
 *
 * Applies the local pre-filter, asks the AI about the candidates, stores the tasks and warns about the ones that fall
 * due today or tomorrow.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep its
 * name: queued work refers to it by name.
 */
class TasksWorker(
    context: Context,
    parameters: WorkerParameters,
    private val availability: AiFeatureAvailability,
    private val settingsRepository: TaskSettingsRepository,
    private val scanner: TaskScanner,
    private val processor: TaskProcessor,
    private val taskStore: EmailTaskStore,
    private val notifier: TaskNotifier,
) : CoroutineWorker(context, parameters) {

    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        val settings = settingsRepository.settings.first()
        val decision = TaskScanPlan.scheduleFor(availability.isAvailable(AiFeature.Tasks), settings)
        if (decision == ScheduleDecision.Cancel) return Result.success()

        return try {
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val instant = Instant.ofEpochMilli(now)
            val summary = scanner.scan(settings, now)
            val result = processor.process(instant, zone)
            val due = TaskReminders.dueForReminder(taskStore.getAll(), instant.atZone(zone).toLocalDate())
            due.forEach(notifier::notifyDue)
            due.groupBy { it.dueDate }.forEach { (dueDate, tasks) ->
                if (dueDate != null) taskStore.markNotified(tasks.map { it.id }, dueDate)
            }
            // Counts only, never message or task data.
            Log.v(TAG, "scanned=%d candidates=%d", summary.scanned, summary.candidates)
            Log.v(TAG, "processed=%d added=%d discarded=%d", result.processed, result.added, result.discarded)
            Log.v(TAG, "reminders=%d", due.size)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "scan failed: %s", e.javaClass.simpleName)
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "tasks_scan"
    }
}
