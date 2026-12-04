package net.thunderbird.feature.ai.internal.contact

import java.time.LocalDate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus

/** Finds the tasks and calendar entries that came from a contact. */
internal object ContactLinks {
    private val SEPARATORS = Regex("[\\s<>,;\"']+")

    /** `true` when [address] is one of the addresses written in [field]; never a part of a longer address. */
    fun matches(field: String, address: String): Boolean {
        val wanted = address.trim().lowercase()
        if (wanted.isEmpty()) return false
        return field.lowercase().split(SEPARATORS).any { it == wanted }
    }

    fun tasksFor(address: String, tasks: List<EmailTask>): List<EmailTask> = tasks
        .filter { it.status == EmailTaskStatus.Open && matches(it.sender, address) }
        .sortedWith(compareBy<EmailTask> { it.dueDate == null }.thenBy { it.dueDate })

    fun upcomingFor(address: String, entries: List<AutoCalendarEntry>, today: LocalDate): List<AutoCalendarEntry> =
        entries
            .filter {
                (it.status == AutoCalendarEntryStatus.Added || it.status == AutoCalendarEntryStatus.Suggested) &&
                    !it.candidate.dueDate.isBefore(today) &&
                    matches(it.sender, address)
            }
            .sortedBy { it.candidate.dueDate }
}
