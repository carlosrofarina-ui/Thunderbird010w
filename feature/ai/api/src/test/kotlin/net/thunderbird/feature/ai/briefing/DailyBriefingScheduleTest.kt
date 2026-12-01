package net.thunderbird.feature.ai.briefing

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test

class DailyBriefingScheduleTest {

    private val zone = ZoneId.of("America/Sao_Paulo")

    @Test
    fun `should schedule later today when the time has not come yet`() {
        val now = instantAt(2026, 7, 1, 6, 0)

        val delay = DailyBriefingSchedule.nextDelayMillis(now, zone, hour = 7, minute = 30)

        assertThat(delay).isEqualTo(minutes(90))
    }

    @Test
    fun `should schedule tomorrow when the time has already passed`() {
        val now = instantAt(2026, 7, 1, 8, 0)

        val delay = DailyBriefingSchedule.nextDelayMillis(now, zone, hour = 7, minute = 30)

        assertThat(delay).isEqualTo(minutes(23 * 60 + 30))
    }

    @Test
    fun `should schedule tomorrow when the time is now`() {
        val now = instantAt(2026, 7, 1, 7, 30)

        val delay = DailyBriefingSchedule.nextDelayMillis(now, zone, hour = 7, minute = 30)

        assertThat(delay).isEqualTo(minutes(24 * 60))
    }

    @Test
    fun `should cross midnight`() {
        val now = instantAt(2026, 7, 1, 23, 50)

        val delay = DailyBriefingSchedule.nextDelayMillis(now, zone, hour = 7, minute = 30)

        assertThat(delay).isEqualTo(minutes(7 * 60 + 40))
    }

    private fun instantAt(year: Int, month: Int, day: Int, hour: Int, minute: Int): Instant {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant()
    }

    private fun minutes(value: Int): Long = value * 60_000L
}
