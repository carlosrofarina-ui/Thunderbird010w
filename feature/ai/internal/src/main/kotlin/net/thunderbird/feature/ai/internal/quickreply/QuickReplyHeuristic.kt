package net.thunderbird.feature.ai.internal.quickreply

/**
 * Decides locally whether a message looks like it asks for an answer. This avoids spending a provider request on
 * newsletters, receipts and other messages that nobody would reply to.
 */
internal object QuickReplyHeuristic {
    private val AUTOMATED_SENDER_MARKERS = listOf(
        "no-reply",
        "noreply",
        "do-not-reply",
        "mailer-daemon",
        "newsletter",
        "bounce",
    )

    private val REQUEST_MARKERS = listOf(
        "por favor",
        "poderia",
        "consegue",
        "confirme",
        "confirma",
        "envie",
        "responda",
        "preciso",
        "gostaria",
        "aguardo",
        "favor",
        "please",
        "could you",
        "can you",
        "would you",
        "let me know",
        "send me",
        "reply",
        "rsvp",
    )

    fun shouldSuggest(
        subject: String?,
        text: String,
        senderAddress: String?,
        selfAddresses: List<String>,
    ): Boolean {
        val sender = senderAddress?.trim().orEmpty()
        val content = buildString {
            if (!subject.isNullOrBlank()) append(subject).append('\n')
            append(text)
        }.lowercase()

        return text.isNotBlank() &&
            selfAddresses.none { it.equals(sender, ignoreCase = true) } &&
            AUTOMATED_SENDER_MARKERS.none { sender.contains(it, ignoreCase = true) } &&
            (content.contains('?') || REQUEST_MARKERS.any { content.contains(it) })
    }
}
