package net.thunderbird.feature.mail.message.autocalendar

import java.text.Normalizer
import java.time.LocalDate

/**
 * What was extracted from one message.
 *
 * @param messageId Identifies the message inside the account, for example the folder with the server UID.
 * @param amountCents `null` when the message has no readable amount.
 * @param issuer Who charges (bills) or the title of the meeting.
 * @param meeting Only for [AutoCalendarCategory.Meetings]: the start time and the other details of the event.
 * [dueDate] is then the day the meeting starts.
 */
data class AutoCalendarCandidate(
    val accountUuid: String,
    val messageId: String,
    val category: AutoCalendarCategory,
    val dueDate: LocalDate,
    val amountCents: Long?,
    val issuer: String,
    val meeting: MeetingDetails? = null,
) {
    /**
     * Whether [fingerprint] says something about the bill. Without amount and issuer every message would look like the
     * same bill, so such candidates are only deduplicated by message.
     */
    val hasIdentity: Boolean
        get() = amountCents != null || issuer.isNotBlank()

    /**
     * Same bill, whichever message mentions it (the original and the "reminder" e-mails of the issuer).
     */
    val fingerprint: String
        get() = if (meeting != null) {
            // Same invitation (by UID) or, without one, same title at the same start.
            listOf(
                category.key,
                meeting.uid?.let { "uid:$it" } ?: "title:${normalizedIssuer()}",
                dueDate.toString(),
                meeting.startTime.toString(),
            ).joinToString("|")
        } else {
            listOf(category.key, dueDate.toString(), amountCents?.toString().orEmpty(), normalizedIssuer())
                .joinToString("|")
        }

    private fun normalizedIssuer(): String = Normalizer.normalize(issuer, Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .lowercase()
        .replace(WHITESPACE, " ")
        .trim()

    private companion object {
        val DIACRITICS = Regex("\\p{M}+")
        val WHITESPACE = Regex("\\s+")
    }
}

enum class AutoCalendarEntryStatus {
    /** Found, waiting for the user (mode Ask) or only listed (mode SuggestOnly). */
    Suggested,

    /** In the calendar, see [AutoCalendarEntry.eventId]. */
    Added,

    /** The user said no. */
    Ignored,

    /** Was added and the user undid it. */
    Undone,

    /** Writing to the calendar failed; the next run tries again. */
    Failed,

    /** The sender cancelled the meeting; the event was removed from the calendar when possible. */
    Cancelled,
}

/**
 * @param sender Who sent the message, for the event description.
 * @param subject Subject of the message, for the event description.
 * @param paymentCode The "linha digitavel". Only kept when the user turned that option on.
 */
data class AutoCalendarEntry(
    val candidate: AutoCalendarCandidate,
    val status: AutoCalendarEntryStatus,
    val eventId: Long? = null,
    val updatedAtMillis: Long,
    val sender: String = "",
    val subject: String = "",
    val paymentCode: String? = null,
) {
    /** Bill or meeting. */
    val category: AutoCalendarCategory get() = candidate.category
}

object AutoCalendarEntries {
    const val MAX_ENTRIES = 500

    /**
     * Keeps [max] entries, so the history does not grow forever. The ones whose due date is furthest in the past go
     * first, then the least recently changed.
     */
    fun prune(entries: List<AutoCalendarEntry>, max: Int = MAX_ENTRIES): List<AutoCalendarEntry> =
        if (entries.size <= max) {
            entries
        } else {
            entries
                .sortedWith(
                    compareByDescending<AutoCalendarEntry> { it.candidate.dueDate }
                        .thenByDescending { it.updatedAtMillis },
                )
                .take(max)
        }
}

/**
 * Remembers which message became which calendar event, so nothing is added twice. Stored in its own ConfigStore; no
 * table of the original app is touched.
 */
interface AutoCalendarEntryStore {
    suspend fun get(accountUuid: String, messageId: String): AutoCalendarEntry?

    suspend fun getAll(): List<AutoCalendarEntry>

    /** Adds the entry or replaces the one of the same account and message. */
    suspend fun put(entry: AutoCalendarEntry)

    suspend fun remove(accountUuid: String, messageId: String)
}
