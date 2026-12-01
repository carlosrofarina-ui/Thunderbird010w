package net.thunderbird.feature.ai.internal.briefing

import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.followup.FollowUpReminder

/**
 * What the briefing screen shows, already filtered and ordered. It never holds the body of a message.
 */
internal data class BriefingContent(
    val meetings: List<AutoCalendarEntry> = emptyList(),
    val importantUnread: List<CopilotMessage> = emptyList(),
    val overdueFollowUps: List<FollowUpReminder> = emptyList(),
    val tasks: List<EmailTask> = emptyList(),
) {
    val isEmpty: Boolean
        get() = meetings.isEmpty() &&
            importantUnread.isEmpty() &&
            overdueFollowUps.isEmpty() &&
            tasks.isEmpty()
}
