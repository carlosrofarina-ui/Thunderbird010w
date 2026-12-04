package net.thunderbird.feature.ai.report

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Pure calculation of when the next weekly report notification is due. */
object WeeklyReportSchedule {
    /**
     * Milliseconds from [now] to the next [dayOfWeek] (1 = Monday … 7 = Sunday) at [hour]:[minute] in [zoneId].
     * The same moment today counts as already passed, so the result is always greater than zero.
     */
    fun nextDelayMillis(now: Instant, zoneId: ZoneId, dayOfWeek: Int, hour: Int, minute: Int): Long {
        val zonedNow = now.atZone(zoneId)
        val day = java.time.DayOfWeek.of(dayOfWeek)
        val date = zonedNow.toLocalDate().with(TemporalAdjusters.nextOrSame(day))
        var next = date.atTime(hour, minute).atZone(zoneId)
        if (!next.isAfter(zonedNow)) {
            next = date.plusWeeks(1).atTime(hour, minute).atZone(zoneId)
        }
        return Duration.between(now, next.toInstant()).toMillis()
    }
}
