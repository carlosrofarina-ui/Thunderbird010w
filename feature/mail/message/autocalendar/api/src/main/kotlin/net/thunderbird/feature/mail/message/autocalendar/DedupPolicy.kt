package net.thunderbird.feature.mail.message.autocalendar

sealed interface DedupDecision {
    /** Nothing exists yet: create the event (or the suggestion). */
    data object Create : DedupDecision

    /** The event exists but the details changed: update [eventId] instead of adding another. */
    data class Update(val eventId: Long) : DedupDecision

    data class Skip(val reason: SkipReason) : DedupDecision
}

enum class SkipReason {
    /** This message is already in the calendar with the same details. */
    AlreadyAdded,

    /** This message is already a pending suggestion with the same details. */
    AlreadySuggested,

    /** The user ignored or undid this one before. */
    UserDeclined,

    /** Another message already covers the same bill. */
    DuplicateOfOtherMessage,
}

object DedupPolicy {
    private val DECLINED = setOf(
        AutoCalendarEntryStatus.Ignored,
        AutoCalendarEntryStatus.Undone,
        AutoCalendarEntryStatus.Cancelled,
    )
    private val ACTIVE = setOf(AutoCalendarEntryStatus.Added, AutoCalendarEntryStatus.Suggested)

    /**
     * @param existing The entry of this very message, if any.
     * @param allEntries Every stored entry, used to recognize the same bill in another message.
     */
    fun decide(
        candidate: AutoCalendarCandidate,
        existing: AutoCalendarEntry?,
        allEntries: List<AutoCalendarEntry>,
    ): DedupDecision = if (existing != null) {
        decideForSameMessage(candidate, existing, allEntries)
    } else {
        decideForNewMessage(candidate, allEntries)
    }

    private fun decideForSameMessage(
        candidate: AutoCalendarCandidate,
        existing: AutoCalendarEntry,
        allEntries: List<AutoCalendarEntry>,
    ): DedupDecision {
        val unchanged = existing.candidate.fingerprint == candidate.fingerprint
        val eventId = existing.eventId
        return when (existing.status) {
            AutoCalendarEntryStatus.Ignored,
            AutoCalendarEntryStatus.Undone,
            AutoCalendarEntryStatus.Cancelled,
            -> DedupDecision.Skip(SkipReason.UserDeclined)

            AutoCalendarEntryStatus.Added -> when {
                eventId == null -> DedupDecision.Create
                unchanged -> DedupDecision.Skip(SkipReason.AlreadyAdded)
                else -> DedupDecision.Update(eventId)
            }

            AutoCalendarEntryStatus.Suggested ->
                if (unchanged) DedupDecision.Skip(SkipReason.AlreadySuggested) else DedupDecision.Create

            // A failed attempt says nothing about the bill: judge it like a new message.
            AutoCalendarEntryStatus.Failed -> decideForNewMessage(candidate, allEntries)
        }
    }

    private fun decideForNewMessage(
        candidate: AutoCalendarCandidate,
        allEntries: List<AutoCalendarEntry>,
    ): DedupDecision {
        if (!candidate.hasIdentity) return DedupDecision.Create
        val statuses = allEntries
            .filter { it.candidate.fingerprint == candidate.fingerprint && !it.isSameMessage(candidate) }
            .map { it.status }
        return when {
            statuses.any { it in DECLINED } -> DedupDecision.Skip(SkipReason.UserDeclined)
            statuses.any { it in ACTIVE } -> DedupDecision.Skip(SkipReason.DuplicateOfOtherMessage)
            else -> DedupDecision.Create
        }
    }

    private fun AutoCalendarEntry.isSameMessage(candidate: AutoCalendarCandidate) =
        this.candidate.accountUuid == candidate.accountUuid && this.candidate.messageId == candidate.messageId
}
