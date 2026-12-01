package net.thunderbird.feature.ai.internal.signature

import net.thunderbird.feature.mail.message.signature.SignatureOption

/**
 * Reads the signature the model chose. It accepts the id or the name (with or without a code block) and never invents
 * an option that was not offered.
 */
internal object SignatureSuggestionParser {
    private val CODE_FENCE = Regex("```[a-zA-Z]*")

    @Suppress("ReturnCount")
    fun parse(response: String, options: List<SignatureOption>): SignatureOption? {
        if (options.isEmpty()) return null
        val text = response.replace(CODE_FENCE, " ").lowercase()

        options.firstOrNull { it.id.isNotBlank() && containsToken(text, it.id) }?.let { return it }

        return options
            .filter { it.name.isNotBlank() }
            .sortedByDescending { it.name.length }
            .firstOrNull { text.contains(it.name.lowercase()) }
    }

    /** Avoids matching a one-letter id inside an ordinary word. */
    private fun containsToken(text: String, token: String): Boolean {
        val escaped = Regex.escape(token.lowercase())
        return Regex("(?<![a-z0-9])$escaped(?![a-z0-9])").containsMatchIn(text)
    }
}
