package net.thunderbird.feature.ai.internal.voice

import android.content.Context
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.briefing.BriefingContent

/** Texts the AssistAI can read aloud. */
internal interface VoiceTextProvider {
    fun importantMailSummary(messages: List<CopilotMessage>): String

    fun todaySummary(content: BriefingContent): String

    fun taskCreated(description: String): String

    fun replyReady(): String

    fun failed(): String
}

internal class ResourceVoiceTextProvider(
    private val context: Context,
) : VoiceTextProvider {

    override fun importantMailSummary(messages: List<CopilotMessage>): String {
        if (messages.isEmpty()) return context.getString(R.string.ai_internal_voice_important_empty)

        val count = context.resources.getQuantityString(
            R.plurals.ai_internal_voice_important_count,
            messages.size,
            messages.size,
        )
        val listed = messages.take(MAX_MESSAGES).joinToString("; ") { message ->
            val subject = message.subject.ifBlank { message.preview }
            when {
                subject.isBlank() -> message.sender
                message.sender.isBlank() -> subject
                else -> "${message.sender} — $subject"
            }
        }
        return context.getString(R.string.ai_internal_voice_important_summary, count, listed)
    }

    override fun todaySummary(content: BriefingContent): String {
        val parts = mutableListOf<String>()

        val meetings = content.meetings.take(MAX_MEETINGS)
        if (meetings.isNotEmpty()) {
            val listed = meetings.joinToString("; ") { entry ->
                val time = entry.candidate.meeting?.startTime?.format(TIME_FORMAT)
                val title = entry.candidate.issuer.ifBlank { entry.subject }
                if (time != null) "$time $title" else title
            }
            parts += context.resources.getQuantityString(
                R.plurals.ai_internal_voice_today_meetings,
                meetings.size,
                meetings.size,
                listed,
            )
        }
        if (content.importantUnread.isNotEmpty()) {
            parts += context.resources.getQuantityString(
                R.plurals.ai_internal_voice_important_count,
                content.importantUnread.size,
                content.importantUnread.size,
            )
        }
        if (content.overdueFollowUps.isNotEmpty()) {
            parts += context.resources.getQuantityString(
                R.plurals.ai_internal_voice_today_followups,
                content.overdueFollowUps.size,
                content.overdueFollowUps.size,
            )
        }
        if (content.tasks.isNotEmpty()) {
            parts += context.resources.getQuantityString(
                R.plurals.ai_internal_voice_today_tasks,
                content.tasks.size,
                content.tasks.size,
            )
        }

        return if (parts.isEmpty()) {
            context.getString(R.string.ai_internal_voice_today_empty)
        } else {
            context.getString(R.string.ai_internal_voice_today_summary, parts.joinToString("; "))
        }
    }

    override fun taskCreated(description: String): String =
        context.getString(R.string.ai_internal_voice_task_created, description)

    override fun replyReady(): String = context.getString(R.string.ai_internal_voice_reply_ready)

    override fun failed(): String = context.getString(R.string.ai_internal_voice_failed)

    private companion object {
        const val MAX_MESSAGES = 5
        const val MAX_MEETINGS = 5
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    }
}
