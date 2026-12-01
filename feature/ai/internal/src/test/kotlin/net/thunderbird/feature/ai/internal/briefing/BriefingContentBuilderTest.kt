package net.thunderbird.feature.ai.internal.briefing

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isTrue
import java.time.Instant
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

class BriefingContentBuilderTest {

    private val today = LocalDate.of(2026, 12, 1)
    private val now = Instant.parse("2026-12-01T12:00:00Z").toEpochMilli()

    @Test
    fun `should keep only live meetings of today sorted by start time`() {
        val result = BriefingContentBuilder.build(
            today = today,
            nowMillis = now,
            entries = listOf(
                meeting("Almoço", today, LocalTime.of(12, 30)),
                meeting("Reunião", today, LocalTime.of(9, 0)),
                meeting("Amanhã", today.plusDays(1), LocalTime.of(9, 0)),
                meeting("Cancelada", today, LocalTime.of(10, 0), AutoCalendarEntryStatus.Cancelled),
                bill(today),
            ),
            importantUnread = emptyList(),
            reminders = emptyList(),
            tasks = emptyList(),
        )

        assertThat(result.meetings.map { it.candidate.issuer }).containsExactly("Reunião", "Almoço")
    }

    @Test
    fun `should limit the important unread messages`() {
        val messages = (1..8).map { index ->
            CopilotMessage("key-$index", "Work", "Ana", "Subject $index", "preview", index.toLong())
        }

        val result = BriefingContentBuilder.build(
            today = today,
            nowMillis = now,
            entries = emptyList(),
            importantUnread = messages,
            reminders = emptyList(),
            tasks = emptyList(),
        )

        assertThat(result.importantUnread.map { it.key })
            .containsExactly("key-1", "key-2", "key-3", "key-4", "key-5")
    }

    @Test
    fun `should keep overdue follow-ups sorted by due time`() {
        val result = BriefingContentBuilder.build(
            today = today,
            nowMillis = now,
            entries = emptyList(),
            importantUnread = emptyList(),
            reminders = listOf(
                reminder("later", now + 60_000),
                reminder("oldest", now - 3_600_000),
                reminder("older", now - 1_800_000),
            ),
            tasks = emptyList(),
        )

        assertThat(result.overdueFollowUps.map { it.key }).containsExactly("oldest", "older")
    }

    @Test
    fun `should keep open tasks due today or overdue`() {
        val result = BriefingContentBuilder.build(
            today = today,
            nowMillis = now,
            entries = emptyList(),
            importantUnread = emptyList(),
            reminders = emptyList(),
            tasks = listOf(
                task("Amanhã", today.plusDays(1)),
                task("Hoje", today),
                task("Atrasada", today.minusDays(2), EmailTaskStatus.Open),
                task("Concluída", today, EmailTaskStatus.Done),
                task("Sem prazo", null),
            ),
        )

        assertThat(result.tasks.map { it.description }).containsExactly("Atrasada", "Hoje")
    }

    @Test
    fun `should report an empty briefing when there is nothing`() {
        val result = BriefingContentBuilder.build(
            today = today,
            nowMillis = now,
            entries = emptyList(),
            importantUnread = emptyList(),
            reminders = emptyList(),
            tasks = emptyList(),
        )

        assertThat(result.isEmpty).isTrue()
        assertThat(result.meetings).isEmpty()
        assertThat(result.importantUnread).isEmpty()
        assertThat(result.overdueFollowUps).isEmpty()
        assertThat(result.tasks).isEmpty()
    }

    private fun meeting(
        title: String,
        date: LocalDate,
        time: LocalTime,
        status: AutoCalendarEntryStatus = AutoCalendarEntryStatus.Suggested,
    ): AutoCalendarEntry = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "account",
            messageId = "account|folder|1|meeting",
            category = AutoCalendarCategory.Meetings,
            dueDate = date,
            amountCents = null,
            issuer = title,
            meeting = MeetingDetails(startTime = time),
        ),
        status = status,
        updatedAtMillis = 0,
    )

    private fun bill(date: LocalDate): AutoCalendarEntry = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "account",
            messageId = "account|folder|2",
            category = AutoCalendarCategory.BillsAndInvoices,
            dueDate = date,
            amountCents = 1_000,
            issuer = "Conta",
        ),
        status = AutoCalendarEntryStatus.Suggested,
        updatedAtMillis = 0,
    )

    private fun reminder(key: String, dueMillis: Long): FollowUpReminder = FollowUpReminder(
        key = key,
        accountId = "account",
        messageIdHeader = "message-$key",
        subject = "Assunto $key",
        dueMillis = dueMillis,
    )

    private fun task(
        description: String,
        dueDate: LocalDate?,
        status: EmailTaskStatus = EmailTaskStatus.Open,
    ): EmailTask = EmailTask(
        id = description,
        accountUuid = "account",
        messageId = "account|folder|1",
        description = description,
        dueDate = dueDate,
        sender = "Ana",
        subject = "Assunto",
        status = status,
        createdAtMillis = 0,
    )
}
