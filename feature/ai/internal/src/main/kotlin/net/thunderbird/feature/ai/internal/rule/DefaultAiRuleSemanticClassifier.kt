package net.thunderbird.feature.ai.internal.rule

import java.util.Locale
import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.mail.message.rule.RuleSemanticClassifier

/**
 * Asks the model whether a message belongs to the category of a rule. Sends only sender, subject and a short
 * snippet, and only after the account consent, like the bill extractor of the automatic calendar.
 */
internal class DefaultAiRuleSemanticClassifier(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val textGenerator: AiTextGenerator,
) : RuleSemanticClassifier {

    @Suppress("ReturnCount")
    override suspend fun matches(
        accountUuid: String,
        category: String,
        senderName: String,
        senderEmail: String,
        subject: String,
        snippet: String,
    ): Boolean? {
        val settings = settingsRepository.settings.first()
        if (!availability.isAvailable(AiFeature.Rules) || !settings.isEnabled || !settings.isComplete) return null
        if (!consentRepository.hasConsent(accountUuid)) return null

        val answer = StringBuilder()
        var failure: AiError? = null
        textGenerator.generate(
            AiTextRequest(
                instruction = AiRulePrompt.classify(category, senderName, senderEmail, subject, snippet),
                content = null,
                purpose = AiPurpose.Rules,
            ),
        ).collect { result ->
            when (result) {
                is AiTextResult.Delta -> answer.append(result.text)
                AiTextResult.Completed -> Unit
                is AiTextResult.Failed -> failure = result.error
            }
        }

        if (failure != null) return null
        return answer.toString().trim().uppercase(Locale.ROOT).toAnswer()
    }

    private fun String.toAnswer(): Boolean? = when {
        startsWith("YES") -> true
        startsWith("NO") -> false
        else -> null
    }
}
