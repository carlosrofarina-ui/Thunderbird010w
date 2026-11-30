package net.thunderbird.feature.mail.message.invite

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test

class IcsParserTest {

    private val saoPaulo = ZoneId.of("America/Sao_Paulo")

    @Test
    fun `should read an Outlook invitation with a Windows time zone`() {
        val ics = """
            BEGIN:VCALENDAR
            METHOD:REQUEST
            BEGIN:VTIMEZONE
            TZID:E. South America Standard Time
            BEGIN:STANDARD
            DTSTART:16010101T000000
            END:STANDARD
            END:VTIMEZONE
            BEGIN:VEVENT
            ORGANIZER;CN=Nara Faloci:mailto:nara@example.com
            SUMMARY;LANGUAGE=pt-BR:Aprovação - Modelo Portinhola
            DTSTART;TZID=E. South America Standard Time:20261120T140000
            DTEND;TZID=E. South America Standard Time:20261120T150000
            LOCATION;LANGUAGE=pt-BR:Sala 2\, Obra Jardins
            BEGIN:VALARM
            TRIGGER:-PT15M
            END:VALARM
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val invite = IcsParser.parse(ics, saoPaulo)

        assertThat(invite).isNotNull()
        assertThat(invite!!.summary).isEqualTo("Aprovação - Modelo Portinhola")
        assertThat(invite.start).isEqualTo(LocalDateTime.of(2026, 11, 20, 14, 0))
        assertThat(invite.end).isEqualTo(LocalDateTime.of(2026, 11, 20, 15, 0))
        assertThat(invite.location).isEqualTo("Sala 2, Obra Jardins")
        assertThat(invite.organizer).isEqualTo("Nara Faloci")
        assertThat(invite.isAllDay).isFalse()
    }

    @Test
    fun `should convert UTC times to the device zone`() {
        val ics = "BEGIN:VEVENT\r\nSUMMARY:Call\r\nDTSTART:20261117T120000Z\r\nDTEND:20261117T130000Z\r\nEND:VEVENT\r\n"

        val invite = IcsParser.parse(ics, saoPaulo)!!

        assertThat(invite.start).isEqualTo(LocalDateTime.of(2026, 11, 17, 9, 0))
        assertThat(invite.end).isEqualTo(LocalDateTime.of(2026, 11, 17, 10, 0))
    }

    @Test
    fun `should convert IANA time zones to the device zone`() {
        val ics = "BEGIN:VEVENT\nSUMMARY:Call\nDTSTART;TZID=Europe/London:20261117T120000\nEND:VEVENT"

        val invite = IcsParser.parse(ics, saoPaulo)!!

        assertThat(invite.start).isEqualTo(LocalDateTime.of(2026, 11, 17, 9, 0))
        assertThat(invite.end).isEqualTo(LocalDateTime.of(2026, 11, 17, 10, 0))
    }

    @Test
    fun `should read all-day events`() {
        val ics = "BEGIN:VEVENT\nSUMMARY:Entrega\nDTSTART;VALUE=DATE:20261119\nDTEND;VALUE=DATE:20261120\nEND:VEVENT"

        val invite = IcsParser.parse(ics, saoPaulo)!!

        assertThat(invite.isAllDay).isTrue()
        assertThat(invite.start).isEqualTo(LocalDateTime.of(2026, 11, 19, 0, 0))
        assertThat(invite.end).isEqualTo(LocalDateTime.of(2026, 11, 20, 0, 0))
    }

    @Test
    fun `should use DURATION when DTEND is missing`() {
        val ics = "BEGIN:VEVENT\nSUMMARY:Visita\nDTSTART:20261117T090000\nDURATION:PT1H30M\nEND:VEVENT"

        val invite = IcsParser.parse(ics, saoPaulo)!!

        assertThat(invite.end).isEqualTo(LocalDateTime.of(2026, 11, 17, 10, 30))
    }

    @Test
    fun `should unfold long lines and unescape text`() {
        val ics = "BEGIN:VEVENT\nSUMMARY:Reunião de\n  obra\n" +
            "DESCRIPTION:Linha 1\\nLinha 2\\; fim\nDTSTART:20261117T090000\nEND:VEVENT"

        val invite = IcsParser.parse(ics, saoPaulo)!!

        assertThat(invite.summary).isEqualTo("Reunião de obra")
        assertThat(invite.description).isEqualTo("Linha 1\nLinha 2; fim")
    }

    @Test
    fun `should use the email when the organizer has no name`() {
        val ics = "BEGIN:VEVENT\nSUMMARY:X\nORGANIZER:mailto:ana@example.com\nDTSTART:20261117T090000\nEND:VEVENT"

        assertThat(IcsParser.parse(ics, saoPaulo)!!.organizer).isEqualTo("ana@example.com")
    }

    @Test
    fun `should return null without a usable event`() {
        assertThat(IcsParser.parse("BEGIN:VCALENDAR\nEND:VCALENDAR", saoPaulo)).isNull()
        assertThat(IcsParser.parse("BEGIN:VEVENT\nSUMMARY:X\nEND:VEVENT", saoPaulo)).isNull()
        assertThat(IcsParser.parse("BEGIN:VEVENT\nDTSTART:20261117T090000\nEND:VEVENT", saoPaulo)).isNull()
        assertThat(IcsParser.parse("not a calendar", saoPaulo)).isNull()
    }

    @Test
    fun `should parse durations`() {
        assertThat(IcsParser.parseDuration("PT45M")).isEqualTo(Duration.ofMinutes(45))
        assertThat(IcsParser.parseDuration("P1DT2H")).isEqualTo(Duration.ofHours(26))
        assertThat(IcsParser.parseDuration("P1W")).isEqualTo(Duration.ofDays(7))
        assertThat(IcsParser.parseDuration("garbage")).isNull()
    }

    @Test
    fun `should read uid and sequence`() {
        val invite = IcsParser.parse(meeting("UID:abc-1@example.com\nSEQUENCE:3"), saoPaulo)!!

        assertThat(invite.uid).isEqualTo("abc-1@example.com")
        assertThat(invite.sequence).isEqualTo(3)
        assertThat(invite.isCancelled).isFalse()
    }

    @Test
    fun `should default uid and sequence when missing`() {
        val invite = IcsParser.parse(meeting(""), saoPaulo)!!

        assertThat(invite.uid).isNull()
        assertThat(invite.sequence).isEqualTo(0)
    }

    @Test
    fun `should flag cancellations by method or status`() {
        assertThat(IcsParser.parse(meeting("UID:a", method = "CANCEL"), saoPaulo)!!.isCancelled).isTrue()
        assertThat(IcsParser.parse(meeting("UID:a\nSTATUS:CANCELLED"), saoPaulo)!!.isCancelled).isTrue()
        assertThat(IcsParser.parse(meeting("UID:a\nSTATUS:CONFIRMED"), saoPaulo)!!.isCancelled).isFalse()
    }

    private fun meeting(extra: String, method: String = "REQUEST"): String = listOf(
        "BEGIN:VCALENDAR",
        "METHOD:$method",
        "BEGIN:VEVENT",
        "SUMMARY:Alinhamento",
        "DTSTART:20261201T150000Z",
        "DTEND:20261201T160000Z",
        extra,
        "END:VEVENT",
        "END:VCALENDAR",
    ).filter { it.isNotEmpty() }.joinToString("\n")
}
