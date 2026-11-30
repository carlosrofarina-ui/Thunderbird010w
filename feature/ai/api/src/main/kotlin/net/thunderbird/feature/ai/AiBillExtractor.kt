package net.thunderbird.feature.ai

import java.time.LocalDate

/**
 * Finds a bill or invoice with a due date in the text of a message, without any UI, for the automatic calendar.
 *
 * The message text leaves the device. Only call this for accounts where the user agreed to it; the implementation
 * checks that again and never sends anything without consent.
 */
interface AiBillExtractor {
    suspend fun extract(accountId: String, subject: String?, text: String, today: LocalDate): AiBillResult
}

/**
 * @param amountCents `null` when the message has no readable amount.
 * @param category Stable key of the category, e.g. `bill`.
 * @param confidence Between 0 and 1, as reported by the AI provider.
 */
data class AiBill(
    val issuer: String,
    val amountCents: Long?,
    val dueDate: LocalDate,
    val paymentCode: String?,
    val category: String,
    val confidence: Double,
)

sealed interface AiBillResult {
    data class Found(val bill: AiBill) : AiBillResult

    /** No bill with a due date, an answer that could not be understood, or a confidence that is too low. */
    data object NotABill : AiBillResult

    /** The user hasn't yet agreed to send messages of this account to the AI provider. */
    data object NoConsent : AiBillResult

    /** The assistant or the automatic calendar is disabled, or the settings are incomplete. */
    data object NotConfigured : AiBillResult

    data class Failed(val error: AiError) : AiBillResult
}
