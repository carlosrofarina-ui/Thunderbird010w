package net.thunderbird.feature.mail.message.subscription

/**
 * Sender of a mailing list found in the Inbox.
 */
data class SubscriptionSender(
    val accountId: String,
    val address: String,
    val name: String?,
    val messageCount: Int,
    val lastMessageDateMillis: Long,
    val method: UnsubscribeMethod,
)
