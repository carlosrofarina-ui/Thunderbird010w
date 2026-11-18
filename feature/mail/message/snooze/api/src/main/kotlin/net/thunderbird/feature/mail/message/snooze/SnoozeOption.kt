package net.thunderbird.feature.mail.message.snooze

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * The preset times offered when snoozing a message.
 */
enum class SnoozeOption {
    LaterToday,
    Tomorrow,
    Weekend,
    NextWeek,
    ;

    /**
     * @return when the message comes back, or `null` when the option makes no sense at [now] (e.g. "later today"
     * in the evening).
     */
    fun resolve(now: LocalDateTime): LocalDateTime? = when (this) {
        LaterToday -> {
            val later = now.plusHours(LATER_TODAY_HOURS).truncatedTo(ChronoUnit.MINUTES)
            later.takeIf { now.hour < LATER_TODAY_LAST_HOUR && it.toLocalDate() == now.toLocalDate() }
        }

        Tomorrow -> now.toLocalDate().plusDays(1).atTime(MORNING)

        Weekend -> now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.SATURDAY)).atTime(MORNING)

        NextWeek -> now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atTime(MORNING)
    }

    private companion object {
        const val LATER_TODAY_HOURS = 3L
        const val LATER_TODAY_LAST_HOUR = 18
        val MORNING: LocalTime = LocalTime.of(9, 0)
    }
}
