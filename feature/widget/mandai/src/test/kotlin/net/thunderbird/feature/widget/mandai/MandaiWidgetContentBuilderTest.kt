package net.thunderbird.feature.widget.mandai

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import java.time.LocalDate
import java.time.LocalTime
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.MeetingDetails
import org.junit.Test

class MandaiWidgetContentBuilderTest {

    private val today = LocalDate.of(2026, 12, 1)
    private val tomorrow = today.plusDays(1)

    private fun meeting(
        id: String,
        startTime: LocalTime,
        status: AutoCalendarEntryStatus = AutoCalendarEntryStatus.Suggested,
        dueDate: LocalDate = today,
        title: String = "Reunião $id",
        eventId: Long? = null,
    ) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "acc",
            messageId = id,
            category = AutoCalendarCategory.Meetings,
            dueDate = dueDate,
            amountCents = null,
            issuer = title,
            meeting = MeetingDetails(startTime = startTime),
        ),
        status = status,
        eventId = eventId,
        updatedAtMillis = 1L,
    )

    private fun bill(id: String) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "acc",
            messageId = id,
            category = AutoCalendarCategory.BillsAndInvoices,
            dueDate = today,
            amountCents = 1_000,
            issuer = "Conta",
        ),
        status = AutoCalendarEntryStatus.Suggested,
        updatedAtMillis = 1L,
    )

    private fun task(
        id: String,
        dueDate: LocalDate?,
        status: EmailTaskStatus = EmailTaskStatus.Open,
    ) = EmailTask(
        id = id,
        accountUuid = "acc",
        messageId = "msg-$id",
        description = "Tarefa $id",
        dueDate = dueDate,
        sender = "sender",
        subject = "subject",
        status = status,
        createdAtMillis = 1L,
    )

    @Test
    fun `greeting follows the hour of the day`() {
        assertThat(Greeting.of(5)).isEqualTo(Greeting.Morning)
        assertThat(Greeting.of(11)).isEqualTo(Greeting.Morning)
        assertThat(Greeting.of(12)).isEqualTo(Greeting.Afternoon)
        assertThat(Greeting.of(17)).isEqualTo(Greeting.Afternoon)
        assertThat(Greeting.of(18)).isEqualTo(Greeting.Evening)
        assertThat(Greeting.of(4)).isEqualTo(Greeting.Evening)
    }

    @Test
    fun `meetings only include live meetings of today ordered by start time`() {
        val entries = listOf(
            meeting("late", LocalTime.of(16, 0)),
            meeting("early", LocalTime.of(9, 0)),
            meeting("middle", LocalTime.of(11, 30), status = AutoCalendarEntryStatus.Added),
            meeting("ignored", LocalTime.of(8, 0), status = AutoCalendarEntryStatus.Ignored),
            meeting("cancelled", LocalTime.of(8, 30), status = AutoCalendarEntryStatus.Cancelled),
            meeting("tomorrow", LocalTime.of(10, 0), dueDate = tomorrow),
            bill("bill"),
        )

        val result = MandaiWidgetContentBuilder.build(
            today = today,
            entries = entries,
            importantUnreadCount = 0,
            tasks = emptyList(),
            importantUnreadLimit = 20,
        )

        assertThat(result.meetings.map { it.title }).containsExactly("Reunião early", "Reunião middle", "Reunião late")
    }

    @Test
    fun `meetings are limited to three`() {
        val entries = (1..5).map { meeting("m$it", LocalTime.of(8 + it, 0)) }

        val result = MandaiWidgetContentBuilder.build(today, entries, 0, emptyList(), 20)

        assertThat(result.meetings).hasSize(3)
    }

    @Test
    fun `added meeting keeps the calendar event id`() {
        val entries = listOf(meeting("m", LocalTime.NOON, status = AutoCalendarEntryStatus.Added, eventId = 42L))

        val result = MandaiWidgetContentBuilder.build(today, entries, 0, emptyList(), 20)

        assertThat(result.meetings.single().eventId).isEqualTo(42L)
    }

    @Test
    fun `only open tasks are shown, nearest due date first and without due date last`() {
        val tasks = listOf(
            task("no-due", dueDate = null),
            task("later", dueDate = today.plusDays(3)),
            task("today", dueDate = today),
            task("done", dueDate = today.plusDays(1), status = EmailTaskStatus.Done),
        )

        val result = MandaiWidgetContentBuilder.build(today, emptyList(), 0, tasks, 20)

        assertThat(result.tasks.map { it.id }).containsExactly("today", "later", "no-due")
    }

    @Test
    fun `tasks are limited to three`() {
        val tasks = (1..5).map { task("t$it", dueDate = today.plusDays(it.toLong())) }

        val result = MandaiWidgetContentBuilder.build(today, emptyList(), 0, tasks, 20)

        assertThat(result.tasks).hasSize(3)
    }

    @Test
    fun `unread count is never negative and reports the cap`() {
        val negative = MandaiWidgetContentBuilder.build(today, emptyList(), -3, emptyList(), 20)
        val capped = MandaiWidgetContentBuilder.build(today, emptyList(), 20, emptyList(), 20)
        val belowCap = MandaiWidgetContentBuilder.build(today, emptyList(), 4, emptyList(), 20)

        assertThat(negative.importantUnread).isEqualTo(0)
        assertThat(negative.importantUnreadCapped).isFalse()
        assertThat(capped.importantUnreadCapped).isTrue()
        assertThat(belowCap.importantUnreadCapped).isFalse()
    }

    @Test
    fun `briefing line only exists when there is at least one item`() {
        val empty = MandaiWidgetContentBuilder.build(today, emptyList(), 0, emptyList(), 20)
        val unread = MandaiWidgetContentBuilder.build(today, emptyList(), 1, emptyList(), 20)
        val tasks = MandaiWidgetContentBuilder.build(today, emptyList(), 0, listOf(task("t", null)), 20)

        assertThat(empty.hasBriefingLine).isFalse()
        assertThat(unread.hasBriefingLine).isTrue()
        assertThat(tasks.hasBriefingLine).isTrue()
    }
}
