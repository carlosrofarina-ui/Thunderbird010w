package net.thunderbird.feature.mail.message.subscription

/**
 * One message that belongs to a sender detected as a mailing list.
 */
data class SubscriptionMessage(
    val key: String,
    val accountId: String,
    val address: String,
    val name: String?,
    val dateMillis: Long,
)

/**
 * Grouped messages of one sender in one account.
 */
data class SubscriptionSenderGroup(
    val accountId: String,
    val address: String,
    val name: String?,
    val messageCount: Int,
    val lastMessageDateMillis: Long,
)

/**
 * Grouping by sender, in the same spirit as the automated-message grouping of PR-48: one line per sender, with the
 * number of messages and the most recent name.
 */
object SubscriptionGrouping {
    fun group(messages: List<SubscriptionMessage>): List<SubscriptionSenderGroup> {
        return messages
            .filter { it.address.isNotBlank() }
            .groupBy { it.accountId to it.address.lowercase() }
            .map { (_, senderMessages) ->
                val latest = senderMessages.maxBy { it.dateMillis }
                SubscriptionSenderGroup(
                    accountId = latest.accountId,
                    address = latest.address.lowercase(),
                    name = latest.name?.takeIf { it.isNotBlank() },
                    messageCount = senderMessages.size,
                    lastMessageDateMillis = latest.dateMillis,
                )
            }
            .sortedWith(
                compareByDescending<SubscriptionSenderGroup> { it.messageCount }
                    .thenByDescending { it.lastMessageDateMillis },
            )
    }
}
