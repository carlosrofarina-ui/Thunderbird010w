package net.thunderbird.feature.ai.internal.search

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import kotlin.test.Test

class AiSearchDateParserTest {

    private val today = LocalDate.of(2026, 12, 1)

    @Test
    fun `should read today and yesterday`() {
        assertThat(AiSearchDateParser.parseRange("hoje", today))
            .isEqualTo(LocalDate.of(2026, 12, 1)..LocalDate.of(2026, 12, 1))
        assertThat(AiSearchDateParser.parseRange("ontem", today))
            .isEqualTo(LocalDate.of(2026, 11, 30)..LocalDate.of(2026, 11, 30))
        assertThat(AiSearchDateParser.parseRange("today", today))
            .isEqualTo(LocalDate.of(2026, 12, 1)..LocalDate.of(2026, 12, 1))
    }

    @Test
    fun `should read this month and last month`() {
        assertThat(AiSearchDateParser.parseRange("este mês", today))
            .isEqualTo(LocalDate.of(2026, 12, 1)..LocalDate.of(2026, 12, 31))
        assertThat(AiSearchDateParser.parseRange("mês passado", today))
            .isEqualTo(LocalDate.of(2026, 11, 1)..LocalDate.of(2026, 11, 30))
        assertThat(AiSearchDateParser.parseRange("last month", today))
            .isEqualTo(LocalDate.of(2026, 11, 1)..LocalDate.of(2026, 11, 30))
    }

    @Test
    fun `should read this week and last week`() {
        assertThat(AiSearchDateParser.parseRange("esta semana", today))
            .isEqualTo(LocalDate.of(2026, 11, 30)..LocalDate.of(2026, 12, 6))
        assertThat(AiSearchDateParser.parseRange("semana passada", today))
            .isEqualTo(LocalDate.of(2026, 11, 23)..LocalDate.of(2026, 11, 29))
    }

    @Test
    fun `should use the most recent October when the month is named alone`() {
        assertThat(AiSearchDateParser.parseRange("outubro", today))
            .isEqualTo(LocalDate.of(2026, 10, 1)..LocalDate.of(2026, 10, 31))
    }

    @Test
    fun `should use the year written with the month`() {
        assertThat(AiSearchDateParser.parseRange("outubro de 2025", today))
            .isEqualTo(LocalDate.of(2025, 10, 1)..LocalDate.of(2025, 10, 31))
        assertThat(AiSearchDateParser.parseRange("October 2026", today))
            .isEqualTo(LocalDate.of(2026, 10, 1)..LocalDate.of(2026, 10, 31))
    }

    @Test
    fun `should read an absolute month or day`() {
        assertThat(AiSearchDateParser.parseRange("2026-03", today))
            .isEqualTo(LocalDate.of(2026, 3, 1)..LocalDate.of(2026, 3, 31))
        assertThat(AiSearchDateParser.parseRange("2026-03-15", today))
            .isEqualTo(LocalDate.of(2026, 3, 15)..LocalDate.of(2026, 3, 15))
    }

    @Test
    fun `should read the last days`() {
        assertThat(AiSearchDateParser.parseRange("últimos 30 dias", today))
            .isEqualTo(LocalDate.of(2026, 11, 2)..LocalDate.of(2026, 12, 1))
    }

    @Test
    fun `should return null when no date is written`() {
        assertThat(AiSearchDateParser.parseRange("fornecedor com PDF", today)).isNull()
        assertThat(AiSearchDateParser.parseStart("", today)).isNull()
    }
}
