package net.thunderbird.feature.ai.internal.focus

import java.util.Locale
import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.focus.FocusUrgencyClassifier

/**
 * Sends only sender, subject and a short snippet, and only after the account consent. The call is automatic
 * ([AiPurpose.Focus]), so the monthly cap of the usage report blocks it.
 */
internal class DefaultFocusUrgencyClassifier(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val textGenerator: AiTextGenerator,
) : FocusUrgencyClassifier {

    @Suppress("ReturnCount")
    override suspend fun isUrgent(
        accountUuid: String,
        senderName: String,
        senderEmail: String,
        subject: String,
        snippet: String,
    ): Boolean {
        val settings = settingsRepository.settings.first()
        if (!availability.isAvailable(AiFeature.Focus) || !settings.isEnabled || !settings.isComplete) return false
        if (!consentRepository.hasConsent(accountUuid)) return false

        val answer = StringBuilder()
        var failed = false
        textGenerator.generate(
            AiTextRequest(
                instruction = FocusUrgencyPrompt.build(senderName, senderEmail, subject, snippet),
                content = null,
                purpose = AiPurpose.Focus,
            ),
        ).collect { result ->
            when (result) {
                is AiTextResult.Delta -> answer.append(result.text)
                AiTextResult.Completed -> Unit
                is AiTextResult.Failed -> failed = true
            }
        }

        return !failed && answer.toString().trim().uppercase(Locale.ROOT).startsWith("YES")
    }
}
