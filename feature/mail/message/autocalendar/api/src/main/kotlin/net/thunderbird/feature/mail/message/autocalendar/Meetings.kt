package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * What a meeting adds to a [AutoCalendarCandidate]. The date is [AutoCalendarCandidate.dueDate]; the time zone is the
 * one of the device, to which invitations are already converted.
 *
 * @param uid The `UID` of the `.ics` invitation, `null` for a meeting found in the text.
 * @param sequence The `SEQUENCE` of the invitation; a higher one is a newer version of the same meeting.
 */
data class MeetingDetails(
    val startTime: LocalTime,
    val durationMinutes: Int = DEFAULT_DURATION_MINUTES,
    val location: String? = null,
    val uid: String? = null,
    val sequence: Int = 0,
) {
    companion object {
        const val DEFAULT_DURATION_MINUTES = 60
        const val MAX_DURATION_MINUTES = 24 * 60
    }
}

/** A calendar invitation (`.ics`) read from a message, with the times in the local time zone of the device. */
data class MeetingInvite(
    val uid: String?,
    val sequence: Int,
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime?,
    val isAllDay: Boolean,
    val location: String?,
    val isCancelled: Boolean,
)

/** A meeting the AI found in the text of a message. [start] is in the local time zone of the device. */
data class ExtractedMeeting(
    val title: String,
    val start: LocalDateTime,
    val durationMinutes: Int,
    val location: String?,
    val confidence: Double,
)

sealed interface MeetingExtraction {
    data class Found(val meeting: ExtractedMeeting) : MeetingExtraction

    /** Not a meeting with a date and a time, an unusable answer, or a confidence too low to trust. */
    data object NotAMeeting : MeetingExtraction

    /** The user did not agree to send this account's messages to the AI. Asked again on a later run. */
    data object NoConsent : MeetingExtraction

    /** The AI assistant is off or incomplete: the whole run stops. */
    data object NotConfigured : MeetingExtraction

    /** The provider could not be reached or refused: the whole run stops and tries again later. */
    data object Failed : MeetingExtraction
}

/** Asks the AI provider for the meeting in a message, after checking consent. */
interface MeetingExtractor {
    suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): MeetingExtraction
}

/**
 * A message can be a bill and a meeting at once, and each has its own entry and its own pending record. The key of the
 * meeting one is the message id with a suffix, so nothing in the stores needs to change.
 */
object MeetingKeys {
    private const val SUFFIX = "|meeting"

    fun entryKey(messageId: String): String = if (messageId.endsWith(SUFFIX)) messageId else messageId + SUFFIX

    fun sourceMessageId(key: String): String = key.removeSuffix(SUFFIX)

    fun isMeetingKey(key: String): Boolean = key.endsWith(SUFFIX)
}

/** What to do with an invitation, from what is already known about its UID. */
sealed interface MeetingInviteAction {
    /** Nothing to do: already known, older version, cancellation of something never added, declined by the user. */
    data object Ignore : MeetingInviteAction

    /** A meeting not seen before: goes through the usual decision (mode, dedup, expiry). */
    data object Create : MeetingInviteAction

    /** A newer version (higher `SEQUENCE`) of a meeting that has an entry. */
    data class Update(val existing: AutoCalendarEntry) : MeetingInviteAction

    /** The sender cancelled a meeting that has an entry. */
    data class Cancel(val existing: AutoCalendarEntry) : MeetingInviteAction
}

object MeetingInviteDecider {
    private val LIVE = setOf(
        AutoCalendarEntryStatus.Suggested,
        AutoCalendarEntryStatus.Added,
        AutoCalendarEntryStatus.Failed,
    )

    fun decide(invite: MeetingInvite, accountUuid: String, entries: List<AutoCalendarEntry>): MeetingInviteAction {
        val uid = invite.uid?.trim()?.takeIf { it.isNotEmpty() }
        val existing = uid?.let { find(it, accountUuid, entries) }
        val known = existing?.candidate?.meeting?.sequence ?: 0
        return when {
            invite.isAllDay -> MeetingInviteAction.Ignore

            invite.isCancelled ->
                if (existing != null && existing.status in LIVE && invite.sequence >= known) {
                    MeetingInviteAction.Cancel(existing)
                } else {
                    MeetingInviteAction.Ignore
                }

            existing == null -> MeetingInviteAction.Create

            existing.status !in LIVE -> MeetingInviteAction.Ignore

            invite.sequence > known -> MeetingInviteAction.Update(existing)

            else -> MeetingInviteAction.Ignore
        }
    }

    private fun find(uid: String, accountUuid: String, entries: List<AutoCalendarEntry>): AutoCalendarEntry? = entries
        .filter {
            it.candidate.category == AutoCalendarCategory.Meetings &&
                it.candidate.accountUuid == accountUuid &&
                it.candidate.meeting?.uid == uid
        }
        .maxByOrNull { it.candidate.meeting?.sequence ?: 0 }
}
