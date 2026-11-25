package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate

/**
 * A 30-minute event on [dueDate] at [startHour] local time in the time zone [zoneId]. It is a timed event (not all
 * day), so reminders are plain positive minutes before the start.
 *
 * @param reminderMinutes Minutes before the start, as the calendar provider wants them. See [ReminderPlanner].
 */
data class AutoCalendarEvent(
    val title: String,
    val dueDate: LocalDate,
    val startHour: Int,
    val zoneId: String,
    val description: String,
    val reminderMinutes: List<Int>,
) {
    companion object {
        const val DURATION_MINUTES = 30L
    }
}
