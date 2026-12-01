package net.thunderbird.feature.ai.internal.briefing

import java.time.LocalDate
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.followup.FollowUpReminder

/** Pure rules of the daily briefing: what is worth showing and in which order. */
internal object BriefingContentBuilder {
    const val MAX_MEETINGS = 10
    const val MAX_IMPORTANT_UNREAD = 5
    const val MAX_FOLLOW_UPS = 10
    const val MAX_TASKS = 10

    private val LIVE_MEETING_STATUSES = setOf(
        AutoCalendarEntryStatus.Suggested,
        AutoCalendarEntryStatus.Added,
        AutoCalendarEntryStatus.Failed,
    )

    /**
     * @param today Day of the meetings and the limit of the tasks, in the time zone of the device.
     * @param nowMillis Follow-ups due up to this moment count as overdue.
     */
    fun build(
        today: LocalDate,
        nowMillis: Long,
        entries: List<AutoCalendarEntry>,
        importantUnread: List<CopilotMessage>,
        reminders: List<FollowUpReminder>,
        tasks: List<EmailTask>,
    ): BriefingContent = BriefingContent(
        meetings = meetingsOfToday(entries, today),
        importantUnread = importantUnread.take(MAX_IMPORTANT_UNREAD),
        overdueFollowUps = overdueFollowUps(reminders, nowMillis),
        tasks = dueTasks(tasks, today),
    )

    private fun meetingsOfToday(entries: List<AutoCalendarEntry>, today: LocalDate): List<AutoCalendarEntry> = entries
        .asSequence()
        .filter { entry ->
            entry.category == AutoCalendarCategory.Meetings &&
                entry.candidate.dueDate == today &&
                entry.status in LIVE_MEETING_STATUSES
        }
        .sortedWith(
            compareBy<AutoCalendarEntry> { it.candidate.meeting?.startTime }
                .thenBy { it.candidate.issuer.lowercase() },
        )
        .take(MAX_MEETINGS)
        .toList()

    private fun overdueFollowUps(reminders: List<FollowUpReminder>, nowMillis: Long): List<FollowUpReminder> = reminders
        .asSequence()
        .filter { it.dueMillis <= nowMillis }
        .sortedBy { it.dueMillis }
        .take(MAX_FOLLOW_UPS)
        .toList()

    private fun dueTasks(tasks: List<EmailTask>, today: LocalDate): List<EmailTask> = tasks
        .asSequence()
        .filter { task ->
            val dueDate = task.dueDate
            task.status == EmailTaskStatus.Open &&
                dueDate != null &&
                !dueDate.isAfter(today)
        }
        .sortedWith(compareBy<EmailTask> { it.dueDate }.thenBy { it.description.lowercase() })
        .take(MAX_TASKS)
        .toList()
}
