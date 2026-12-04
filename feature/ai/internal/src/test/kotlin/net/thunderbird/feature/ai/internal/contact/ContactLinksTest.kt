package net.thunderbird.feature.ai.internal.contact

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import java.time.LocalDate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import org.junit.Test

class ContactLinksTest {
    private val today = LocalDate.of(2026, 12, 4)

    private fun task(
        id: String,
        sender: String,
        status: EmailTaskStatus = EmailTaskStatus.Open,
        due: LocalDate? = null,
    ) =
        EmailTask(id, "acc", id, "d$id", due, sender, "s", status, 0)

    private fun entry(id: String, sender: String, due: LocalDate, status: AutoCalendarEntryStatus) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate("acc", id, AutoCalendarCategory.Meetings, due, null, "issuer$id"),
        status = status,
        updatedAtMillis = 0,
        sender = sender,
    )

    @Test
    fun `address must match whole, ignoring case and display name`() {
        assertThat(ContactLinks.matches("Ana <ANA@x.com>", "ana@x.com")).isTrue()
        assertThat(ContactLinks.matches("banana@x.com", "ana@x.com")).isFalse()
        assertThat(ContactLinks.matches("ana@x.com.br", "ana@x.com")).isFalse()
        assertThat(ContactLinks.matches("", "ana@x.com")).isFalse()
    }

    @Test
    fun `only open tasks of the contact, nearest due date first and undated last`() {
        val tasks = listOf(
            task("1", "ana@x.com", due = today.plusDays(5)),
            task("2", "banana@x.com"),
            task("3", "Ana <ana@x.com>", EmailTaskStatus.Done),
            task("4", "ana@x.com"),
            task("5", "ana@x.com", due = today.plusDays(1)),
        )

        assertThat(ContactLinks.tasksFor("ana@x.com", tasks).map { it.id }).containsExactly("5", "1", "4")
    }

    @Test
    fun `upcoming drops past, ignored and cancelled entries and orders by date`() {
        val entries = listOf(
            entry("1", "ana@x.com", today.plusDays(3), AutoCalendarEntryStatus.Added),
            entry("2", "ana@x.com", today.minusDays(1), AutoCalendarEntryStatus.Added),
            entry("3", "ana@x.com", today.plusDays(1), AutoCalendarEntryStatus.Suggested),
            entry("4", "ana@x.com", today.plusDays(1), AutoCalendarEntryStatus.Ignored),
            entry("5", "ana@x.com", today.plusDays(2), AutoCalendarEntryStatus.Cancelled),
            entry("6", "banana@x.com", today.plusDays(1), AutoCalendarEntryStatus.Added),
            entry("7", "ana@x.com", today, AutoCalendarEntryStatus.Added),
        )

        val result = ContactLinks.upcomingFor("ana@x.com", entries, today)

        assertThat(result.map { it.candidate.messageId }).containsExactly("7", "3", "1")
        assertThat(result.size).isEqualTo(3)
    }
}
