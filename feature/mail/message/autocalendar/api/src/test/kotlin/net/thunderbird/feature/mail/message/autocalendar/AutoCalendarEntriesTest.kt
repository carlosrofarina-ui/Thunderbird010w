package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.hasSize
import java.time.LocalDate
import org.junit.Test

class AutoCalendarEntriesTest {

    private fun entry(id: String, updatedAtMillis: Long) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "acc",
            messageId = id,
            category = AutoCalendarCategory.BillsAndInvoices,
            dueDate = LocalDate.of(2026, 12, 10),
            amountCents = null,
            issuer = "x",
        ),
        status = AutoCalendarEntryStatus.Added,
        updatedAtMillis = updatedAtMillis,
    )

    @Test
    fun `prune should keep everything under the limit`() {
        assertThat(AutoCalendarEntries.prune(listOf(entry("a", 1), entry("b", 2)), max = 3)).hasSize(2)
    }

    @Test
    fun `prune should keep the most recently changed entries`() {
        val result = AutoCalendarEntries.prune(listOf(entry("a", 1), entry("b", 3), entry("c", 2)), max = 2)

        assertThat(result.map { it.candidate.messageId }).containsExactlyInAnyOrder("b", "c")
    }
}
