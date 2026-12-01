package net.thunderbird.feature.mail.message.subscription

interface SubscriptionRepository {
    /**
     * Senders with a usable `List-Unsubscribe` header, except the ones already cancelled.
     */
    suspend fun findSenders(): List<SubscriptionSender>

    /**
     * Moves every loaded message of the sender in the given account to the Trash folder.
     */
    suspend fun moveSenderMessagesToTrash(accountId: String, address: String)
}
