package net.thunderbird.feature.ai.internal.meeting

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test

class MeetingParserTest {

    private val today = LocalDate.of(2026, 11, 30)

    private fun answer(
        start: String = "2026-12-02T14:30",
        confidence: String = "0.9",
        extra: String = "",
    ) = """{"found": true, "title": "Reunião com fornecedor", "start": "$start", "confidence": $confidence$extra}"""

    @Test
    fun `should read a meeting with date and time`() {
        val extra = ", \"duration_minutes\": 90, \"location\": \"https://meet.google.com/abc\""

        val meeting = MeetingParser.parse(answer(extra = extra), today)!!

        assertThat(meeting.title).isEqualTo("Reunião com fornecedor")
        assertThat(meeting.start).isEqualTo(LocalDateTime.of(2026, 12, 2, 14, 30))
        assertThat(meeting.durationMinutes).isEqualTo(90)
        assertThat(meeting.location).isEqualTo("https://meet.google.com/abc")
        assertThat(meeting.confidence).isEqualTo(0.9)
    }

    @Test
    fun `should default the duration to 60 minutes`() {
        assertThat(MeetingParser.parse(answer(), today)!!.durationMinutes).isEqualTo(60)
        assertThat(MeetingParser.parse(answer(extra = ", \"duration_minutes\": null"), today)!!.durationMinutes)
            .isEqualTo(60)
    }

    @Test
    fun `should default an absurd duration`() {
        val parsed = MeetingParser.parse(answer(extra = ", \"duration_minutes\": 99999"), today)

        assertThat(parsed!!.durationMinutes).isEqualTo(60)
    }

    @Test
    fun `should reject a start with a date but no time`() {
        assertThat(MeetingParser.parse(answer(start = "2026-12-02"), today)).isNull()
    }

    @Test
    fun `should reject found false and unusable answers`() {
        assertThat(MeetingParser.parse("""{"found": false}""", today)).isNull()
        assertThat(MeetingParser.parse("no json here", today)).isNull()
        assertThat(MeetingParser.parse("""{"found": true, "start": "2026-12-02T10:00", "confidence": 0.9}""", today))
            .isNull()
        assertThat(MeetingParser.parse("""{"found": true, "title": "X", "confidence": 0.9}""", today)).isNull()
    }

    @Test
    fun `should reject a low confidence`() {
        assertThat(MeetingParser.parse(answer(confidence = "0.5"), today)).isNull()
        assertThat(MeetingParser.parse(answer(confidence = "0.6"), today)).isNotNull()
    }

    @Test
    fun `should reject a date in the past or too far away`() {
        assertThat(MeetingParser.parse(answer(start = "2026-11-29T10:00"), today)).isNull()
        assertThat(MeetingParser.parse(answer(start = "2026-11-30T10:00"), today)).isNotNull()
        assertThat(MeetingParser.parse(answer(start = "2028-01-01T10:00"), today)).isNull()
    }

    @Test
    fun `should find the json inside a code block`() {
        val raw = "```json\n" + answer() + "\n```"

        assertThat(MeetingParser.parse(raw, today)).isNotNull()
    }

    @Test
    fun `should ignore seconds and an offset after the minutes`() {
        val meeting = MeetingParser.parse(answer(start = "2026-12-02T14:30:00-03:00"), today)!!

        assertThat(meeting.start).isEqualTo(LocalDateTime.of(2026, 12, 2, 14, 30))
    }

    @Test
    fun `should cut a very long title and location`() {
        val raw = """{"found": true, "title": "${"t".repeat(200)}", "start": "2026-12-02T10:00", "confidence": 0.9,
            "location": "${"l".repeat(500)}"}"""

        val meeting = MeetingParser.parse(raw, today)!!

        assertThat(meeting.title.length).isEqualTo(80)
        assertThat(meeting.location!!.length).isEqualTo(200)
    }
}
