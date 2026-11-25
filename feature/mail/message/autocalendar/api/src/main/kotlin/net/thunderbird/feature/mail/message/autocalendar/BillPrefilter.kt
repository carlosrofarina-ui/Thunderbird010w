package net.thunderbird.feature.mail.message.autocalendar

import java.text.Normalizer

/**
 * What the pre-filter looks at. Only the header data and the preview that the message list already has; nothing is
 * downloaded for this.
 */
data class BillPrefilterInput(
    val senderName: String,
    val senderEmail: String,
    val subject: String,
    val preview: String,
)

enum class BillPrefilterReason {
    /** The sender is on the ignored list. */
    IgnoredSender,

    /** The sender is on the allowed list and the text has at least one bill keyword. */
    AllowedSender,

    /** The keywords alone reach the score threshold. */
    Keywords,

    /** Not enough signals; the message is not worth an AI call. */
    NotABill,
}

data class BillPrefilterResult(
    val isCandidate: Boolean,
    val reason: BillPrefilterReason,
    val score: Int,
)

/**
 * Cheap local check that decides whether a message may be a bill or an invoice, so only those are sent to the AI.
 *
 * Text is compared without accents and case. Each keyword adds its weight once. A message passes with
 * [KEYWORD_THRESHOLD] points, or with [ALLOWED_SENDER_THRESHOLD] points when the sender is on the allowed list. One
 * weak word such as "fatura" alone (typical of marketing) does not pass.
 *
 * @param allowedSenders Addresses or domains, already lowercase (see [AutoCalendarSettings.sanitized]).
 * @param ignoredSenders Same format; wins over everything else.
 */
class BillPrefilter(
    private val allowedSenders: Set<String> = emptySet(),
    private val ignoredSenders: Set<String> = emptySet(),
) {

    fun evaluate(input: BillPrefilterInput): BillPrefilterResult {
        val email = input.senderEmail.trim().lowercase()
        return if (matchesSender(email, ignoredSenders)) {
            BillPrefilterResult(isCandidate = false, reason = BillPrefilterReason.IgnoredSender, score = 0)
        } else {
            evaluateText(input, allowed = matchesSender(email, allowedSenders))
        }
    }

    private fun evaluateText(input: BillPrefilterInput, allowed: Boolean): BillPrefilterResult {
        val text = normalize("${input.subject} ${input.preview}")
        val score = KEYWORDS.filter { (term, _) -> text.contains(term) }.sumOf { (_, weight) -> weight }
        return when {
            allowed && score >= ALLOWED_SENDER_THRESHOLD ->
                BillPrefilterResult(true, BillPrefilterReason.AllowedSender, score)

            score >= KEYWORD_THRESHOLD -> BillPrefilterResult(true, BillPrefilterReason.Keywords, score)
            else -> BillPrefilterResult(false, BillPrefilterReason.NotABill, score)
        }
    }

    companion object {
        const val KEYWORD_THRESHOLD = 3
        const val ALLOWED_SENDER_THRESHOLD = 2

        private const val STRONG = 3
        private const val MEDIUM = 2

        /** Normalized terms (no accents, lowercase) with their weights. */
        private val KEYWORDS: List<Pair<String, Int>> = listOf(
            "boleto" to STRONG,
            "linha digitavel" to STRONG,
            "codigo de barras" to STRONG,
            "valor a pagar" to STRONG,
            "total a pagar" to STRONG,
            "pix copia e cola" to STRONG,
            "vencimento" to MEDIUM,
            "vence em" to MEDIUM,
            "vence hoje" to MEDIUM,
            "vence amanha" to MEDIUM,
            "pague ate" to MEDIUM,
            "fatura" to MEDIUM,
            "2a via" to MEDIUM,
            "conta de luz" to MEDIUM,
            "conta de agua" to MEDIUM,
            "conta de gas" to MEDIUM,
            "conta de telefone" to MEDIUM,
            "conta de internet" to MEDIUM,
            "conta de energia" to MEDIUM,
        )

        private val MARKS = Regex("\\p{M}+")
        private val WHITESPACE = Regex("\\s+")

        /** Lowercase, without accents (the feminine ordinal in "2ª via" becomes "a") and with single spaces. */
        internal fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKD)
            .replace(MARKS, "")
            .lowercase()
            .replace(WHITESPACE, " ")

        /**
         * A rule with `@` is an exact address. Without it, it is a domain: the address ends with `@rule` or with
         * `.rule` (a subdomain). A leading `@` is ignored.
         */
        internal fun matchesSender(email: String, rules: Set<String>): Boolean = email.isNotEmpty() &&
            rules.any { rule -> matchesRule(email, rule.trim().lowercase().removePrefix("@")) }

        private fun matchesRule(email: String, rule: String): Boolean = when {
            rule.isEmpty() -> false
            rule.contains('@') -> email == rule
            else -> email.endsWith("@$rule") || email.endsWith(".$rule")
        }
    }
}
