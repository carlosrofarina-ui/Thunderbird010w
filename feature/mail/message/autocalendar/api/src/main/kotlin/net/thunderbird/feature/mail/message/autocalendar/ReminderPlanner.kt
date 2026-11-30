package net.thunderbird.feature.mail.message.autocalendar

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Validates and filters the reminders of a timed event.
 *
 * The event starts at [AutoCalendarSettings.reminderHour] local time on the due date, so a reminder is simply "N
 * minutes before the start" for the calendar provider, always positive. The real instants are still computed on the
 * local clock, so "one day before at 9:00" stays at 9:00 across a daylight saving change.
 */
object ReminderPlanner {
    const val MAX_MINUTES = 40_320

    /**
     * @param reminderMinutes Minutes before the start of the event (the due date at [reminderHour], local time).
     * @return Minutes before the start, largest first, without duplicates, between 0 and [MAX_MINUTES]. Reminders
     * that already passed at [now] are dropped.
     */
    fun plan(
        dueDate: LocalDate,
        now: Instant,
        zone: ZoneId,
        reminderMinutes: List<Int>,
        reminderHour: Int = AutoCalendarSettings.DEFAULT_REMINDER_HOUR,
        startMinute: Int = 0,
    ): List<Int> {
        val start = dueDate.atTime(reminderHour, startMinute)
        val startInstant = start.atZone(zone).toInstant()
        return reminderMinutes
            .filter { it in 0..MAX_MINUTES }
            .map { start.minusMinutes(it.toLong()).atZone(zone).toInstant() }
            .filter { it.isAfter(now) }
            .map { Duration.between(it, startInstant).toMinutes().toInt() }
            .distinct()
            .sortedDescending()
    }
}
