package net.thunderbird.feature.mail.message.signature

/** How the identity passed to the message builder must describe the chosen signature. */
data class SignatureSendState(
    val useSignature: Boolean,
    val isHtml: Boolean,
)

/**
 * Decides the signature fields of the `K9-Identity` header. Without the feature the identity keeps its own fields.
 */
object SignatureSendIdentity {
    fun apply(resolution: SignatureResolution): SignatureSendState = when (resolution) {
        is SignatureResolution.Resolved -> SignatureSendState(
            useSignature = true,
            isHtml = resolution.signature.isHtml,
        )

        SignatureResolution.None -> SignatureSendState(useSignature = false, isHtml = false)
    }
}
