package net.thunderbird.feature.mail.message.subscription

/**
 * How a mailing list can be left, in order of preference defined by the headers of the message.
 */
sealed interface UnsubscribeMethod {
    /**
     * RFC 8058 one-click: an HTTPS POST with `List-Unsubscribe=One-Click`.
     */
    data class OneClick(val url: String) : UnsubscribeMethod

    /**
     * RFC 2369 `mailto:` URI. Subject and body, when present, come from the URI query.
     */
    data class Mailto(val uri: String) : UnsubscribeMethod

    /**
     * Plain HTTPS page that has to be opened in a browser.
     */
    data class Link(val url: String) : UnsubscribeMethod
}
