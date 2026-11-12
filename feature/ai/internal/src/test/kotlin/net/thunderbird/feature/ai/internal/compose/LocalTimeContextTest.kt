package net.thunderbird.feature.ai.internal.compose

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import java.time.LocalDateTime
import org.junit.Test

class LocalTimeContextTest {

    @Test
    fun `should be morning from 5 to 11`() {
        assertThat(PartOfDay.of(5)).isEqualTo(PartOfDay.Morning)
        assertThat(PartOfDay.of(11)).isEqualTo(PartOfDay.Morning)
    }

    @Test
    fun `should be afternoon from 12 to 17`() {
        assertThat(PartOfDay.of(12)).isEqualTo(PartOfDay.Afternoon)
        assertThat(PartOfDay.of(17)).isEqualTo(PartOfDay.Afternoon)
    }

    @Test
    fun `should be evening from 18 to 4`() {
        assertThat(PartOfDay.of(18)).isEqualTo(PartOfDay.Evening)
        assertThat(PartOfDay.of(23)).isEqualTo(PartOfDay.Evening)
        assertThat(PartOfDay.of(0)).isEqualTo(PartOfDay.Evening)
        assertThat(PartOfDay.of(4)).isEqualTo(PartOfDay.Evening)
    }

    @Test
    fun `description should contain weekday, date, time and greetings`() {
        val testSubject = describeLocalTime(LocalDateTime.of(2026, 11, 13, 8, 30))

        assertThat(testSubject).contains("Friday, 2026-11-13 08:30")
        assertThat(testSubject).contains("\"Bom dia\"")
        assertThat(testSubject).contains("\"Good morning\"")
    }
}
