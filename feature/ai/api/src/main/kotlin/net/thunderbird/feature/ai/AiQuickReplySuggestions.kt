package net.thunderbird.feature.ai

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Entry point for the short reply suggestions shown at the end of a message.
 *
 * Renders nothing unless the feature is available, the user enabled the assistant, configured it and kept the
 * quick replies switch on. The message text is read and sent to the provider only when the user asks for
 * suggestions and has consented for the account. Encrypted and signed messages are never offered.
 */
interface AiQuickReplySuggestions {
    /**
     * @param accountId Identifies the account the message belongs to; consent is asked once per account.
     * @param messageKey Stable identifier of the message, used to keep the suggestions while the message stays open.
     * @param subject The subject of the message, if known.
     * @param senderAddress The address of the sender, used to skip automated senders.
     * @param selfAddresses The addresses of the account, used to skip messages the user sent.
     * @param textProvider Returns the plain text of the message. Called only when the user asks for suggestions.
     * @param onReplyClick Called with the chosen suggestion; opens the composer as a reply, without sending.
     */
    @Suppress("UnstableCollections")
    @Composable
    fun Content(
        accountId: String,
        messageKey: String,
        subject: String?,
        senderAddress: String?,
        selfAddresses: List<String>,
        textProvider: () -> String,
        onReplyClick: (String) -> Unit,
        modifier: Modifier,
    )
}
