package net.thunderbird.feature.ai.internal.voice

import java.time.Instant
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.internal.briefing.BriefingClock
import net.thunderbird.feature.ai.internal.briefing.BriefingContent
import net.thunderbird.feature.ai.internal.briefing.BriefingContentBuilder
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTasks
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore

/** What running a confirmed voice command asks the screen to do. */
internal sealed interface VoiceCommandResult {
    /** Show [text] as the answer and read it aloud. */
    data class Speak(val text: String) : VoiceCommandResult

    /** Show [message] as the answer and open the composer with [text]. */
    data class OpenComposer(val text: String, val message: String) : VoiceCommandResult
}

/**
 * Runs the action commands that the user confirmed. Reading the important mail, the agenda of the day and creating a
 * task use local data only; a dictated reply uses the AI provider with [AiPurpose.Voice] and falls back to the
 * dictated text. Nothing is sent from here.
 */
internal class VoiceCommandExecutor(
    private val mailbox: CopilotMailbox,
    private val entryStore: AutoCalendarEntryStore,
    private val followUpStore: FollowUpReminderStore,
    private val taskStore: EmailTaskStore,
    private val clock: BriefingClock,
    private val voiceTextProvider: VoiceTextProvider,
    private val textGenerator: AiTextGenerator,
) {
    suspend fun execute(command: VoiceCommand, isAiAvailable: Boolean): VoiceCommandResult? = when (command) {
        is VoiceCommand.Reply -> VoiceCommandResult.OpenComposer(
            text = draftReply(command.text, isAiAvailable),
            message = voiceTextProvider.replyReady(),
        )

        VoiceCommand.ReadImportant -> VoiceCommandResult.Speak(
            voiceTextProvider.importantMailSummary(mailbox.findImportantUnread(MAX_IMPORTANT_UNREAD)),
        )

        VoiceCommand.TodayAgenda -> VoiceCommandResult.Speak(
            voiceTextProvider.todaySummary(todayContent()),
        )

        is VoiceCommand.CreateTask -> createTask(command.description)

        is VoiceCommand.Question -> null
    }

    private suspend fun createTask(description: String): VoiceCommandResult {
        val task = EmailTask(
            id = EmailTasks.id(VOICE_ACCOUNT, "", description),
            accountUuid = VOICE_ACCOUNT,
            messageId = "",
            description = description,
            dueDate = null,
            sender = "",
            subject = "",
            status = EmailTaskStatus.Open,
            createdAtMillis = clock.nowMillis(),
        )
        taskStore.putAll(listOf(task))
        return VoiceCommandResult.Speak(voiceTextProvider.taskCreated(description))
    }

    private suspend fun todayContent(): BriefingContent {
        val now = clock.nowMillis()
        return BriefingContentBuilder.build(
            today = Instant.ofEpochMilli(now).atZone(clock.zoneId()).toLocalDate(),
            nowMillis = now,
            entries = entryStore.getAll(),
            importantUnread = mailbox.findImportantUnread(BriefingContentBuilder.MAX_IMPORTANT_UNREAD),
            reminders = followUpStore.getAll(),
            tasks = taskStore.getAll(),
        )
    }

    private suspend fun draftReply(dictated: String, isAiAvailable: Boolean): String {
        if (!isAiAvailable) return dictated

        val answer = StringBuilder()
        var failed = false
        val request = AiTextRequest(
            instruction = VoiceReplyPrompt.INSTRUCTION,
            content = dictated,
            purpose = AiPurpose.Voice,
        )
        textGenerator.generate(request).collect { result ->
            when (result) {
                is AiTextResult.Delta -> answer.append(result.text)
                AiTextResult.Completed -> Unit
                is AiTextResult.Failed -> failed = true
            }
        }
        val text = answer.toString().trim()
        return if (failed || text.isEmpty()) dictated else text
    }

    private companion object {
        const val MAX_IMPORTANT_UNREAD = 5
        const val VOICE_ACCOUNT = "voice"
    }
}
