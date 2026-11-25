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
 * Text is compared without accents and case, and keywords only match as whole words. Each keyword adds its weight
 * once. A message passes with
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
        val score = score(text)
        return when {
            allowed && score >= ALLOWED_SENDER_THRESHOLD ->
                BillPrefilterResult(true, BillPrefilterReason.AllowedSender, score)

            score >= KEYWORD_THRESHOLD -> BillPrefilterResult(true, BillPrefilterReason.Keywords, score)

            else -> BillPrefilterResult(false, BillPrefilterReason.NotABill, score)
        }
    }

    private fun score(text: String): Int {
        val base = KEYWORDS.filter { (pattern, _) -> pattern.containsMatchIn(text) }.sumOf { (_, weight) -> weight }
        // "Sua fatura fechou / chegou / está disponível": no other keyword needed.
        val invoiceReady = INVOICE_WORD.containsMatchIn(text) && INVOICE_READY.containsMatchIn(text)
        return base + if (invoiceReady) INVOICE_READY_BONUS else 0
    }

    companion object {
        const val KEYWORD_THRESHOLD = 3
        const val ALLOWED_SENDER_THRESHOLD = 2

        private const val STRONG = 3
        private const val MEDIUM = 2
        private const val WEAK = 1
        private const val INVOICE_READY_BONUS = 1

        /** Whole words only (an optional plural "s" is allowed): "faturamento" and "convence" do not match. */
        private fun word(term: String) = Regex("(?<![a-z0-9])${Regex.escape(term)}s?(?![a-z0-9])")

        private val INVOICE_WORD = word("fatura")
        private val INVOICE_READY = Regex("(?<![a-z0-9])(fechou|chegou|disponivel)(?![a-z0-9])")

        /** Normalized terms (no accents, lowercase) with their weights. */
        private val KEYWORDS: List<Pair<Regex, Int>> = listOf(
            "linha digitavel" to STRONG,
            "codigo de barras" to STRONG,
            "valor a pagar" to STRONG,
            "total a pagar" to STRONG,
            "pix copia e cola" to STRONG,
            "boleto" to MEDIUM,
            "vencimento" to MEDIUM,
            "vence em" to MEDIUM,
            "vence dia" to MEDIUM,
            "vence hoje" to MEDIUM,
            "vence amanha" to MEDIUM,
            "pague ate" to MEDIUM,
            "fatura" to MEDIUM,
            "cobranca" to MEDIUM,
            "mensalidade" to MEDIUM,
            "condominio" to MEDIUM,
            "iptu" to MEDIUM,
            "ipva" to MEDIUM,
            "2a via" to MEDIUM,
            "conta de luz" to MEDIUM,
            "conta de agua" to MEDIUM,
            "conta de gas" to MEDIUM,
            "conta de telefone" to MEDIUM,
            "conta de internet" to MEDIUM,
            "conta de energia" to MEDIUM,
            "pagamento" to WEAK,
        ).map { (term, weight) -> word(term) to weight }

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
