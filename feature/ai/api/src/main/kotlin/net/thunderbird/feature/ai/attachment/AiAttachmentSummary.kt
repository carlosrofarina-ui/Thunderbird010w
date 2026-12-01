package net.thunderbird.feature.ai.attachment

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Entry point for summarizing an attachment with the smart attachments feature.
 *
 * The attachment is read on the device: only the extracted text is sent to the AI provider, never the file. Bills
 * and invoices are detected locally from the same text.
 */
interface AiAttachmentSummary {
    /**
     * @param accountId Identifies the account the message belongs to; consent is asked once per account.
     * @param messageKey Stable identifier of the message, used to keep the card while the message stays open.
     * @param attachmentKey Stable identifier of the attachment, used to keep the response while it stays open.
     * @param fileName The attachment display name, shown in the card.
     * @param mimeType The attachment MIME type, if known.
     * @param contentProvider Downloads and returns the attachment bytes, or `null` when it cannot be read. Called
     *   only when the user asks for the summary.
     * @param onClose Hides the card.
     */
    @Composable
    fun Content(
        accountId: String,
        messageKey: String,
        attachmentKey: String,
        fileName: String,
        mimeType: String?,
        contentProvider: suspend () -> ByteArray?,
        onClose: () -> Unit,
        modifier: Modifier,
    )
}
