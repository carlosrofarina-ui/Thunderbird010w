package net.thunderbird.feature.ai.internal.signature

import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.mail.message.signature.SignatureAiRequest
import net.thunderbird.feature.mail.message.signature.SignatureAiSuggester
import net.thunderbird.feature.mail.message.signature.SignatureOption

/**
 * Suggests a signature with the account's consent. Any failure is silent: the composer keeps the signature chosen
 * by the rules.
 */
internal class DefaultSignatureAiSuggester(
    private val textGenerator: AiTextGenerator,
    private val consentRepository: AiConsentRepository,
) : SignatureAiSuggester {

    override suspend fun hasConsent(accountId: String): Boolean = consentRepository.hasConsent(accountId)

    override suspend fun grantConsent(accountId: String) {
        consentRepository.grantConsent(accountId)
    }

    @Suppress("ReturnCount")
    override suspend fun suggest(accountId: String, request: SignatureAiRequest): SignatureOption? {
        if (request.options.size < MIN_OPTIONS || !consentRepository.hasConsent(accountId)) return null

        val answer = StringBuilder()
        val safeRequest = request.copy(subject = request.subject.take(MAX_SUBJECT_LENGTH))
        val failed = runCatching {
            var failed = false
            textGenerator.generate(SignaturePrompt.request(safeRequest)).collect { result ->
                when (result) {
                    is AiTextResult.Delta -> answer.append(result.text)
                    is AiTextResult.Failed -> failed = true
                    AiTextResult.Completed -> Unit
                }
            }
            failed
        }.getOrDefault(true)

        if (failed) return null
        return SignatureSuggestionParser.parse(answer.toString(), request.options)
    }

    private companion object {
        const val MIN_OPTIONS = 2
        const val MAX_SUBJECT_LENGTH = 200
    }
}
