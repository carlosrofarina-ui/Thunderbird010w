package net.thunderbird.feature.mail.message.subscription

data class CancelledSubscription(
    val key: String,
    val accountId: String,
    val address: String,
    val cancelledAtMillis: Long,
)

interface SubscriptionHistoryStore {
    fun all(): List<CancelledSubscription>

    fun record(accountId: String, address: String, cancelledAtMillis: Long)

    fun clear()
}

object SubscriptionKey {
    fun of(accountId: String, address: String): String = "$accountId|${address.lowercase()}"
}
