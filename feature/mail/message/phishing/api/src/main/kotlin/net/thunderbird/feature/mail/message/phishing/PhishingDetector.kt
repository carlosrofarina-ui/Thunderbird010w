package net.thunderbird.feature.mail.message.phishing

/** A sign of a possible scam found in a message. Carries only domains, never message content. */
sealed interface PhishingReason {
    /** Strong signs alone justify the alert; weak signs only count together (see [PhishingDetector.analyze]). */
    val isStrong: Boolean get() = true

    /** The sender's display name shows an address or domain ([shown]) that is not the real sender domain. */
    data class DisplayNameMismatch(val shown: String, val actual: String) : PhishingReason

    /** A link shows the domain [shown] but points to [actual]. */
    data class LinkTextMismatch(val shown: String, val actual: String) : PhishingReason {
        override val isStrong: Boolean get() = false
    }

    /** The Reply-To domain differs from the From domain. */
    data class ReplyToMismatch(val from: String, val replyTo: String) : PhishingReason {
        override val isStrong: Boolean get() = false
    }

    /** A link hides its real host behind a `user@host` part ([host] is the real host). */
    data class CredentialsLink(val host: String) : PhishingReason

    /** A link points to a numeric IP address. */
    data class IpAddressLink(val host: String) : PhishingReason

    /** A link points to a punycode (`xn--`) domain, often used for look-alike characters. */
    data class PunycodeLink(val host: String) : PhishingReason
}

/**
 * Local, heuristic detector for scam signs. Pure logic, no network and no AI.
 *
 * Strong signs (display name with another domain, `user@host` links, IP links, punycode links) trigger the alert
 * alone. Weak signs (Reply-To of another domain, link text showing another domain) are common in newsletters, so
 * they only trigger it together.
 */
object PhishingDetector {
    private const val MAX_LINKS = 200
    private const val SIMPLE_LABELS = 2
    private const val SUFFIX_LABELS = 3

