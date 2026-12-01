package net.thunderbird.feature.ai.briefing

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Pure calculation of when the next daily briefing is due. */
object DailyBriefingSchedule {
    /**
     * Milliseconds from [now] to the next occurrence of [hour]:[minute] in [zoneId]. The same time today counts as
     * already passed, so the result is always greater than zero and at most 24 hours plus one daylight-saving change.
     */
    fun nextDelayMillis(now: Instant, zoneId: ZoneId, hour: Int, minute: Int): Long {
        val zonedNow = now.atZone(zoneId)
        var next = zonedNow.toLocalDate().atTime(hour, minute).atZone(zoneId)
        if (!next.isAfter(zonedNow)) {
            next = next.plusDays(1)
        }
        return Duration.between(now, next.toInstant()).toMillis()
    }
}
