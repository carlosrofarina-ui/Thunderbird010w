package net.thunderbird.feature.mail.message.followup

/**
 * A reminder to check whether anybody answered a sent message.
 *
 * @property key see [FollowUpKey].
 * @property accountId the account the message was sent from.
 * @property messageIdHeader the `Message-ID` header of the sent message.
 * @property subject the subject of the sent message, shown in the notification.
 * @property dueMillis when to check for an answer, in epoch milliseconds.
 */
data class FollowUpReminder(
    val key: String,
    val accountId: String,
    val messageIdHeader: String,
    val subject: String,
    val dueMillis: Long,
)

/**
 * Builds the key of a reminder from the account and the `Message-ID` header of the sent message.
 */
object FollowUpKey {
    @JvmStatic
    fun of(accountId: String, messageIdHeader: String?): String? {
        val messageId = messageIdHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return "$accountId|$messageId"
    }
}