    private val emailRegex = Regex("""[A-Za-z0-9._%+\-]+@([A-Za-z0-9\-]+(?:\.[A-Za-z0-9\-]+)+)""")
    private val domainRegex = Regex("""(?<![A-Za-z0-9@\-])((?:[A-Za-z0-9\-]+\.)+[A-Za-z]{2,})(?![A-Za-z0-9\-])""")
    private val anchorRegex = Regex(
        """<a\s[^>]*?href\s*=\s*(?:"([^"]*)"|'([^']*)')[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val tagRegex = Regex("""<[^>]*>""")
    private val ipv4Regex = Regex("""\d{1,3}(?:\.\d{1,3}){3}""")
    private val shownUrlRegex = Regex("""(?i)(?:https?://|www\.)\S+|[a-z0-9\-]+(?:\.[a-z0-9\-]+)+(?:/\S*)?""")

    /** Second-level suffixes that need three labels to form a registrable domain. */
    private val twoPartSuffixes = setOf(
        "com.br", "net.br", "org.br", "gov.br", "edu.br", "co.uk", "org.uk", "ac.uk", "gov.uk",
        "com.au", "net.au", "org.au", "co.jp", "co.nz", "co.za", "co.in", "com.mx", "com.ar",
        "com.pt", "com.cn", "com.tr", "com.co", "com.pe", "com.uy", "com.ve", "com.sg", "com.hk",
    )

    fun analyze(
        fromName: String?,
        fromAddress: String?,
        replyToAddresses: List<String>,
        html: String?,
    ): List<PhishingReason> {
        val reasons = LinkedHashSet<PhishingReason>()
        val senderDomain = fromAddress?.let(::domainOfAddress)

        if (senderDomain != null) {
            checkDisplayName(fromName, senderDomain)?.let { reasons += it }
            val replyDomain = replyToAddresses.mapNotNull(::domainOfAddress)
                .firstOrNull { registrableDomain(it) != registrableDomain(senderDomain) }
            if (replyDomain != null) reasons += PhishingReason.ReplyToMismatch(senderDomain, replyDomain)
        }
        if (!html.isNullOrEmpty()) checkLinks(html, reasons)
        return if (shouldAlert(reasons)) reasons.toList() else emptyList()
    }

    private fun shouldAlert(reasons: Collection<PhishingReason>): Boolean {
        if (reasons.any { it.isStrong }) return true
        val hasReplyTo = reasons.any { it is PhishingReason.ReplyToMismatch }
        val hasLinkText = reasons.any { it is PhishingReason.LinkTextMismatch }
        return hasReplyTo && hasLinkText
    }

    @Suppress("ReturnCount")
    private fun checkDisplayName(fromName: String?, senderDomain: String): PhishingReason? {
        if (fromName.isNullOrBlank()) return null
        val shown = emailRegex.find(fromName)?.groupValues?.get(1)
            ?: domainRegex.find(fromName)?.groupValues?.get(1)
            ?: return null
        val shownDomain = shown.lowercase()
        return if (registrableDomain(shownDomain) != registrableDomain(senderDomain)) {
            PhishingReason.DisplayNameMismatch(shownDomain, senderDomain)
        } else {
            null
        }
    }

    private fun checkLinks(html: String, reasons: MutableSet<PhishingReason>) {
        for (match in anchorRegex.findAll(html).take(MAX_LINKS)) {
            val href = decodeEntities(match.groupValues[1].ifEmpty { match.groupValues[2] }).trim()
            val realHost = hostOfUrl(href) ?: continue
            if (hasCredentials(href)) reasons += PhishingReason.CredentialsLink(realHost)
            if (isIp(realHost)) reasons += PhishingReason.IpAddressLink(realHost)
            if (realHost.split('.').any { it.startsWith("xn--") }) reasons += PhishingReason.PunycodeLink(realHost)

            val text = decodeEntities(match.groupValues[3].replace(tagRegex, "")).trim()
            val shownHost = if (shownUrlRegex.matches(text)) hostOfUrl(text) else null
            if (shownHost != null && isDifferentSite(shownHost, realHost)) {
                reasons += PhishingReason.LinkTextMismatch(shownHost, realHost)
            }
        }
    }

    private fun hasCredentials(url: String): Boolean {
        val rest = url.trim().lowercase().substringAfter("://", "")
        return rest.substringBefore('/').substringBefore('?').substringBefore('#').contains('@')
    }

    private fun isDifferentSite(shownHost: String, realHost: String): Boolean {
        if (isIp(shownHost) || isIp(realHost)) return false
        return registrableDomain(shownHost) != registrableDomain(realHost)
    }

    /** Host of an http(s) URL (or of a bare domain/`www.` text), lowercased, without port or credentials. */
    internal fun hostOfUrl(url: String): String? {
        val lower = url.trim().lowercase()
        val withoutScheme = when {
            lower.startsWith("http://") -> lower.removePrefix("http://")
            lower.startsWith("https://") -> lower.removePrefix("https://")
            lower.contains("://") || lower.startsWith("mailto:") || lower.startsWith("tel:") -> return null
            else -> lower
        }
        var authority = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        authority = authority.substringAfterLast('@')
        authority = if (authority.startsWith("[")) {
            authority.substringBefore(']').removePrefix("[")
        } else {
            authority.substringBefore(':')
        }
        authority = authority.trimEnd('.')
        return authority.ifEmpty { null }
    }

    private fun isIp(host: String): Boolean = ipv4Regex.matches(host) || host.contains(':')

    internal fun domainOfAddress(address: String): String? {
        val domain = address.substringAfterLast('@', "").trim().trimEnd('>').lowercase()
        return domain.ifEmpty { null }
    }

    /** Simple registrable domain: last two labels, or three when the suffix is in [twoPartSuffixes]. */
    internal fun registrableDomain(host: String): String {
        val labels = host.lowercase().trimEnd('.').split('.').filter { it.isNotEmpty() }
        if (labels.size <= SIMPLE_LABELS) return labels.joinToString(".")
        val lastTwo = labels.takeLast(SIMPLE_LABELS).joinToString(".")
        return if (lastTwo in twoPartSuffixes) labels.takeLast(SUFFIX_LABELS).joinToString(".") else lastTwo
    }

    private fun decodeEntities(text: String): String {
        return text.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
    }
}
