package net.thunderbird.feature.ai

/**
 * One message of a conversation, as handed to the AI assistant to summarize the whole thread.
 *
 * [text] leaves the device only after the user asks for a summary and consents for the account.
 */
data class AiThreadMessage(
    val sender: String?,
    val date: Long?,
    val subject: String?,
    val text: String,
)
