package net.thunderbird.feature.mail.message.invite

import java.time.LocalDateTime

/**
 * A meeting invitation read from an iCalendar (`.ics`) part, with times in the device's local time zone.
 *
 * @param uid The `UID` of the event, the same in the invitation and in its later updates and cancellation.
 * @param sequence The `SEQUENCE` of the event; a higher value is a newer version of the same event.
 * @param isCancelled `METHOD:CANCEL` or `STATUS:CANCELLED`.
 */
data class CalendarInvite(
    val summary: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val isAllDay: Boolean,
    val location: String?,
    val description: String?,
    val organizer: String?,
    val uid: String? = null,
    val sequence: Int = 0,
    val isCancelled: Boolean = false,
)
