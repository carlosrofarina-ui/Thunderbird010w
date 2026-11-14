package net.thunderbird.feature.ai

/**
 * Summarizes the text of a message without any UI, e.g. from a notification action.
 *
 * The message text leaves the device. Only call this after the user asked for a summary.
 */
interface AiMessageTextSummarizer {
    /** Whether summaries are switched on by the feature flags. Says nothing about the user's AI settings. */
    fun isAvailable(): Boolean

    suspend fun summarize(accountId: String, subject: String?, text: String): AiSummaryResult
}

sealed interface AiSummaryResult {
    data class Success(val summary: String) : AiSummaryResult

    /** The user hasn't yet agreed to send messages of this account to the AI provider. */
    data object NoConsent : AiSummaryResult

    /** The assistant is disabled or its settings are incomplete. */
    data object NotConfigured : AiSummaryResult

    data class Failed(val error: AiError) : AiSummaryResult
}
