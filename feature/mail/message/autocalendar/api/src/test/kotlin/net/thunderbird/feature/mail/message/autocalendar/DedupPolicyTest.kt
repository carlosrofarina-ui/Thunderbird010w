package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.time.LocalDate
import org.junit.Test

class DedupPolicyTest {

    private fun candidate(
        messageId: String = "m1",
        dueDate: LocalDate = LocalDate.of(2026, 12, 10),
        amountCents: Long? = 12_345,
        issuer: String = "Enel Distribuição",
        accountUuid: String = "acc",
    ) = AutoCalendarCandidate(
        accountUuid = accountUuid,
        messageId = messageId,
        category = AutoCalendarCategory.BillsAndInvoices,
        dueDate = dueDate,
        amountCents = amountCents,
        issuer = issuer,
    )

    private fun entry(
        candidate: AutoCalendarCandidate = candidate(),
        status: AutoCalendarEntryStatus,
        eventId: Long? = null,
    ) = AutoCalendarEntry(candidate = candidate, status = status, eventId = eventId, updatedAtMillis = 0)

    private fun decide(
        candidate: AutoCalendarCandidate,
        existing: AutoCalendarEntry?,
        vararg others: AutoCalendarEntry,
    ) = DedupPolicy.decide(candidate, existing, listOfNotNull(existing) + others)

    @Test
    fun `should create when nothing is known`() {
        assertThat(decide(candidate(), existing = null)).isEqualTo(DedupDecision.Create)
    }

    @Test
    fun `should skip a message already added with the same details`() {
        val existing = entry(status = AutoCalendarEntryStatus.Added, eventId = 42)

        assertThat(decide(candidate(), existing)).isEqualTo(DedupDecision.Skip(SkipReason.AlreadyAdded))
    }

    @Test
    fun `should update the event when the due date changed`() {
        val existing = entry(status = AutoCalendarEntryStatus.Added, eventId = 42)

        val result = decide(candidate(dueDate = LocalDate.of(2026, 12, 15)), existing)

        assertThat(result).isEqualTo(DedupDecision.Update(42))
    }

    @Test
    fun `should update the event when the amount changed`() {
        val existing = entry(status = AutoCalendarEntryStatus.Added, eventId = 42)

        assertThat(decide(candidate(amountCents = 20_000), existing)).isEqualTo(DedupDecision.Update(42))
    }

    @Test
    fun `should create again when an added entry lost its event id`() {
        val existing = entry(status = AutoCalendarEntryStatus.Added, eventId = null)

        assertThat(decide(candidate(), existing)).isEqualTo(DedupDecision.Create)
    }

    @Test
    fun `should not suggest again what is already suggested`() {
        val existing = entry(status = AutoCalendarEntryStatus.Suggested)

        assertThat(decide(candidate(), existing)).isEqualTo(DedupDecision.Skip(SkipReason.AlreadySuggested))
    }

    @Test
    fun `should replace a suggestion whose details changed`() {
        val existing = entry(status = AutoCalendarEntryStatus.Suggested)

        assertThat(decide(candidate(amountCents = 1), existing)).isEqualTo(DedupDecision.Create)
    }

    @Test
    fun `should respect an ignored message`() {
        val existing = entry(status = AutoCalendarEntryStatus.Ignored)

        assertThat(decide(candidate(), existing)).isEqualTo(DedupDecision.Skip(SkipReason.UserDeclined))
    }

    @Test
    fun `should respect an undone message even when the details changed`() {
        val existing = entry(status = AutoCalendarEntryStatus.Undone, eventId = 42)

        assertThat(decide(candidate(amountCents = 1), existing))
            .isEqualTo(DedupDecision.Skip(SkipReason.UserDeclined))
    }

    @Test
    fun `should try again after a failure`() {
        val existing = entry(status = AutoCalendarEntryStatus.Failed)

        assertThat(decide(candidate(), existing)).isEqualTo(DedupDecision.Create)
    }

    @Test
    fun `should judge a failed message like a new one and skip a bill covered elsewhere`() {
        val failed = entry(candidate(messageId = "m1"), AutoCalendarEntryStatus.Failed)
        val other = entry(candidate(messageId = "m0"), AutoCalendarEntryStatus.Added, eventId = 7)

        assertThat(decide(candidate(messageId = "m1"), failed, other))
            .isEqualTo(DedupDecision.Skip(SkipReason.DuplicateOfOtherMessage))
    }

    @Test
    fun `should not deduplicate across messages without amount and issuer`() {
        val bare = candidate(messageId = "m1", amountCents = null, issuer = "  ")
        val other = entry(
            candidate(messageId = "m0", amountCents = null, issuer = ""),
            AutoCalendarEntryStatus.Added,
            eventId = 7,
        )

        assertThat(decide(bare, existing = null, other)).isEqualTo(DedupDecision.Create)
    }

    @Test
    fun `should skip the same bill found in another message`() {
        val other = entry(candidate(messageId = "m0"), AutoCalendarEntryStatus.Added, eventId = 7)

        assertThat(decide(candidate(messageId = "m1"), existing = null, other))
            .isEqualTo(DedupDecision.Skip(SkipReason.DuplicateOfOtherMessage))
    }

    @Test
    fun `should skip the same bill found in another account`() {
        val other = entry(candidate(accountUuid = "other"), AutoCalendarEntryStatus.Suggested)

        assertThat(decide(candidate(), existing = null, other))
            .isEqualTo(DedupDecision.Skip(SkipReason.DuplicateOfOtherMessage))
    }

    @Test
    fun `should not suggest a bill the user ignored in another message`() {
        val other = entry(candidate(messageId = "m0"), AutoCalendarEntryStatus.Ignored)

        assertThat(decide(candidate(messageId = "m1"), existing = null, other))
            .isEqualTo(DedupDecision.Skip(SkipReason.UserDeclined))
    }

    @Test
    fun `should create when the other message failed`() {
        val other = entry(candidate(messageId = "m0"), AutoCalendarEntryStatus.Failed)

        assertThat(decide(candidate(messageId = "m1"), existing = null, other)).isEqualTo(DedupDecision.Create)
    }

    @Test
    fun `should create when the other message is a different bill`() {
        val other = entry(
            candidate(messageId = "m0", dueDate = LocalDate.of(2027, 1, 10)),
            AutoCalendarEntryStatus.Added,
            eventId = 7,
        )

        assertThat(decide(candidate(messageId = "m1"), existing = null, other)).isEqualTo(DedupDecision.Create)
    }

    @Test
    fun `fingerprint should ignore case, accents and extra spaces of the issuer`() {
        val a = candidate(issuer = "Enel  Distribuição")
        val b = candidate(issuer = "ENEL distribuicao ")

        assertThat(a.fingerprint).isEqualTo(b.fingerprint)
    }
}
