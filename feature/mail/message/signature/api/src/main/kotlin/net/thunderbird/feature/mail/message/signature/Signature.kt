package net.thunderbird.feature.mail.message.signature

/**
 * A named signature the user can pick while writing a message.
 *
 * @param sourceIdentityEmail When the signature came from [SignatureIdentity] during migration, the identity it
 * belongs to. It lets the composer keep using the signature of the identity the user is sending from.
 */
data class Signature(
    val id: String,
    val name: String,
    val body: String,
    val isHtml: Boolean = false,
    val sourceIdentityEmail: String? = null,
)

/** Sends every message to [domain] (or its subdomains) with [signatureId]. */
data class SignatureRule(
    val id: String,
    val domain: String,
    val signatureId: String,
)
