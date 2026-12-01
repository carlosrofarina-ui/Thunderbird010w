package net.thunderbird.feature.mail.message.signature

/** One signature the AI can choose from. Only the name leaves the device, never the body. */
data class SignatureOption(
    val id: String,
    val name: String,
)

/** What the AI receives to suggest a signature. It never contains message content or full addresses. */
data class SignatureAiRequest(
    val domains: List<String>,
    val subject: String,
    val options: List<SignatureOption>,
)

/**
 * Suggests a signature with the AI provider. Implemented in the AI module, which owns the consent and the spending
 * cap.
 */
interface SignatureAiSuggester {
    suspend fun hasConsent(accountId: String): Boolean

    suspend fun grantConsent(accountId: String)

    /** The suggested option, or `null` when the AI failed or answered something unexpected. */
    suspend fun suggest(accountId: String, request: SignatureAiRequest): SignatureOption?
}
