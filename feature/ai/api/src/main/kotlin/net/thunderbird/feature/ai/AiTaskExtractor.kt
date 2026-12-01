package net.thunderbird.feature.ai

import java.time.LocalDate

/**
 * Finds tasks or to-dos in the text of a message, without any UI, for the tasks list.
 *
 * The message text leaves the device. Only call this for accounts where the user agreed to it; the implementation
 * checks that again and never sends anything without consent.
 */
interface AiTaskExtractor {
    suspend fun extract(accountId: String, subject: String?, text: String, today: LocalDate): AiTaskResult
}

/**
 * @param description Short description of what has to be done.
 * @param dueDate `null` when the message gives no deadline.
 * @param confidence Between 0 and 1, as reported by the AI provider.
 */
data class AiTask(
    val description: String,
    val dueDate: LocalDate?,
    val confidence: Double,
)

sealed interface AiTaskResult {
    data class Found(val tasks: List<AiTask>) : AiTaskResult

    /** No task in the message, an answer that could not be understood, or every task had a low confidence. */
    data object NoTasks : AiTaskResult

    /** The user hasn't yet agreed to send messages of this account to the AI provider. */
    data object NoConsent : AiTaskResult

    /** The assistant or the task extraction is disabled, or the settings are incomplete. */
    data object NotConfigured : AiTaskResult

    data class Failed(val error: AiError) : AiTaskResult
}
