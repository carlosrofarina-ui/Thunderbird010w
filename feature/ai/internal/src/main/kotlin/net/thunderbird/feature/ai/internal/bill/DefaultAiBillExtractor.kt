package net.thunderbird.feature.ai.internal.bill

import java.time.LocalDate
import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.AiBillExtractor
import net.thunderbird.feature.ai.AiBillResult
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

internal class DefaultAiBillExtractor(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val textGenerator: AiTextGenerator,
) : AiBillExtractor {

    override suspend fun extract(
        accountId: String,
        subject: String?,
        text: String,
        today: LocalDate,
    ): AiBillResult {
        val settings = settingsRepository.settings.first()
        val notReady = when {
            !availability.isAvailable(AiFeature.AutoCalendar) || !settings.isEnabled || !settings.isComplete ->
                AiBillResult.NotConfigured

            !consentRepository.hasConsent(accountId) -> AiBillResult.NoConsent

            else -> null
        }
        if (notReady != null) return notReady

        val answer = StringBuilder()
        var failure: AiError? = null
        val request = AiTextRequest(
            instruction = BillPrompt.instruction(today),
            content = BillPrompt.content(subject, text),
            purpose = AiPurpose.AutoCalendar,
        )
        textGenerator.generate(request).collect { result ->
            when (result) {
                is AiTextResult.Delta -> answer.append(result.text)
                AiTextResult.Completed -> Unit
                is AiTextResult.Failed -> failure = result.error
            }
        }

        val error = failure
        val bill = if (error == null) BillParser.parse(answer.toString(), today) else null
        return when {
            error != null -> AiBillResult.Failed(error)
            bill != null -> AiBillResult.Found(bill)
            else -> AiBillResult.NotABill
        }
    }
}
