package net.thunderbird.feature.mail.message.subscription

import java.net.URI

/**
 * Reads the RFC 2369 `List-Unsubscribe` and RFC 8058 `List-Unsubscribe-Post` headers.
 *
 * A one-click POST is only possible when the sender advertises it **and** provides an HTTPS URL. Otherwise a
 * `mailto:` URI is preferred, and a plain HTTPS page is the last resort.
 */
object ListUnsubscribeParser {
    private const val ONE_CLICK_VALUE = "List-Unsubscribe=One-Click"
    private const val ONE_CLICK_HEADER = "List-Unsubscribe-Post"
    private const val MAILTO_SCHEME = "mailto"
    private const val HTTPS_SCHEME = "https"

    private val ANGLE_BRACKET_PATTERN = Regex("<([^<>]+)>")

    fun parse(listUnsubscribe: List<String>, listUnsubscribePost: List<String>): UnsubscribeMethod? {
        val uris = listUnsubscribe.flatMap(::extractUris)
        if (uris.isEmpty()) {
            return null
        }

        val https = uris.firstOrNull { it.scheme == HTTPS_SCHEME }
        val mailto = uris.firstOrNull { it.scheme == MAILTO_SCHEME }
        val oneClick = https != null && hasOneClick(listUnsubscribePost)

        return when {
            oneClick -> UnsubscribeMethod.OneClick(https.toString())
            mailto != null -> UnsubscribeMethod.Mailto(mailto.toString())
            else -> https?.let { UnsubscribeMethod.Link(it.toString()) }
        }
    }

    private fun extractUris(headerValue: String): List<URI> {
        val candidates = ANGLE_BRACKET_PATTERN.findAll(headerValue)
            .map { it.groupValues[1].trim() }
            .toList()
            .ifEmpty { headerValue.split(',', ' ', '\t').map { it.trim() } }

        return candidates.mapNotNull(::toSafeUri)
    }

    private fun toSafeUri(raw: String): URI? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        return when (uri.scheme?.lowercase()) {
            MAILTO_SCHEME, HTTPS_SCHEME -> uri.takeIf { !it.isOpaque || it.scheme == MAILTO_SCHEME }
            else -> null
        }
    }

    private fun hasOneClick(listUnsubscribePost: List<String>): Boolean {
        return listUnsubscribePost.any { value ->
            value.substringAfter(ONE_CLICK_HEADER, missingDelimiterValue = value)
                .trim()
                .equals(ONE_CLICK_VALUE, ignoreCase = true)
        }
    }
}
