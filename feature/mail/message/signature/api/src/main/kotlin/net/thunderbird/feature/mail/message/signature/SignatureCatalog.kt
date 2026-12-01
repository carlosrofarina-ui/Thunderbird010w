package net.thunderbird.feature.mail.message.signature

/**
 * Signatures, rules and defaults of one account.
 *
 * @param newMessageSignatureId Default for a new message. `null` means "use the identity's migrated signature".
 * @param replySignatureId Default for a reply or forward. Usually the short signature.
 * @param aiSuggestEnabled The user opted in to an AI suggestion when no rule matches.
 * @param migratedIdentityEmails Identities whose current signature was already copied into [signatures].
 */
data class SignatureCatalog(
    val signatures: List<Signature> = emptyList(),
    val rules: List<SignatureRule> = emptyList(),
    val newMessageSignatureId: String? = null,
    val replySignatureId: String? = null,
    val aiSuggestEnabled: Boolean = false,
    val migratedIdentityEmails: Set<String> = emptySet(),
)

/** One signature of an account as it exists in the account settings today. */
data class SignatureIdentity(
    val email: String,
    val signature: String?,
    val isHtml: Boolean,
    val isUsed: Boolean = true,
)

/** An account and its identities, as needed to migrate the current signatures. */
data class SignatureAccount(
    val id: String,
    val name: String,
    val identities: List<SignatureIdentity>,
)
