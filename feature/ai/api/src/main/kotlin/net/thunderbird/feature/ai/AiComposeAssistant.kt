package net.thunderbird.feature.ai

import androidx.compose.runtime.Composable

/**
 * Entry point for drafting message text with the AI assistant.
 *
 * Shows a sheet where the user describes what the message should say. The original message is only sent to the
 * provider after the user asks for a draft and has consented for the account.
 */
interface AiComposeAssistant {
    /**
     * @param accountId Identifies the account the message is written from; consent is asked once per account.
     * @param originalMessage Plain text of the message being answered, or `null` when there is none.
     * @param onInsert Called with the drafted text when the user accepts it.
     * @param onDismiss Called when the sheet is closed without a draft.
     */
    @Composable
    fun Content(
        accountId: String,
        originalMessage: String?,
        onInsert: (String) -> Unit,
        onDismiss: () -> Unit,
    )
}
