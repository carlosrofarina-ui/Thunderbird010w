package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Test

class MeetingInviteDeciderTest {

    private fun invite(
        uid: String? = "uid-1",
        sequence: Int = 0,
        cancelled: Boolean = false,
        allDay: Boolean = false,
    ) = MeetingInvite(
        uid = uid,
        sequence = sequence,
        title = "Alinhamento",
        start = LocalDateTime.of(2026, 12, 1, 15, 0),
        end = LocalDateTime.of(2026, 12, 1, 16, 0),
        isAllDay = allDay,
        location = null,
        isCancelled = cancelled,
    )

    private fun entry(
        uid: String? = "uid-1",
        sequence: Int = 0,
        status: AutoCalendarEntryStatus = AutoCalendarEntryStatus.Added,
        account: String = "acc",
    ) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = account,
            messageId = MeetingKeys.entryKey("m1"),
            category = AutoCalendarCategory.Meetings,
            dueDate = LocalDate.of(2026, 12, 1),
            amountCents = null,
            issuer = "Alinhamento",
            meeting = MeetingDetails(startTime = LocalTime.of(15, 0), uid = uid, sequence = sequence),
        ),
        status = status,
        eventId = 5,
        updatedAtMillis = 1,
    )

    @Test
    fun `a new invitation is created`() {
        assertThat(MeetingInviteDecider.decide(invite(), "acc", emptyList())).isEqualTo(MeetingInviteAction.Create)
    }

    @Test
    fun `an invitation of another account is created`() {
        val action = MeetingInviteDecider.decide(invite(), "other", listOf(entry()))

        assertThat(action).isEqualTo(MeetingInviteAction.Create)
    }

    @Test
    fun `a higher sequence updates the known meeting`() {
        val existing = entry(sequence = 1)

        val action = MeetingInviteDecider.decide(invite(sequence = 2), "acc", listOf(existing))

        assertThat(action).isEqualTo(MeetingInviteAction.Update(existing))
    }

    @Test
    fun `the same or an older sequence is ignored`() {
        val entries = listOf(entry(sequence = 2))

        assertThat(MeetingInviteDecider.decide(invite(sequence = 2), "acc", entries))
            .isEqualTo(MeetingInviteAction.Ignore)
        assertThat(MeetingInviteDecider.decide(invite(sequence = 1), "acc", entries))
            .isEqualTo(MeetingInviteAction.Ignore)
    }

    @Test
    fun `a cancellation of a known meeting cancels it`() {
        val existing = entry(sequence = 1)

        val action = MeetingInviteDecider.decide(invite(sequence = 2, cancelled = true), "acc", listOf(existing))

        assertThat(action).isEqualTo(MeetingInviteAction.Cancel(existing))
    }

    @Test
    fun `a cancellation also cancels a suggestion`() {
        val existing = entry(status = AutoCalendarEntryStatus.Suggested)

        val action = MeetingInviteDecider.decide(invite(cancelled = true), "acc", listOf(existing))

        assertThat(action).isEqualTo(MeetingInviteAction.Cancel(existing))
    }

    @Test
    fun `a cancellation of an unknown meeting is ignored`() {
        val action = MeetingInviteDecider.decide(invite(cancelled = true), "acc", emptyList())

        assertThat(action).isEqualTo(MeetingInviteAction.Ignore)
    }

    @Test
    fun `a cancellation older than the known version is ignored`() {
        val action = MeetingInviteDecider.decide(
            invite(sequence = 0, cancelled = true),
            "acc",
            listOf(entry(sequence = 3)),
        )

        assertThat(action).isEqualTo(MeetingInviteAction.Ignore)
    }

    @Test
    fun `a meeting the user declined or that was cancelled is not brought back`() {
        listOf(
            AutoCalendarEntryStatus.Ignored,
            AutoCalendarEntryStatus.Undone,
            AutoCalendarEntryStatus.Cancelled,
        ).forEach { status ->
            val action = MeetingInviteDecider.decide(invite(sequence = 5), "acc", listOf(entry(status = status)))

            assertThat(action).isEqualTo(MeetingInviteAction.Ignore)
        }
    }

    @Test
    fun `an invitation without uid is created and a cancellation without uid is ignored`() {
        assertThat(MeetingInviteDecider.decide(invite(uid = null), "acc", listOf(entry())))
            .isEqualTo(MeetingInviteAction.Create)
        assertThat(MeetingInviteDecider.decide(invite(uid = null, cancelled = true), "acc", listOf(entry())))
            .isEqualTo(MeetingInviteAction.Ignore)
    }

    @Test
    fun `an all day invitation is ignored`() {
        assertThat(MeetingInviteDecider.decide(invite(allDay = true), "acc", emptyList()))
            .isEqualTo(MeetingInviteAction.Ignore)
    }

    @Test
    fun `the entry key keeps the bill and the meeting of one message apart`() {
        val key = MeetingKeys.entryKey("#:abc")

        assertThat(MeetingKeys.isMeetingKey(key)).isEqualTo(true)
        assertThat(MeetingKeys.entryKey(key)).isEqualTo(key)
        assertThat(MeetingKeys.sourceMessageId(key)).isEqualTo("#:abc")
        assertThat(MeetingKeys.isMeetingKey("#:abc")).isEqualTo(false)
    }
}
