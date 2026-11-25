package net.thunderbird.feature.mail.message.autocalendar

sealed interface CalendarWriteResult<out T> {
    data class Success<T>(val value: T) : CalendarWriteResult<T>

    /** READ_CALENDAR or WRITE_CALENDAR is missing. */
    data object PermissionDenied : CalendarWriteResult<Nothing>

    /** The calendar or the event does not exist anymore (deleted by the user, account removed). */
    data object NotFound : CalendarWriteResult<Nothing>

    data class Failed(val reason: String) : CalendarWriteResult<Nothing>
}

/**
 * Writes events straight into the calendar database of the device (CalendarContract), so they sync with the Google
 * account. Calls block on the provider, so implementations run them off the main thread.
 */
interface CalendarWriter {
    suspend fun listWritableCalendars(): CalendarWriteResult<List<WritableCalendar>>

    /** Returns the id of the new event. */
    suspend fun insertEvent(calendarId: Long, event: AutoCalendarEvent): CalendarWriteResult<Long>

    /** Replaces title, date, description and reminders of an event this app created. */
    suspend fun updateEvent(eventId: Long, event: AutoCalendarEvent): CalendarWriteResult<Unit>

    suspend fun deleteEvent(eventId: Long): CalendarWriteResult<Unit>
}
