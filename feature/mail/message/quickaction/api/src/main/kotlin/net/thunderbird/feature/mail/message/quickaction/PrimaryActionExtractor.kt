package net.thunderbird.feature.mail.message.quickaction

import java.net.URI
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** The main call-to-action link of an automatic system e-mail, e.g. "View details". */
data class PrimaryAction(val label: String, val url: String)

/**
 * Finds the main button of a system e-mail (approvals, tickets, invoices) in its HTML. Pure and offline: nothing is
 * fetched and nothing is logged. Returns at most one https link, the best by score.
 */
object PrimaryActionExtractor {
    private const val MAX_HTML_CHARS = 600_000
    private const val MAX_URL_LENGTH = 2000
    private const val MAX_WORDS = 4
    private const val MAX_LABEL_CHARS = 40
    private const val MIN_SCORE = 3
    private const val SCORE_VERB = 3
    private const val SCORE_STYLE = 3
    private const val SCORE_ROLE = 4
    private const val SCORE_STYLE_WEAK = 1

    private val actionWords = setOf(
        "ver", "visualizar", "acessar", "acesse", "aprovar", "rejeitar", "abrir", "abra", "confirmar", "pagar",
        "detalhes", "responder", "revisar", "analisar", "conferir", "boleto", "fatura", "pedido", "chamado",
        "view", "open", "approve", "review", "confirm", "pay", "details", "access", "reject", "respond",
        "track", "download", "go", "check", "verify",
    )

    private val blockedWords = listOf(
        "unsubscribe", "descadastr", "cancelar inscri", "cancelar assinatura", "opt-out", "opt out", "privacy",
        "privacidade", "terms", "termos", "preferences", "preferências", "preferencias", "manage notifications",
        "facebook", "twitter", "linkedin", "instagram", "youtube", "whatsapp", "tiktok", "x.com",
    )

    private val blockedHosts = listOf(
        "facebook.com", "twitter.com", "x.com", "linkedin.com", "instagram.com", "youtube.com", "tiktok.com",
        "wa.me", "whatsapp.com",
    )

    fun extract(html: String?): PrimaryAction? {
        if (html.isNullOrBlank()) return null
        val document = Jsoup.parse(html.take(MAX_HTML_CHARS))
        var best: PrimaryAction? = null
        var bestScore = 0
        for (link in document.select("a[href]")) {
            val action = toAction(link) ?: continue
            val score = score(link, action.label)
            if (score >= MIN_SCORE && score > bestScore) {
                best = action
                bestScore = score
            }
        }
        return best
    }

    @Suppress("ReturnCount")
    private fun toAction(link: Element): PrimaryAction? {
        val url = link.attr("href").trim()
        if (url.length > MAX_URL_LENGTH || !url.startsWith("https://", ignoreCase = true)) return null
        val host = try {
            URI(url).host?.lowercase()
        } catch (expected: java.net.URISyntaxException) {
            null
        } ?: return null
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) return null

        val label = link.text().replace(Regex("\\s+"), " ").trim()
        if (label.isEmpty() || label.length > MAX_LABEL_CHARS) return null
        val lowerLabel = label.lowercase()
        val lowerUrl = url.lowercase()
        if (blockedWords.any { lowerLabel.contains(it) } ||
            listOf("unsubscribe", "optout", "opt-out", "descadastr", "privacy").any { lowerUrl.contains(it) }
        ) {
            return null
        }
        return PrimaryAction(label, url)
    }

    private fun score(link: Element, label: String): Int {
        var score = 0
        val words = label.lowercase().split(' ', '-', ':').map { it.trim('!', '.', '>', '»', '→') }
            .filter { it.isNotEmpty() }
        if (words.size in 1..MAX_WORDS && words.any { it in actionWords }) score += SCORE_VERB
        if (link.attr("role").equals("button", ignoreCase = true)) score += SCORE_ROLE
        val style = link.attr("style").lowercase().replace(" ", "")
        if (style.contains("background-color:") || style.contains("background:")) score += SCORE_STYLE
        if (style.contains("border-radius")) score += SCORE_STYLE_WEAK
        if (style.contains("padding")) score += SCORE_STYLE_WEAK
        if (style.contains("display:inline-block")) score += SCORE_STYLE_WEAK
        // The button label must be short; a long sentence with a styled link is not a button.
        if (words.size > MAX_WORDS) score -= SCORE_STYLE
        return score
    }
}
