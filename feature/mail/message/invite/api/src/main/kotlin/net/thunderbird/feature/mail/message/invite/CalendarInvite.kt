package net.thunderbird.feature.mail.message.invite

import java.time.LocalDateTime

/** A meeting invitation read from an iCalendar (`.ics`) part, with times in the device's local time zone. */
data class CalendarInvite(
    val summary: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val isAllDay: Boolean,
    val location: String?,
    val description: String?,
    val organizer: String?,
)
