package net.thunderbird.feature.widget.mandai

import java.time.LocalDate
import java.time.LocalTime
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus

/**
 * Pure rules of the home screen widget. The widget only shows data that was already calculated by the app; this object
 * decides what fits and in which order.
 */
internal object MandaiWidgetContentBuilder {
    const val MAX_MEETINGS = 3
    const val MAX_TASKS = 3

    private val LIVE_MEETING_STATUSES = setOf(
        AutoCalendarEntryStatus.Suggested,
        AutoCalendarEntryStatus.Added,
        AutoCalendarEntryStatus.Failed,
    )

    fun build(
        today: LocalDate,
        entries: List<AutoCalendarEntry>,
        importantUnreadCount: Int,
        tasks: List<EmailTask>,
        importantUnreadLimit: Int,
    ): MandaiWidgetSnapshot {
        val meetings = meetingsOfToday(entries, today)
        val pendingTasks = pendingTasks(tasks)
        val unread = importantUnreadCount.coerceAtLeast(0)
        return MandaiWidgetSnapshot(
            importantUnread = unread,
            importantUnreadCapped = importantUnreadLimit > 0 && unread >= importantUnreadLimit,
            meetings = meetings,
            tasks = pendingTasks,
            hasBriefingLine = meetings.isNotEmpty() || unread > 0 || pendingTasks.isNotEmpty(),
        )
    }

    private fun meetingsOfToday(entries: List<AutoCalendarEntry>, today: LocalDate): List<WidgetMeeting> = entries
        .asSequence()
        .filter { entry ->
            entry.category == AutoCalendarCategory.Meetings &&
                entry.candidate.dueDate == today &&
                entry.status in LIVE_MEETING_STATUSES
        }
        .sortedWith(
            compareBy<AutoCalendarEntry> { it.candidate.meeting?.startTime ?: LocalTime.MAX }
                .thenBy { it.candidate.issuer.lowercase() },
        )
        .take(MAX_MEETINGS)
        .map { entry ->
            WidgetMeeting(
                title = meetingTitle(entry),
                startTime = entry.candidate.meeting?.startTime ?: LocalTime.MIDNIGHT,
                eventId = entry.eventId?.takeIf { entry.status == AutoCalendarEntryStatus.Added },
            )
        }
        .toList()

    private fun meetingTitle(entry: AutoCalendarEntry): String = entry.candidate.issuer
        .ifBlank { entry.subject }
        .ifBlank { entry.sender }

    private fun pendingTasks(tasks: List<EmailTask>): List<WidgetTask> = tasks
        .asSequence()
        .filter { it.status == EmailTaskStatus.Open }
        .sortedWith(
            compareBy<EmailTask> { it.dueDate == null }
                .thenBy { it.dueDate }
                .thenBy { it.description.lowercase() },
        )
        .take(MAX_TASKS)
        .map { task ->
            WidgetTask(
                id = task.id,
                messageId = task.messageId,
                description = task.description,
                dueDate = task.dueDate,
            )
        }
        .toList()
}
