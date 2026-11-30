package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate

/**
 * A timed event (not all day) on [dueDate] at [startHour]:[startMinute] local time in the time zone [zoneId], lasting
 * [durationMinutes] (30 for a bill, the length of the meeting for a meeting). Reminders are plain positive minutes
 * before the start.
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
    val startMinute: Int = 0,
    val durationMinutes: Long = DURATION_MINUTES,
    val location: String? = null,
    /** Meetings take the time of the person; bills do not. */
    val showAsBusy: Boolean = false,
) {
    companion object {
        const val DURATION_MINUTES = 30L
    }
}
