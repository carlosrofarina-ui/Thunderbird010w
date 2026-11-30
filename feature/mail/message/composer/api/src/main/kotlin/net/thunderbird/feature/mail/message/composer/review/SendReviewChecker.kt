package net.thunderbird.feature.mail.message.composer.review

import java.text.Normalizer

/**
 * Local, heuristic review of a message right before sending. No network and no AI.
 */
object SendReviewChecker {
    enum class Issue { FORGOTTEN_ATTACHMENT, EMPTY_SUBJECT, EMPTY_BODY }

    private val ATTACHMENT_WORDS = Regex(
        "\\b(anexo|anexos|anexa|anexada|anexadas|anexado|anexados|attached|attachment|attachments|enclosed|" +
            "enclosure|enclosures)\\b",
    )
    private val QUOTE_HEADER = Regex("^(on .+ wrote:|em .+ escreveu:|-+ ?(original message|mensagem original) ?-+)$")

    /**
     * @param body only what the user typed, the quoted original may be included and is ignored
     */
    @JvmStatic
    fun review(subject: String?, body: String?, hasAttachments: Boolean): List<Issue> {
        val typed = typedText(body)
        val issues = mutableListOf<Issue>()
        if (subject.isNullOrBlank()) issues += Issue.EMPTY_SUBJECT
        if (typed.isBlank()) issues += Issue.EMPTY_BODY
        if (!hasAttachments && mentionsAttachment(typed)) issues += Issue.FORGOTTEN_ATTACHMENT
        return issues
    }

    /** Drops the quoted part: from a "wrote:" header on, and any line starting with `>`. */
    internal fun typedText(body: String?): String {
        if (body == null) return ""
        val result = StringBuilder()
        for (line in body.lines()) {
            val trimmed = line.trim()
            if (QUOTE_HEADER.matches(trimmed.lowercase())) break
            if (trimmed.startsWith(">")) continue
            result.append(line).append('\n')
        }
        return result.toString()
    }

    internal fun mentionsAttachment(text: String): Boolean {
        val normalized = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return ATTACHMENT_WORDS.containsMatchIn(normalized)
    }
}
