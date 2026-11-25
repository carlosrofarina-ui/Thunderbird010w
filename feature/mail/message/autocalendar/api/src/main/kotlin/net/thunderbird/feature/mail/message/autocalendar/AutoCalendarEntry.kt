package net.thunderbird.feature.mail.message.autocalendar

import java.text.Normalizer
import java.time.LocalDate

/**
 * What was extracted from one message.
 *
 * @param messageId Identifies the message inside the account, for example the folder with the server UID.
 * @param amountCents `null` when the message has no readable amount.
 */
data class AutoCalendarCandidate(
    val accountUuid: String,
    val messageId: String,
    val category: AutoCalendarCategory,
    val dueDate: LocalDate,
    val amountCents: Long?,
    val issuer: String,
) {
    /**
     * Same bill, whichever message mentions it (the original and the "reminder" e-mails of the issuer).
     */
    val fingerprint: String
        get() = listOf(category.key, dueDate.toString(), amountCents?.toString().orEmpty(), normalizedIssuer())
            .joinToString("|")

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
}

data class AutoCalendarEntry(
    val candidate: AutoCalendarCandidate,
    val status: AutoCalendarEntryStatus,
    val eventId: Long? = null,
    val updatedAtMillis: Long,
)

object AutoCalendarEntries {
    const val MAX_ENTRIES = 500

    /** Keeps the [max] most recently changed entries, so the history does not grow forever. */
    fun prune(entries: List<AutoCalendarEntry>, max: Int = MAX_ENTRIES): List<AutoCalendarEntry> =
        if (entries.size <= max) entries else entries.sortedByDescending { it.updatedAtMillis }.take(max)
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
