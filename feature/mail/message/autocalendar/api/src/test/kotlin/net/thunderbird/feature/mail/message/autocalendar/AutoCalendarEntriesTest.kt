package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.hasSize
import java.time.LocalDate
import org.junit.Test

class AutoCalendarEntriesTest {

    private fun entry(
        id: String,
        updatedAtMillis: Long,
        dueDate: LocalDate = LocalDate.of(2026, 12, 10),
    ) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "acc",
            messageId = id,
            category = AutoCalendarCategory.BillsAndInvoices,
            dueDate = dueDate,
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

    @Test
    fun `prune should drop the oldest due dates before the least recently changed`() {
        val result = AutoCalendarEntries.prune(
            listOf(
                entry("old", updatedAtMillis = 100, dueDate = LocalDate.of(2026, 1, 1)),
                entry("new-but-untouched", updatedAtMillis = 1, dueDate = LocalDate.of(2026, 12, 10)),
                entry("future", updatedAtMillis = 2, dueDate = LocalDate.of(2027, 1, 10)),
            ),
            max = 2,
        )

        assertThat(result.map { it.candidate.messageId }).containsExactlyInAnyOrder("new-but-untouched", "future")
    }

    @Test
    fun `prune should use the change time when due dates are equal`() {
        val result = AutoCalendarEntries.prune(listOf(entry("a", 1), entry("b", 3)), max = 1)

        assertThat(result.map { it.candidate.messageId }).containsExactlyInAnyOrder("b")
    }
}
