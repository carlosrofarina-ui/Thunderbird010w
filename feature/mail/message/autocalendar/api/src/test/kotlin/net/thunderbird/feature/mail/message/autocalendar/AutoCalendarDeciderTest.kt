package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.time.LocalDate
import org.junit.Test

class AutoCalendarDeciderTest {

    private val today = LocalDate.of(2026, 11, 30)
    private val candidate = AutoCalendarCandidate(
        accountUuid = "acc",
        messageId = "m1",
        category = AutoCalendarCategory.BillsAndInvoices,
        dueDate = LocalDate.of(2026, 12, 10),
        amountCents = 10_000,
        issuer = "Enel",
    )

    private fun decide(
        mode: AutoCalendarMode,
        confidence: Double = 0.95,
        calendarId: Long? = 1L,
        dedup: DedupDecision = DedupDecision.Create,
        candidate: AutoCalendarCandidate = this.candidate,
        categories: Set<AutoCalendarCategory> = setOf(AutoCalendarCategory.BillsAndInvoices),
    ) = AutoCalendarDecider.decide(
        AutoCalendarSettings(mode = mode, calendarId = calendarId, categories = categories),
        candidate,
        confidence,
        dedup,
        today,
    )

    @Test
    fun `should add right away in mode auto with high confidence`() {
        assertThat(decide(AutoCalendarMode.Auto)).isEqualTo(AutoCalendarOutcome.AddNow)
    }

    @Test
    fun `should fall back to asking in mode auto with low confidence or no calendar`() {
        assertThat(decide(AutoCalendarMode.Auto, confidence = 0.7)).isEqualTo(AutoCalendarOutcome.Suggest(true))
        assertThat(decide(AutoCalendarMode.Auto, calendarId = null)).isEqualTo(AutoCalendarOutcome.Suggest(true))
    }

    @Test
    fun `should suggest with notification in mode ask`() {
        assertThat(decide(AutoCalendarMode.Ask)).isEqualTo(AutoCalendarOutcome.Suggest(true))
    }

    @Test
    fun `should suggest without notification in mode suggest only`() {
        assertThat(decide(AutoCalendarMode.SuggestOnly)).isEqualTo(AutoCalendarOutcome.Suggest(false))
    }

    @Test
    fun `should update the existing event whatever the mode`() {
        val dedup = DedupDecision.Update(7L)

        assertThat(decide(AutoCalendarMode.Ask, dedup = dedup)).isEqualTo(AutoCalendarOutcome.UpdateExisting(7L))
    }

    @Test
    fun `should discard duplicates, expired bills and disabled categories`() {
        val skip = DedupDecision.Skip(SkipReason.UserDeclined)
        assertThat(decide(AutoCalendarMode.Auto, dedup = skip))
            .isEqualTo(AutoCalendarOutcome.Discard(DiscardReason.Duplicate))
        assertThat(decide(AutoCalendarMode.Auto, candidate = candidate.copy(dueDate = today.minusDays(1))))
            .isEqualTo(AutoCalendarOutcome.Discard(DiscardReason.Expired))
        assertThat(decide(AutoCalendarMode.Auto, categories = emptySet()))
            .isEqualTo(AutoCalendarOutcome.Discard(DiscardReason.CategoryOff))
    }

    @Test
    fun `should accept a bill due today`() {
        assertThat(decide(AutoCalendarMode.Ask, candidate = candidate.copy(dueDate = today)))
            .isEqualTo(AutoCalendarOutcome.Suggest(true))
    }
}
