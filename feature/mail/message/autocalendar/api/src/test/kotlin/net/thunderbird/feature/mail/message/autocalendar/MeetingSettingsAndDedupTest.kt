package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Test

class MeetingSettingsAndDedupTest {

    private fun candidate(
        id: String = "m1",
        title: String = "Alinhamento",
        start: LocalTime = LocalTime.of(15, 0),
        uid: String? = null,
        account: String = "acc",
    ) = AutoCalendarCandidate(
        accountUuid = account,
        messageId = MeetingKeys.entryKey(id),
        category = AutoCalendarCategory.Meetings,
        dueDate = LocalDate.of(2026, 12, 1),
        amountCents = null,
        issuer = title,
        meeting = MeetingDetails(startTime = start, uid = uid),
    )

    private fun entry(candidate: AutoCalendarCandidate, status: AutoCalendarEntryStatus, eventId: Long? = 7) =
        AutoCalendarEntry(candidate = candidate, status = status, eventId = eventId, updatedAtMillis = 1)

    @Test
    fun `meetings are off by default and the meeting reminder is 15 minutes before`() {
        val settings = AutoCalendarSettings()

        assertThat(AutoCalendarCategory.Meetings in settings.categories).isEqualTo(false)
        assertThat(AutoCalendarCategory.BillsAndInvoices in settings.categories).isEqualTo(true)
        assertThat(settings.meetingReminderMinutes).containsExactly(15)
    }

    @Test
    fun `sanitized should clean the meeting reminders`() {
        val settings = AutoCalendarSettings(meetingReminderMinutes = listOf(10, -5, 60, 10, 0, 999_999_999))

        assertThat(settings.sanitized().meetingReminderMinutes).containsExactly(60, 10, 0)
    }

    @Test
    fun `the category keys are stable and unknown keys are ignored`() {
        assertThat(AutoCalendarCategory.fromKey("meetings")).isEqualTo(AutoCalendarCategory.Meetings)
        assertThat(AutoCalendarCategory.fromKey("bills")).isEqualTo(AutoCalendarCategory.BillsAndInvoices)
        assertThat(AutoCalendarCategory.fromKey("taxes")).isNull()
    }

    @Test
    fun `the same title and start in another message is a duplicate`() {
        val existing = entry(candidate(id = "m1"), AutoCalendarEntryStatus.Added)

        val decision = DedupPolicy.decide(candidate(id = "m2", title = "ALINHAMENTO"), null, listOf(existing))

        assertThat(decision).isEqualTo(DedupDecision.Skip(SkipReason.DuplicateOfOtherMessage))
    }

    @Test
    fun `another start or another title is a different meeting`() {
        val existing = entry(candidate(id = "m1"), AutoCalendarEntryStatus.Added)

        assertThat(DedupPolicy.decide(candidate(id = "m2", start = LocalTime.of(16, 0)), null, listOf(existing)))
            .isEqualTo(DedupDecision.Create)
        assertThat(DedupPolicy.decide(candidate(id = "m2", title = "Retro"), null, listOf(existing)))
            .isEqualTo(DedupDecision.Create)
    }

    @Test
    fun `the same uid is the same meeting, whatever the title`() {
        val existing = entry(candidate(id = "m1", uid = "u1"), AutoCalendarEntryStatus.Suggested)

        val other = candidate(id = "m2", title = "Outro nome", uid = "u1")

        val decision = DedupPolicy.decide(other, null, listOf(existing))

        assertThat(decision).isEqualTo(DedupDecision.Skip(SkipReason.DuplicateOfOtherMessage))
    }

    @Test
    fun `a cancelled meeting is not offered again`() {
        val cancelled = entry(candidate(id = "m1", uid = "u1"), AutoCalendarEntryStatus.Cancelled, eventId = null)

        assertThat(DedupPolicy.decide(candidate(id = "m1", uid = "u1"), cancelled, listOf(cancelled)))
            .isEqualTo(DedupDecision.Skip(SkipReason.UserDeclined))
        assertThat(DedupPolicy.decide(candidate(id = "m2", uid = "u1"), null, listOf(cancelled)))
            .isEqualTo(DedupDecision.Skip(SkipReason.UserDeclined))
    }

    @Test
    fun `the decider drops a meeting that started earlier today but keeps one later today`() {
        val settings = AutoCalendarSettings(categories = setOf(AutoCalendarCategory.Meetings), calendarId = 1)
        val today = LocalDate.of(2026, 12, 1)
        val now = LocalDateTime.of(2026, 12, 1, 12, 0)

        val past = AutoCalendarDecider.decide(
            settings = settings,
            candidate = candidate(start = LocalTime.of(9, 0)),
            confidence = 1.0,
            dedup = DedupDecision.Create,
            today = today,
            now = now,
        )
        val later = AutoCalendarDecider.decide(
            settings = settings,
            candidate = candidate(start = LocalTime.of(15, 0)),
            confidence = 0.5,
            dedup = DedupDecision.Create,
            today = today,
            now = now,
        )

        assertThat(past).isEqualTo(AutoCalendarOutcome.Discard(DiscardReason.Expired))
        assertThat(later).isEqualTo(AutoCalendarOutcome.Suggest(notify = true))
    }

    @Test
    fun `the decider discards meetings when the category is off`() {
        val settings = AutoCalendarSettings()

        val outcome = AutoCalendarDecider.decide(
            settings = settings,
            candidate = candidate(),
            confidence = 1.0,
            dedup = DedupDecision.Create,
            today = LocalDate.of(2026, 11, 30),
        )

        assertThat(outcome).isEqualTo(AutoCalendarOutcome.Discard(DiscardReason.CategoryOff))
    }
}
