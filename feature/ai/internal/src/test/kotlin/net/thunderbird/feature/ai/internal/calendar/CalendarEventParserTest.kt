package net.thunderbird.feature.ai.internal.calendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test

class CalendarEventParserTest {

    private val zone = ZoneId.of("America/Sao_Paulo")

    @Test
    fun `should read a timed event`() {
        val event = CalendarEventParser.parse(
            """
                {"found": true, "title": "Retirada das escoras", "start": "2026-11-17T09:00",
                "end": "2026-11-17T11:30", "location": "Obra Jardins"}
            """.trimIndent(),
            zone,
        )

        assertThat(event).isNotNull()
        assertThat(event!!.title).isEqualTo("Retirada das escoras")
        assertThat(event.start).isEqualTo(LocalDateTime.of(2026, 11, 17, 9, 0))
        assertThat(event.end).isEqualTo(LocalDateTime.of(2026, 11, 17, 11, 30))
        assertThat(event.isAllDay).isFalse()
        assertThat(event.location).isEqualTo("Obra Jardins")
    }

    @Test
    fun `should default to one hour when the end is missing`() {
        val event = CalendarEventParser.parse(
            """{"found": true, "title": "Reunião", "start": "2026-11-17T14:00", "end": null}""",
            zone,
        )

        assertThat(event!!.end).isEqualTo(LocalDateTime.of(2026, 11, 17, 15, 0))
    }

    @Test
    fun `should make a date without time an all-day event`() {
        val event = CalendarEventParser.parse("""{"found": true, "title": "Entrega", "start": "2026-11-19"}""", zone)

        assertThat(event!!.isAllDay).isTrue()
        assertThat(event.start).isEqualTo(LocalDateTime.of(2026, 11, 19, 0, 0))
        assertThat(event.end).isEqualTo(LocalDateTime.of(2026, 11, 20, 0, 0))
    }

    @Test
    fun `should read JSON wrapped in a code block`() {
        val event = CalendarEventParser.parse(
            "Aqui está:\n```json\n{\"found\": true, \"title\": \"Visita\", \"start\": \"2026-12-01T10:00\"}\n```",
            zone,
        )

        assertThat(event!!.title).isEqualTo("Visita")
    }

    @Test
    fun `should convert a time with offset to local time`() {
        val event = CalendarEventParser.parse(
            """{"found": true, "title": "Call", "start": "2026-11-17T12:00:00Z"}""",
            zone,
        )

        assertThat(event!!.start).isEqualTo(LocalDateTime.of(2026, 11, 17, 9, 0))
    }

    @Test
    fun `should return null when nothing was found`() {
        assertThat(CalendarEventParser.parse("""{"found": false}""", zone)).isNull()
    }

    @Test
    fun `should return null for answers it cannot understand`() {
        assertThat(CalendarEventParser.parse("no event here", zone)).isNull()
        assertThat(CalendarEventParser.parse("""{"found": true, "title": "X", "start": "someday"}""", zone)).isNull()
        assertThat(CalendarEventParser.parse("""{"found": true, "start": "2026-11-17T09:00"}""", zone)).isNull()
    }
}
