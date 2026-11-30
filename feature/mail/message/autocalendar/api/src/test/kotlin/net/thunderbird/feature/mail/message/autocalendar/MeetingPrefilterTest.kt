package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class MeetingPrefilterTest {

    private fun input(
        subject: String = "",
        preview: String = "",
        email: String = "ana@empresa.com.br",
        hasAttachments: Boolean = false,
    ) = MeetingPrefilterInput(
        senderName = "Ana",
        senderEmail = email,
        subject = subject,
        preview = preview,
        hasAttachments = hasAttachments,
    )

    @Test
    fun `should accept a meeting in portuguese with a date and a time`() {
        val result = MeetingPrefilter().evaluate(input(subject = "Reunião amanhã às 15h"))

        assertThat(result.isCandidate).isTrue()
        assertThat(result.reason).isEqualTo(MeetingPrefilterReason.Keywords)
    }

    @Test
    fun `should accept a meeting in english with a time`() {
        val result = MeetingPrefilter().evaluate(
            input(subject = "Meeting invitation", preview = "Join the meeting on Friday at 3pm"),
        )

        assertThat(result.isCandidate).isTrue()
    }

    @Test
    fun `should accept a video call link with a date`() {
        val result = MeetingPrefilter().evaluate(
            input(subject = "Alinhamento", preview = "Entre em https://meet.google.com/abc-defg dia 10/12 às 14:30"),
        )

        assertThat(result.isCandidate).isTrue()
    }

    @Test
    fun `should accept a message with an attachment that talks about an invitation`() {
        val result = MeetingPrefilter().evaluate(input(subject = "Convite: Planejamento", hasAttachments = true))

        assertThat(result.isCandidate).isTrue()
        assertThat(result.reason).isEqualTo(MeetingPrefilterReason.CalendarAttachment)
    }

    @Test
    fun `an attachment alone is not enough`() {
        val result = MeetingPrefilter().evaluate(input(subject = "Segue o relatório", hasAttachments = true))

        assertThat(result.isCandidate).isFalse()
    }

    @Test
    fun `a meeting word with no date or time does not pass`() {
        assertThat(MeetingPrefilter().evaluate(input(subject = "Ata da reunião")).isCandidate).isFalse()
        assertThat(MeetingPrefilter().evaluate(input(subject = "Reunião de pais e meeting notes")).isCandidate)
            .isFalse()
    }

    @Test
    fun `a date and a time with no meeting word do not pass`() {
        val result = MeetingPrefilter().evaluate(input(subject = "Sua compra chega amanhã às 15h"))

        assertThat(result.isCandidate).isFalse()
    }

    @Test
    fun `should not match a keyword inside another word`() {
        val result = MeetingPrefilter().evaluate(input(subject = "Recall do produto dia 10/12 às 15h"))

        assertThat(result.isCandidate).isFalse()
    }

    @Test
    fun `an ignored sender never passes, even with an attachment`() {
        val prefilter = MeetingPrefilter(ignoredSenders = setOf("empresa.com.br"))

        val result = prefilter.evaluate(input(subject = "Convite: Reunião amanhã às 15h", hasAttachments = true))

        assertThat(result.isCandidate).isFalse()
        assertThat(result.reason).isEqualTo(MeetingPrefilterReason.IgnoredSender)
    }

    @Test
    fun `an allowed sender needs fewer signals`() {
        val subject = "Reunião hoje"

        assertThat(MeetingPrefilter().evaluate(input(subject = subject)).isCandidate).isFalse()
        val allowed = MeetingPrefilter(allowedSenders = setOf("empresa.com.br")).evaluate(input(subject = subject))
        assertThat(allowed.isCandidate).isTrue()
        assertThat(allowed.reason).isEqualTo(MeetingPrefilterReason.AllowedSender)
    }

    @Test
    fun `pending reasons are shared with the bills`() {
        assertThat(MeetingPrefilterReason.CalendarAttachment.toPendingReason()).isEqualTo(BillPrefilterReason.Keywords)
        assertThat(MeetingPrefilterReason.AllowedSender.toPendingReason()).isEqualTo(BillPrefilterReason.AllowedSender)
    }
}
