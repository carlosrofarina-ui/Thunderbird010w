package net.thunderbird.feature.ai.report

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Test

class WeeklyWindowTest {
    private val saoPaulo = ZoneId.of("America/Sao_Paulo")
    private val newYork = ZoneId.of("America/New_York")

    private fun millis(zone: ZoneId, y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `week starts on monday at midnight local time`() {
        // 2026-12-04 is a Friday.
        val window = WeeklyWindows.current(millis(saoPaulo, 2026, 12, 4, 15), saoPaulo)

        assertThat(window.startMillis).isEqualTo(millis(saoPaulo, 2026, 11, 30))
        assertThat(window.endMillis).isEqualTo(millis(saoPaulo, 2026, 12, 7))
    }

    @Test
    fun `sunday night still belongs to the same week`() {
        val window = WeeklyWindows.current(millis(saoPaulo, 2026, 12, 6, 23, 59), saoPaulo)

        assertThat(window.startMillis).isEqualTo(millis(saoPaulo, 2026, 11, 30))
    }

    @Test
    fun `monday midnight starts a new week`() {
        val window = WeeklyWindows.current(millis(saoPaulo, 2026, 12, 7), saoPaulo)

        assertThat(window.startMillis).isEqualTo(millis(saoPaulo, 2026, 12, 7))
    }

    @Test
    fun `the week of the daylight saving change is 7 local days, not 168 hours`() {
        // US clocks went back on 2026-11-01 (a Sunday).
        val window = WeeklyWindows.current(millis(newYork, 2026, 10, 28, 12), newYork)

        assertThat(window.startMillis).isEqualTo(millis(newYork, 2026, 10, 26))
        assertThat(window.endMillis).isEqualTo(millis(newYork, 2026, 11, 2))
    }

    @Test
    fun `previous window ends where the current one starts`() {
        val current = WeeklyWindows.current(millis(saoPaulo, 2026, 12, 4), saoPaulo)
        val previous = WeeklyWindows.previous(current, saoPaulo)

        assertThat(previous.endMillis).isEqualTo(current.startMillis)
        assertThat(previous.startMillis).isEqualTo(millis(saoPaulo, 2026, 11, 23))
    }
}
