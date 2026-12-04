package net.thunderbird.feature.focus

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlin.test.Test

class FocusDurationTest {

    private val zone = ZoneId.of("America/Sao_Paulo")

    private fun at(hour: Int, minute: Int = 0): Long =
        ZonedDateTime.of(2026, 12, 4, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun `should end 30 minutes, 1 hour and 2 hours after now`() {
        val now = at(10)

        assertThat(FocusDuration.Min30.endsAtMillis(now, zone)).isEqualTo(now + TimeUnit.MINUTES.toMillis(30))
        assertThat(FocusDuration.Hour1.endsAtMillis(now, zone)).isEqualTo(now + TimeUnit.HOURS.toMillis(1))
        assertThat(FocusDuration.Hour2.endsAtMillis(now, zone)).isEqualTo(now + TimeUnit.HOURS.toMillis(2))
    }

    @Test
    fun `should have no end when it lasts until turned off`() {
        assertThat(FocusDuration.UntilOff.endsAtMillis(at(10), zone)).isNull()
    }

    @Test
    fun `until tomorrow 8h at 7h59 should end at 8h of the next day`() {
        val expected = ZonedDateTime.of(2026, 12, 5, 8, 0, 0, 0, zone).toInstant().toEpochMilli()

        assertThat(FocusDuration.UntilTomorrow8.endsAtMillis(at(7, 59), zone)).isEqualTo(expected)
    }

    @Test
    fun `until tomorrow 8h at exactly 8h and after should end at 8h of the next day`() {
        val expected = ZonedDateTime.of(2026, 12, 5, 8, 0, 0, 0, zone).toInstant().toEpochMilli()

        assertThat(FocusDuration.UntilTomorrow8.endsAtMillis(at(8), zone)).isEqualTo(expected)
        assertThat(FocusDuration.UntilTomorrow8.endsAtMillis(at(8, 1), zone)).isEqualTo(expected)
    }
}
