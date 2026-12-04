package net.thunderbird.feature.ai.contact

/**
 * One message exchanged with a contact, as read from the local mail database.
 *
 * @property threadKey identifies the conversation, per account.
 * @property messageIdHeader the `Message-ID` of a sent message, used to find its follow-up reminder; `null` otherwise.
 * @property parentDateMillis date of the message this one answers, when that message is on the other side of the
 * conversation (a sent reply to a received message, or a received reply to a sent one).
 * @property snippet a short preview already stored by the mail client; empty when there is none.
 */
data class ContactMessageRow(
    val accountId: String,
    val isSent: Boolean,
    val dateMillis: Long,
    val threadKey: String,
    val messageIdHeader: String?,
    val parentDateMillis: Long?,
    val subject: String,
    val snippet: String,
)

/** What the contact panel reads from the mail database. Only local data; implemented by the legacy mail store. */
data class ContactMailData(
    val rows: List<ContactMessageRow>,
    val overdueFollowUps: Int,
)

interface ContactMailSource {
    /** Messages with [address] dated since [sinceMillis] (or the newest one before it), for every account. */
    suspend fun load(address: String, sinceMillis: Long): ContactMailData
}

/**
 * The numbers of the contact panel.
 *
 * @property waitingOnThem conversations whose last message is mine.
 * @property waitingOnMe conversations whose last message is theirs.
 * @property overdueFollowUps sent messages to the contact with an overdue follow-up reminder nobody answered (PR-69).
 */
data class ContactStats(
    val exchanged: Int,
    val lastContactMillis: Long?,
    val myAverageResponseMillis: Long?,
    val theirAverageResponseMillis: Long?,
    val waitingOnThem: Int,
    val waitingOnMe: Int,
    val overdueFollowUps: Int,
)
