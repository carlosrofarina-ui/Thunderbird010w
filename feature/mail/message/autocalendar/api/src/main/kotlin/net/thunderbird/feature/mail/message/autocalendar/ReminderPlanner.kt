package net.thunderbird.feature.mail.message.autocalendar

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Turns "one day before and on the day, at 9:00" into the minutes the calendar provider wants.
 *
 * An all-day event starts at midnight UTC of its date, whatever the time zone of the phone. A reminder at 9:00 local
 * time therefore is a different number of minutes in every zone (and across daylight saving), so the real instants are
 * computed and only then compared with the start of the event.
 */
object ReminderPlanner {

    /**
     * @param reminderMinutes Minutes before the anchor, the due date at [reminderHour] local time.
     * @return Minutes before the start of the all-day event, largest first, without duplicates. Reminders that
     * already passed at [now] are dropped. Values are negative for reminders after the start of the event.
     */
    fun plan(
        dueDate: LocalDate,
        now: Instant,
        zone: ZoneId,
        reminderMinutes: List<Int>,
        reminderHour: Int = AutoCalendarSettings.DEFAULT_REMINDER_HOUR,
    ): List<Int> {
        val eventStart = dueDate.atStartOfDay(ZoneOffset.UTC).toInstant()
        val anchor = dueDate.atTime(reminderHour, 0)
        return reminderMinutes
            // Subtracting on the local clock keeps "9:00 the day before" at 9:00 across a daylight saving change.
            .map { anchor.minusMinutes(it.toLong()).atZone(zone).toInstant() }
            .filter { it.isAfter(now) }
            .map { Duration.between(it, eventStart).toMinutes().toInt() }
            .distinct()
            .sortedDescending()
    }
}
