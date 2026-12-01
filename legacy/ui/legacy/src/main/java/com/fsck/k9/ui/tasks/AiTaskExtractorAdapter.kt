package com.fsck.k9.ui.tasks

import java.time.LocalDate
import net.thunderbird.feature.ai.AiTaskExtractor
import net.thunderbird.feature.ai.AiTaskResult
import net.thunderbird.feature.mail.message.autocalendar.BillMessage
import net.thunderbird.feature.mail.message.autocalendar.ExtractedTask
import net.thunderbird.feature.mail.message.autocalendar.TaskExtraction
import net.thunderbird.feature.mail.message.autocalendar.TaskExtractor

/** Connects the task list to the AI extraction, which checks the consent of the account itself. */
class AiTaskExtractorAdapter(
    private val aiExtractor: AiTaskExtractor,
) : TaskExtractor {

    override suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): TaskExtraction =
        when (val result = aiExtractor.extract(accountUuid, message.subject, message.text, today)) {
            is AiTaskResult.Found -> TaskExtraction.Found(
                result.tasks.map { task ->
                    ExtractedTask(
                        description = task.description,
                        dueDate = task.dueDate,
                        confidence = task.confidence,
                    )
                },
            )
            AiTaskResult.NoTasks -> TaskExtraction.NoTasks
            AiTaskResult.NoConsent -> TaskExtraction.NoConsent
            AiTaskResult.NotConfigured -> TaskExtraction.NotConfigured
            is AiTaskResult.Failed -> TaskExtraction.Failed
        }
}
