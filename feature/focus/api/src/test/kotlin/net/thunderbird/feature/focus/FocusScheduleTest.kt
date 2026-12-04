package net.thunderbird.feature.focus

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test

class FocusScheduleTest {

    private val zone = ZoneId.of("America/Sao_Paulo")
    private val weekdays = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    )
    private val workHours = FocusSchedule(true, weekdays, LocalTime.of(9, 0), LocalTime.of(12, 0))

    // 2026-12-04 is a Friday, 2026-12-05 a Saturday.
    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun `should be inside on a weekday within the hours and outside at the end`() {
        assertThat(workHours.isWithin(at(4, 9), zone)).isTrue()
        assertThat(workHours.isWithin(at(4, 11, 59), zone)).isTrue()
        assertThat(workHours.isWithin(at(4, 12), zone)).isFalse()
        assertThat(workHours.isWithin(at(4, 8, 59), zone)).isFalse()
    }

    @Test
    fun `should be outside on a weekend`() {
        assertThat(workHours.isWithin(at(5, 10), zone)).isFalse()
    }

    @Test
    fun `should never be inside when disabled or without days`() {
        assertThat(workHours.copy(enabled = false).isWithin(at(4, 10), zone)).isFalse()
        assertThat(workHours.copy(days = emptySet()).isWithin(at(4, 10), zone)).isFalse()
    }

    @Test
    fun `should report the end of the current block`() {
        assertThat(workHours.currentBlockEndMillis(at(4, 10), zone)).isEqualTo(at(4, 12))
        assertThat(workHours.currentBlockEndMillis(at(4, 13), zone)).isNull()
    }

    @Test
    fun `a block that crosses midnight should belong to the day it started`() {
        val night = FocusSchedule(true, setOf(DayOfWeek.FRIDAY), LocalTime.of(22, 0), LocalTime.of(6, 0))

        assertThat(night.isWithin(at(4, 23), zone)).isTrue()
        // Saturday 02:00 is still the Friday block.
        assertThat(night.isWithin(at(5, 2), zone)).isTrue()
        assertThat(night.isWithin(at(5, 7), zone)).isFalse()
        assertThat(night.currentBlockEndMillis(at(4, 23), zone)).isEqualTo(at(5, 6))
    }
}
