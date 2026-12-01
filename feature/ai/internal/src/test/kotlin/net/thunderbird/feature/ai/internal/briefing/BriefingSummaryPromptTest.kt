package net.thunderbird.feature.ai.internal.briefing

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isNull
import java.time.LocalDate
import java.time.LocalTime
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.MeetingDetails
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import org.junit.Test

class BriefingSummaryPromptTest {

    private val today = LocalDate.of(2026, 12, 1)

    @Test
    fun `should have no content when the briefing is empty`() {
        assertThat(BriefingSummaryPrompt.content(BriefingContent())).isNull()
    }

    @Test
    fun `should carry titles, dates and counts but no message body`() {
        val content = BriefingContent(
            meetings = listOf(meeting("Reunião com o cliente")),
            importantUnread = listOf(
                CopilotMessage("key", "Work", "Ana", "Orçamento", "corpo secreto", 0),
            ),
            overdueFollowUps = listOf(
                FollowUpReminder("key", "account", "header", "Proposta enviada", 0),
            ),
            tasks = listOf(task("Enviar contrato")),
        )

        val prompt = BriefingSummaryPrompt.content(content).orEmpty()

        assertThat(prompt).contains("09:30")
        assertThat(prompt).contains("Reunião com o cliente")
        assertThat(prompt).contains("Enviar contrato")
        assertThat(prompt).contains("01/12/2026")
        assertThat(prompt).contains("Proposta enviada")
        assertThat(prompt).contains("E-mails importantes não lidos: 1")
        assertThat(prompt).doesNotContain("corpo secreto")
    }

    @Test
    fun `should ask for a short summary in Brazilian Portuguese`() {
        assertThat(BriefingSummaryPrompt.INSTRUCTION).contains("português do Brasil")
        assertThat(BriefingSummaryPrompt.INSTRUCTION).contains("três frases")
    }

    private fun meeting(title: String): AutoCalendarEntry = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "account",
            messageId = "account|folder|1|meeting",
            category = AutoCalendarCategory.Meetings,
            dueDate = today,
            amountCents = null,
            issuer = title,
            meeting = MeetingDetails(startTime = LocalTime.of(9, 30)),
        ),
        status = AutoCalendarEntryStatus.Suggested,
        updatedAtMillis = 0,
    )

    private fun task(description: String): EmailTask = EmailTask(
        id = description,
        accountUuid = "account",
        messageId = "account|folder|1",
        description = description,
        dueDate = today,
        sender = "Ana",
        subject = "Assunto",
        status = EmailTaskStatus.Open,
        createdAtMillis = 0,
    )
}
