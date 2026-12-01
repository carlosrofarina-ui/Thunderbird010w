package net.thunderbird.feature.mail.message.signature

/**
 * Entry point used by the composer. It migrates the current identity signatures once and resolves the signature for
 * the message being written.
 */
interface SignatureComposer {
    /** Copies the current signatures of [identities] into the account catalog. Safe to call repeatedly. */
    fun prepare(accountId: String, identities: List<SignatureIdentity>)

    fun catalog(accountId: String): SignatureCatalog

    fun resolve(
        accountId: String,
        identityEmail: String?,
        isReply: Boolean,
        recipients: List<String>,
        subject: String,
    ): SignatureResolution

    /** True when the account opted in, gave consent and has more than one signature to choose from. */
    fun canSuggest(accountId: String): Boolean

    /**
     * Asks the AI for a suggestion in the background. [onResult] is called on the calling thread scope of the
     * implementation; callers must marshal it to the UI thread. It is only called when a rule did not match.
     */
    fun requestSuggestion(
        accountId: String,
        identityEmail: String?,
        isReply: Boolean,
        recipients: List<String>,
        subject: String,
        onResult: (SignatureResolution) -> Unit,
    )
}
