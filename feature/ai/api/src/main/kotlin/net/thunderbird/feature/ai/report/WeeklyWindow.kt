package net.thunderbird.feature.ai.report

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** A week as a half-open interval `[startMillis, endMillis)` in epoch milliseconds. */
data class WeeklyWindow(val startMillis: Long, val endMillis: Long) {
    fun contains(millis: Long): Boolean = millis in startMillis until endMillis
}

/** Weeks run from Monday 00:00 to the next Monday 00:00 in the device time zone, counted in local days. */
object WeeklyWindows {
    fun current(nowMillis: Long, zoneId: ZoneId): WeeklyWindow {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return WeeklyWindow(
            startMillis = monday.atStartOfDay(zoneId).toInstant().toEpochMilli(),
            endMillis = monday.plusDays(DAYS_IN_WEEK).atStartOfDay(zoneId).toInstant().toEpochMilli(),
        )
    }

    fun previous(window: WeeklyWindow, zoneId: ZoneId): WeeklyWindow {
        val start = Instant.ofEpochMilli(window.startMillis).atZone(zoneId).toLocalDate()
        return WeeklyWindow(
            startMillis = start.minusDays(DAYS_IN_WEEK).atStartOfDay(zoneId).toInstant().toEpochMilli(),
            endMillis = window.startMillis,
        )
    }

    const val DAYS_IN_WEEK = 7L
}
