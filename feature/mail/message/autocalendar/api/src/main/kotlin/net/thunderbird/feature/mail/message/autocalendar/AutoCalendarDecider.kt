package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate
import java.time.LocalDateTime

/** What to do with a bill the AI found. */
sealed interface AutoCalendarOutcome {
    /** Write the event to the calendar now (mode Auto with enough confidence). */
    data object AddNow : AutoCalendarOutcome

    /** The event exists already: update it with the new details. */
    data class UpdateExisting(val eventId: Long) : AutoCalendarOutcome

    /** Keep it as a suggestion. [notify] is `false` in mode "only suggest". */
    data class Suggest(val notify: Boolean) : AutoCalendarOutcome

    data class Discard(val reason: DiscardReason) : AutoCalendarOutcome
}

enum class DiscardReason {
    CategoryOff,
    Expired,
    Duplicate,
}

/**
 * Decides, from the mode, the confidence and the [DedupPolicy], whether a bill is added, suggested or dropped.
 */
object AutoCalendarDecider {
    /** Below this confidence mode Auto behaves like mode Ask. */
    const val AUTO_MIN_CONFIDENCE = 0.85

    fun decide(
        settings: AutoCalendarSettings,
        candidate: AutoCalendarCandidate,
        confidence: Double,
        dedup: DedupDecision,
        today: LocalDate,
        now: LocalDateTime = today.atStartOfDay(),
    ): AutoCalendarOutcome = when {
        candidate.category !in settings.categories -> AutoCalendarOutcome.Discard(DiscardReason.CategoryOff)

        candidate.dueDate.isBefore(today) -> AutoCalendarOutcome.Discard(DiscardReason.Expired)

        // A meeting that already started today is over.
        candidate.meeting != null && candidate.dueDate.atTime(candidate.meeting.startTime).isBefore(now) ->
            AutoCalendarOutcome.Discard(DiscardReason.Expired)

        dedup is DedupDecision.Skip -> AutoCalendarOutcome.Discard(DiscardReason.Duplicate)

        dedup is DedupDecision.Update -> AutoCalendarOutcome.UpdateExisting(dedup.eventId)

        settings.mode == AutoCalendarMode.SuggestOnly -> AutoCalendarOutcome.Suggest(notify = false)

        settings.mode == AutoCalendarMode.Auto && confidence >= AUTO_MIN_CONFIDENCE && settings.calendarId != null ->
            AutoCalendarOutcome.AddNow

        else -> AutoCalendarOutcome.Suggest(notify = true)
    }
}
