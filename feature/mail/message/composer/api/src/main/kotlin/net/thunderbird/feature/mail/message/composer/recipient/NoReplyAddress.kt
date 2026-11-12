package net.thunderbird.feature.mail.message.composer.recipient

/**
 * Recognizes addresses of mailboxes that nobody reads, such as `no-reply@example.com`.
 */
object NoReplyAddress {
    private val NO_REPLY_LOCAL_PARTS = listOf(
        "noreply",
        "donotreply",
        "naoresponda",
        "naoresponder",
        "nãoresponda",
        "nãoresponder",
    )

    /**
     * @return `true` when the part before `@`, ignoring case and the separators `-`, `_` and `.`, starts with one of
     * the known no-reply names, e.g. `no-reply`, `no_reply+billing`, `Do.Not.Reply` or `nao-responda`.
     */
    @JvmStatic
    fun isNoReply(address: String?): Boolean {
        val localPart = address?.substringBefore('@', missingDelimiterValue = "")?.lowercase() ?: return false
        val normalized = localPart.filterNot { it == '-' || it == '_' || it == '.' }
        return NO_REPLY_LOCAL_PARTS.any { normalized.startsWith(it) }
    }

    /**
     * @return the first address in [addresses] that is a no-reply address, or `null` when there is none.
     */
    @JvmStatic
    fun findNoReply(addresses: List<String?>): String? = addresses.firstOrNull { isNoReply(it) }
}
