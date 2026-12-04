package net.thunderbird.feature.mail.message.autocalendar

import java.text.Normalizer
import java.time.LocalDate

enum class EmailTaskStatus {
    Open,
    Done,
}

/**
 * A task or to-do found in an e-mail.
 *
 * @param id Stable key derived from the account, the message and the normalized description, see [EmailTasks.id].
 * @param messageId Origin of the task, for opening the e-mail. Same value as in [ScannedMessage.messageId].
 * @param dueDate `null` when the message gives no deadline.
 * @param sender Who sent the message, for the task list.
 * @param notifiedForDueDate The due date the user was already warned about. A new due date warns again.
 * @param completedAtMillis When the task was marked done; `null` while open or for tasks finished before this existed.
 */
data class EmailTask(
    val id: String,
    val accountUuid: String,
    val messageId: String,
    val description: String,
    val dueDate: LocalDate?,
    val sender: String,
    val subject: String,
    val status: EmailTaskStatus,
    val createdAtMillis: Long,
    val notifiedForDueDate: LocalDate? = null,
    val completedAtMillis: Long? = null,
)

/** Pure rules of the task list: stable keys, merging of repeated findings, ordering and the size limit. */
object EmailTasks {
    const val MAX_TASKS = 500

    private val MARKS = Regex("\\p{M}+")
    private val WHITESPACE = Regex("\\s+")

    /** Same task, whichever case, accents or spacing the AI used. */
    fun id(accountUuid: String, messageId: String, description: String): String =
        "$accountUuid|$messageId|${normalize(description)}"

    fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(MARKS, "")
        .lowercase()
        .replace(WHITESPACE, " ")
        .trim()

    /**
     * Adds [incoming] to [existing], keeping the state the user already chose: a done task stays done, the creation
     * time does not move, and a warning is only kept while the due date is the same. Keeps the newest [MAX_TASKS].
     */
    fun merge(existing: List<EmailTask>, incoming: List<EmailTask>): List<EmailTask> {
        val merged = LinkedHashMap<String, EmailTask>(existing.size + incoming.size)
        existing.forEach { merged[it.id] = it }
        incoming.forEach { task ->
            val old = merged[task.id]
            merged[task.id] = if (old == null) task else mergeOne(old, task)
        }
        return merged.values
            .sortedByDescending { it.createdAtMillis }
            .take(MAX_TASKS)
    }

    private fun mergeOne(old: EmailTask, new: EmailTask): EmailTask = new.copy(
        status = if (old.status == EmailTaskStatus.Done) EmailTaskStatus.Done else new.status,
        createdAtMillis = old.createdAtMillis,
        completedAtMillis = old.completedAtMillis,
        notifiedForDueDate = old.notifiedForDueDate.takeIf { new.dueDate == old.dueDate },
    )

    /** Open before done, the nearest due date first, tasks without a due date after the dated ones. */
    fun sorted(tasks: List<EmailTask>): List<EmailTask> = tasks.sortedWith(
        compareBy<EmailTask> { it.status == EmailTaskStatus.Done }
            .thenBy { it.dueDate == null }
            .thenBy { it.dueDate },
    )
}
