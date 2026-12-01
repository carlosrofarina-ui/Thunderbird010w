package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate

/**
 * A task the AI found in a message.
 *
 * @param description Short description of what has to be done.
 * @param dueDate `null` when the message gives no deadline.
 * @param confidence Between 0 and 1, as reported by the AI provider.
 */
data class ExtractedTask(
    val description: String,
    val dueDate: LocalDate?,
    val confidence: Double,
)

sealed interface TaskExtraction {
    data class Found(val tasks: List<ExtractedTask>) : TaskExtraction

    /** No task in the message, or an answer that could not be understood. */
    data object NoTasks : TaskExtraction

    /** The user did not agree to send this account's messages to the AI. Asked again on a later run. */
    data object NoConsent : TaskExtraction

    /** The AI assistant is off or incomplete: the whole run stops. */
    data object NotConfigured : TaskExtraction

    /** The provider could not be reached or refused: the whole run stops and tries again later. */
    data object Failed : TaskExtraction
}

/** Asks the AI provider for the tasks in a message, after checking consent. */
interface TaskExtractor {
    suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): TaskExtraction
}
