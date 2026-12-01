package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate

/**
 * Where the periodic task check remembers how far it got and what it found. Its own ConfigStore; no table of the
 * original app is touched.
 */
interface TaskScanStore {
    /** Messages dated up to here were already looked at, or `null` before the first run for the account. */
    suspend fun getCursor(accountUuid: String): Long?

    suspend fun setCursor(accountUuid: String, cursorMillis: Long)

    suspend fun getPending(): List<PendingBillMessage>

    /** Adds the message unless the same account and message is already there. */
    suspend fun addPending(message: PendingBillMessage)

    suspend fun removePending(accountUuid: String, messageId: String)

    suspend fun getEvaluated(): List<EvaluatedMessage>

    /** Remembers that these messages were evaluated, so they are not offered again. */
    suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long)
}

/** Stores the tasks found in the messages. Its own ConfigStore; kept apart from the calendar entries. */
interface EmailTaskStore {
    suspend fun getAll(): List<EmailTask>

    suspend fun get(id: String): EmailTask?

    /** Adds the tasks, merging with the ones already stored and keeping the user's choices. */
    suspend fun putAll(tasks: List<EmailTask>)

    suspend fun updateStatus(id: String, status: EmailTaskStatus)

    /** Remembers that the user was warned about [dueDate] for these tasks. */
    suspend fun markNotified(ids: Collection<String>, dueDate: LocalDate)

    suspend fun remove(id: String)
}

/** Tells the user about tasks that are about to fall due. */
interface TaskNotifier {
    fun notifyDue(task: EmailTask)

    fun cancel(taskId: String)
}
