package net.thunderbird.feature.mail.message.signature

/** What the composer is writing, used to choose the signature. */
data class SignatureRequest(
    val isReply: Boolean,
    val identityEmail: String?,
    val recipients: List<String>,
    val subject: String,
)

/** Why the resolver picked the signature. */
enum class SignatureSource {
    /** A rule matched the domain of a recipient. */
    DomainRule,

    /** The short signature configured for replies and forwards. */
    ReplyDefault,

    /** The signature configured for a new message. */
    NewMessageDefault,

    /** The signature migrated from the identity the user is sending from. */
    IdentityDefault,

    /** The AI picked a signature because no rule matched. */
    AiSuggestion,

    /** The user picked a signature in the composer chip. */
    Manual,
}

sealed interface SignatureResolution {
    data class Resolved(val signature: Signature, val source: SignatureSource) : SignatureResolution

    data object None : SignatureResolution
}

/**
 * Chooses the signature without AI.
 *
 * Order: domain rule, default for replies/forwards (or for a new message), signature of the identity in use. A domain
 * rule is the most specific context and applies to replies too.
 */
object SignatureResolver {

    @Suppress("ReturnCount")
    fun resolve(catalog: SignatureCatalog, request: SignatureRequest): SignatureResolution {
        val byId = catalog.signatures.associateBy { it.id }

        if (request.recipients.isNotEmpty()) {
            for (rule in catalog.rules) {
                val signature = byId[rule.signatureId] ?: continue
                if (request.recipients.any { matchesDomain(rule.domain, it) }) {
                    return SignatureResolution.Resolved(signature, SignatureSource.DomainRule)
                }
            }
        }

        val defaultId = if (request.isReply) catalog.replySignatureId else catalog.newMessageSignatureId
        byId[defaultId]?.let { signature ->
            val source = if (request.isReply) SignatureSource.ReplyDefault else SignatureSource.NewMessageDefault
            return SignatureResolution.Resolved(signature, source)
        }

        val identityEmail = request.identityEmail?.trim()?.lowercase().orEmpty()
        if (identityEmail.isNotEmpty()) {
            catalog.signatures
                .firstOrNull { it.sourceIdentityEmail?.trim()?.lowercase() == identityEmail }
                ?.let { return SignatureResolution.Resolved(it, SignatureSource.IdentityDefault) }
        }

        return SignatureResolution.None
    }

    /** True when [recipientAddress] belongs to [ruleDomain] or to one of its subdomains. */
    @Suppress("ReturnCount")
    fun matchesDomain(ruleDomain: String, recipientAddress: String): Boolean {
        val rule = normalizeDomain(ruleDomain) ?: return false
        val recipient = domainOf(recipientAddress) ?: return false
        return recipient == rule || recipient.endsWith(".$rule")
    }

    /** The domain part of [address], lowercased, or `null` when there is none. */
    @Suppress("ReturnCount")
    fun domainOf(address: String): String? {
        val trimmed = address.trim()
        if (trimmed.startsWith("@")) {
            return normalizeDomain(trimmed.substring(1))
        }
        val at = trimmed.lastIndexOf('@')
        if (at <= 0 || at == trimmed.lastIndex) return null
        return normalizeDomain(trimmed.substring(at + 1))
    }

    /** Turns `@Empresa.com.br` or ` empresa.com.br. ` into `empresa.com.br`; rejects malformed input. */
    @Suppress("ReturnCount")
    fun normalizeDomain(raw: String): String? {
        val value = raw.trim().trimStart('@').trimEnd('.').lowercase()
        if (value.isEmpty() || !value.contains('.')) return null
        if (!value.matches(DOMAIN_PATTERN)) return null
        return value
    }

    private val DOMAIN_PATTERN = Regex("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+")
}
