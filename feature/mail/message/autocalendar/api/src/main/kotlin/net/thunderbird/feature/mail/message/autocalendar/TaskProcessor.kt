package net.thunderbird.feature.mail.message.autocalendar

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Counts only, so it is safe to log. */
data class TaskProcessSummary(
    val processed: Int = 0,
    val added: Int = 0,
    val discarded: Int = 0,
)

/**
 * Second half of the periodic task check: takes the messages the pre-filter left pending, gets the tasks with the
 * [TaskExtractor] and stores them.
 *
 * At most [maxExtractions] messages go to the AI per run. Provider failures stop the run and leave the rest pending
 * for the next one; without consent the message stays pending as well.
 */
class TaskProcessor(
    private val scanStore: TaskScanStore,
    private val taskStore: EmailTaskStore,
    private val source: BillMessageSource,
    private val extractor: TaskExtractor,
) {
    private class Run {
        var summary = TaskProcessSummary()
        var stopped = false
    }

    suspend fun process(
        now: Instant,
        zone: ZoneId,
        maxExtractions: Int = MAX_EXTRACTIONS_PER_RUN,
    ): TaskProcessSummary {
        val run = Run()
        var sent = 0
        for (pending in scanStore.getPending().sortedBy { it.dateMillis }) {
            if (sent >= maxExtractions || run.stopped) break
            if (handle(pending, now, zone, run)) sent++
        }
        return run.summary
    }

    /** Returns whether the message was sent to the AI. */
    private suspend fun handle(pending: PendingBillMessage, now: Instant, zone: ZoneId, run: Run): Boolean {
        val load = source.load(pending.accountUuid, pending.messageId)
        val message = (load as? BillMessageLoad.Loaded)?.message?.takeIf { it.text.isNotBlank() }
        if (message == null) {
            val stale = now.toEpochMilli() - pending.recordedAtMillis > UNAVAILABLE_GRACE_MILLIS
            if (load == BillMessageLoad.Protected || stale) discard(pending, now, run)
            return false
        }

        val today = now.atZone(zone).toLocalDate()
        val extraction = extractor.extract(pending.accountUuid, message, today)
        when (extraction) {
            is TaskExtraction.Found -> save(pending, message, extraction.tasks, now, run)
            TaskExtraction.NoTasks -> discard(pending, now, run)
            TaskExtraction.NoConsent -> Unit
            TaskExtraction.NotConfigured, TaskExtraction.Failed -> run.stopped = true
        }
        return extraction is TaskExtraction.Found || extraction == TaskExtraction.NoTasks
    }

    private suspend fun save(
        pending: PendingBillMessage,
        message: BillMessage,
        tasks: List<ExtractedTask>,
        now: Instant,
        run: Run,
    ) {
        val createdAt = now.toEpochMilli()
        val found = tasks.map { task ->
            EmailTask(
                id = EmailTasks.id(pending.accountUuid, pending.messageId, task.description),
                accountUuid = pending.accountUuid,
                messageId = pending.messageId,
                description = task.description,
                dueDate = task.dueDate,
                sender = message.sender,
                subject = message.subject,
                status = EmailTaskStatus.Open,
                createdAtMillis = createdAt,
            )
        }
        taskStore.putAll(found)
        resolve(pending, now, run) { it.copy(added = it.added + found.size) }
    }

    private suspend fun discard(pending: PendingBillMessage, now: Instant, run: Run) {
        resolve(pending, now, run) { it.copy(discarded = it.discarded + 1) }
    }

    private suspend fun resolve(
        pending: PendingBillMessage,
        now: Instant,
        run: Run,
        count: (TaskProcessSummary) -> TaskProcessSummary,
    ) {
        scanStore.removePending(pending.accountUuid, pending.messageId)
        scanStore.markEvaluated(pending.accountUuid, listOf(pending.messageId), now.toEpochMilli())
        run.summary = count(run.summary).let { it.copy(processed = it.processed + 1) }
    }

    companion object {
        const val MAX_EXTRACTIONS_PER_RUN = 10
        private val UNAVAILABLE_GRACE_MILLIS = TimeUnit.DAYS.toMillis(3)
    }
}
