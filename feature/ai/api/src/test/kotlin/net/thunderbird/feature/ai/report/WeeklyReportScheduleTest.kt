package net.thunderbird.feature.ai.report

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Test

class WeeklyReportScheduleTest {
    private val zone = ZoneId.of("America/Sao_Paulo")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant()

    @Test
    fun `friday waits until the next monday at the chosen time`() {
        val delay = WeeklyReportSchedule.nextDelayMillis(at(2026, 12, 4, 10), zone, dayOfWeek = 1, hour = 8, minute = 0)

        assertThat(delay).isEqualTo(Duration.between(at(2026, 12, 4, 10), at(2026, 12, 7, 8)).toMillis())
    }

    @Test
    fun `monday before the time is today`() {
        val delay = WeeklyReportSchedule.nextDelayMillis(at(2026, 12, 7, 6), zone, 1, 8, 0)

        assertThat(delay).isEqualTo(Duration.ofHours(2).toMillis())
    }

    @Test
    fun `monday at the exact time already passed waits a week`() {
        val delay = WeeklyReportSchedule.nextDelayMillis(at(2026, 12, 7, 8), zone, 1, 8, 0)

        assertThat(delay).isEqualTo(Duration.between(at(2026, 12, 7, 8), at(2026, 12, 14, 8)).toMillis())
    }

    @Test
    fun `sunday as the chosen day`() {
        val delay = WeeklyReportSchedule.nextDelayMillis(at(2026, 12, 7, 9), zone, 7, 20, 30)

        assertThat(delay).isEqualTo(Duration.between(at(2026, 12, 7, 9), at(2026, 12, 13, 20, 30)).toMillis())
    }

    @Test
    fun `counts local days across a daylight saving change`() {
        val newYork = ZoneId.of("America/New_York")
        val now = LocalDateTime.of(2026, 10, 30, 12, 0).atZone(newYork).toInstant()

        val delay = WeeklyReportSchedule.nextDelayMillis(now, newYork, 1, 8, 0)

        val expected = LocalDateTime.of(2026, 11, 2, 8, 0).atZone(newYork).toInstant()
        assertThat(delay).isEqualTo(Duration.between(now, expected).toMillis())
    }

    @Test
    fun `settings are valid only inside the allowed ranges`() {
        assertThat(WeeklyReportSettings().isValid).isTrue()
        assertThat(WeeklyReportSettings(dayOfWeek = 8).isValid).isEqualTo(false)
        assertThat(WeeklyReportSettings(hour = 24).isValid).isEqualTo(false)
        assertThat(WeeklyReportSettings().dayOfWeek).isEqualTo(1)
        assertThat(WeeklyReportSettings().hour).isEqualTo(8)
    }
}
