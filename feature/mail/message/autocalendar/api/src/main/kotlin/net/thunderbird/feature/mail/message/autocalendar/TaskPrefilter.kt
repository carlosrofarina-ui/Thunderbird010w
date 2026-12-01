package net.thunderbird.feature.mail.message.autocalendar

/** What the task pre-filter looks at: only the header data and the preview that the message list already has. */
data class TaskPrefilterInput(
    val senderName: String,
    val senderEmail: String,
    val subject: String,
    val preview: String,
)

/**
 * Cheap local check that decides whether a message may contain a task or a to-do, in Portuguese and English, so only
 * those reach the AI.
 *
 * Text is compared without accents and case, and keywords only match as whole words. A message passes with
 * [KEYWORD_THRESHOLD] points, or with [ALLOWED_SENDER_THRESHOLD] points when the sender is on the allowed list.
 *
 * @param allowedSenders Addresses or domains, already lowercase.
 * @param ignoredSenders Same format; wins over everything else.
 */
class TaskPrefilter(
    private val allowedSenders: Set<String> = emptySet(),
    private val ignoredSenders: Set<String> = emptySet(),
) {

    fun evaluate(input: TaskPrefilterInput): BillPrefilterResult {
        val email = input.senderEmail.trim().lowercase()
        return if (BillPrefilter.matchesSender(email, ignoredSenders)) {
            BillPrefilterResult(isCandidate = false, reason = BillPrefilterReason.IgnoredSender, score = 0)
        } else {
            evaluateText(input, allowed = BillPrefilter.matchesSender(email, allowedSenders))
        }
    }

    private fun evaluateText(input: TaskPrefilterInput, allowed: Boolean): BillPrefilterResult {
        val text = BillPrefilter.normalize("${input.subject} ${input.preview}")
        val score = KEYWORDS.filter { (pattern, _) -> pattern.containsMatchIn(text) }.sumOf { (_, weight) -> weight }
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
        private const val WEAK = 1

        /** Whole words only (an optional plural "s" is allowed): "enviado" does not match "enviar". */
        private fun word(term: String) = Regex("(?<![a-z0-9])${Regex.escape(term)}s?(?![a-z0-9])")

        /** Normalized terms (no accents, lowercase) with their weights. */
        private val KEYWORDS: List<Pair<Regex, Int>> = listOf(
            "tarefa" to STRONG,
            "task" to STRONG,
            "action required" to STRONG,
            "preciso que" to STRONG,
            "need you to" to STRONG,
            "por favor" to MEDIUM,
            "please" to MEDIUM,
            "could you" to MEDIUM,
            "can you" to MEDIUM,
            "poderia" to MEDIUM,
            "envie" to MEDIUM,
            "enviar" to MEDIUM,
            "send" to MEDIUM,
            "review" to MEDIUM,
            "revisar" to MEDIUM,
            "revisao" to MEDIUM,
            "revise" to MEDIUM,
            "confirme" to MEDIUM,
            "confirm" to MEDIUM,
            "responda" to MEDIUM,
            "respond" to MEDIUM,
            "assinatura" to MEDIUM,
            "assinar" to MEDIUM,
            "pendente" to MEDIUM,
            "pending" to MEDIUM,
            "prazo" to MEDIUM,
            "deadline" to MEDIUM,
            "entregar" to MEDIUM,
            "deliver" to MEDIUM,
            "prepare" to MEDIUM,
            "preparar" to MEDIUM,
            "atualize" to MEDIUM,
            "update" to MEDIUM,
            "preencher" to MEDIUM,
            "fill" to MEDIUM,
            "veja" to WEAK,
            "check" to WEAK,
        ).map { (term, weight) -> word(term) to weight }
    }
}
