package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate

/**
 * An all-day event on [dueDate].
 *
 * @param reminderMinutes Minutes before the start of the all-day event, as the calendar provider wants them. Negative
 * values mean after the start (for example, 9:00 of the same day). See [ReminderPlanner].
 */
data class AutoCalendarEvent(
    val title: String,
    val dueDate: LocalDate,
    val description: String,
    val reminderMinutes: List<Int>,
)
