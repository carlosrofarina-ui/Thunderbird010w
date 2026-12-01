package net.thunderbird.feature.ai.internal.task

import java.time.LocalDate
import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTaskExtractor
import net.thunderbird.feature.ai.AiTaskResult
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

internal class DefaultAiTaskExtractor(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val textGenerator: AiTextGenerator,
) : AiTaskExtractor {

    override suspend fun extract(
        accountId: String,
        subject: String?,
        text: String,
        today: LocalDate,
    ): AiTaskResult {
        val settings = settingsRepository.settings.first()
        val notReady = when {
            !availability.isAvailable(AiFeature.Tasks) || !settings.isEnabled || !settings.isComplete ->
                AiTaskResult.NotConfigured

            !consentRepository.hasConsent(accountId) -> AiTaskResult.NoConsent

            else -> null
        }
        if (notReady != null) return notReady

        val answer = StringBuilder()
        var failure: AiError? = null
        val request = AiTextRequest(
            instruction = TaskPrompt.instruction(today),
            content = TaskPrompt.content(subject, text),
            purpose = AiPurpose.Tasks,
        )
        textGenerator.generate(request).collect { result ->
            when (result) {
                is AiTextResult.Delta -> answer.append(result.text)
                AiTextResult.Completed -> Unit
                is AiTextResult.Failed -> failure = result.error
            }
        }

        val error = failure
        val tasks = if (error == null) TaskParser.parse(answer.toString(), today) else null
        return when {
            error != null -> AiTaskResult.Failed(error)
            tasks != null -> AiTaskResult.Found(tasks)
            else -> AiTaskResult.NoTasks
        }
    }
}
