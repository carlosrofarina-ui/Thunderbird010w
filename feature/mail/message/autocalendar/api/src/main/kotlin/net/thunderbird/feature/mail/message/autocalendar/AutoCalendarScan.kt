package net.thunderbird.feature.mail.message.autocalendar

/**
 * A message that passed the local pre-filter and waits for the AI extraction.
 *
 * No subject, sender or text is kept here: the extraction reads the message again from the mailbox using [messageId].
 *
 * @param messageId Identifies the message inside the account, same value as in [AutoCalendarCandidate.messageId]. For
 * [AutoCalendarCategory.Meetings] it carries the suffix of [MeetingKeys], so the bill and the meeting of the same
 * message are two records.
 * @param category What the pre-filter thinks the message is.
 */
data class PendingBillMessage(
    val accountUuid: String,
    val messageId: String,
    val dateMillis: Long,
    val reason: BillPrefilterReason,
    val recordedAtMillis: Long,
    val category: AutoCalendarCategory = AutoCalendarCategory.BillsAndInvoices,
)

object PendingBills {
    const val MAX_PENDING = 200

    /** Keeps the [max] most recently recorded ones. */
    fun prune(pending: List<PendingBillMessage>, max: Int = MAX_PENDING): List<PendingBillMessage> =
        if (pending.size <= max) {
            pending
        } else {
            pending.sortedByDescending { it.recordedAtMillis }.take(max)
        }
}

/** A message the check already looked at (candidate or not), so it is never evaluated twice. */
data class EvaluatedMessage(
    val accountUuid: String,
    val messageId: String,
    val evaluatedAtMillis: Long,
)

object EvaluatedMessages {
    const val MAX_EVALUATED = 1000

    /** Keeps the [max] most recently evaluated ones. */
    fun prune(evaluated: List<EvaluatedMessage>, max: Int = MAX_EVALUATED): List<EvaluatedMessage> =
        if (evaluated.size <= max) {
            evaluated
        } else {
            evaluated.sortedByDescending { it.evaluatedAtMillis }.take(max)
        }
}

/**
 * Where the periodic check remembers how far it got and what it found. Own ConfigStore; no table of the original app
 * is touched.
 */
interface AutoCalendarScanStore {
    /** Messages dated up to here were already looked at, or `null` before the first run for the account. */
    suspend fun getCursor(accountUuid: String): Long?

    suspend fun setCursor(accountUuid: String, cursorMillis: Long)

    suspend fun getPending(): List<PendingBillMessage>

    /** Adds the message unless the same account and message is already there. */
    suspend fun addPending(message: PendingBillMessage)

    suspend fun removePending(accountUuid: String, messageId: String)

    suspend fun getEvaluated(): List<EvaluatedMessage>

    /**
     * Remembers that these messages were evaluated. The AI extraction also calls this for messages it discarded, so
     * they are not offered again.
     */
    suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long)
}

/** A message of the Inbox, as the pre-filter needs it. */
data class ScannedMessage(
    val accountUuid: String,
    val messageId: String,
    val senderName: String,
    val senderEmail: String,
    val subject: String,
    val preview: String,
    val dateMillis: Long,
    val hasAttachments: Boolean = false,
)

/**
 * Reads the local message database. Never contacts a server.
 */
interface AutoCalendarMailbox {
    /** Accounts that have an Inbox to look at. */
    fun accountUuids(): List<String>

    /**
     * Inbox messages of the account received at or after [sinceMillis], oldest first, at most [limit]. The date is the
     * one the device recorded when the message arrived, not the sender's.
     */
    suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<ScannedMessage>
}
