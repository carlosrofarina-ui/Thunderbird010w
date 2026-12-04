package net.thunderbird.feature.focus

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Optional weekly schedule, e.g. weekdays 9h-12h. A block belongs to the day it starts on, so an overnight block
 * (start after end) runs into the next morning.
 */
data class FocusSchedule(
    val enabled: Boolean,
    val days: Set<DayOfWeek>,
    val start: LocalTime,
    val end: LocalTime,
) {
    fun isWithin(nowMillis: Long, zone: ZoneId): Boolean = currentBlockEndMillis(nowMillis, zone) != null

    /** The end of the block that contains [nowMillis], or null when none does. */
    fun currentBlockEndMillis(nowMillis: Long, zone: ZoneId): Long? {
        if (!enabled || days.isEmpty() || start == end) return null
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        // Today's block, or yesterday's overnight block still running.
        return listOf(today, today.minusDays(1)).firstNotNullOfOrNull { day -> blockEnd(day, nowMillis, zone) }
    }

    private fun blockEnd(day: LocalDate, nowMillis: Long, zone: ZoneId): Long? {
        if (day.dayOfWeek !in days) return null
        val startMillis = day.atTime(start).atZone(zone).toInstant().toEpochMilli()
        val endDay = if (end.isAfter(start)) day else day.plusDays(1)
        val endMillis = endDay.atTime(end).atZone(zone).toInstant().toEpochMilli()
        return endMillis.takeIf { nowMillis in startMillis until endMillis }
    }

    companion object {
        val Default = FocusSchedule(
            enabled = false,
            days = setOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
            ),
            start = LocalTime.of(9, 0),
            end = LocalTime.of(12, 0),
        )
    }
}
