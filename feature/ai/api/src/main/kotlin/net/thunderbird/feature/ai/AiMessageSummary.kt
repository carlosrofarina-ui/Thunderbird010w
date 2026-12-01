package net.thunderbird.feature.ai

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Entry point for summarizing a message with the AI assistant.
 *
 * Renders nothing unless the feature is available and the user enabled and configured the assistant. Message text
 * is only read, and only sent to the provider, after the user asks for a summary and has consented for the account.
 */
interface AiMessageSummary {
    /**
     * @param accountId Identifies the account the message belongs to; consent is asked once per account.
     * @param messageKey Stable identifier of the message, used to keep the summary while the message stays open.
     * @param subject The subject of the message, if known.
     * @param textProvider Returns the plain text of the message. Called only when a summary is requested.
     * @param threadKey Stable identifier of the conversation, used to cache its summary.
     * @param threadMessagesProvider Returns every message of the conversation, oldest or newest first.
     *   Called only when the user asks to summarize the conversation.
     */
    @Composable
    fun Content(
        accountId: String,
        messageKey: String,
        subject: String?,
        textProvider: () -> String,
        threadKey: String,
        threadMessagesProvider: suspend () -> List<AiThreadMessage>,
        modifier: Modifier,
    )
}
