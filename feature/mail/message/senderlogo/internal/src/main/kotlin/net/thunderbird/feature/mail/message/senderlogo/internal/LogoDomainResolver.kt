package net.thunderbird.feature.mail.message.senderlogo.internal

/**
 * Maps a sender address to the domain whose website is asked for a logo.
 *
 * Only the registrable domain is used (`noreply@mail.example.com.br` → `example.com.br`), so a sender can't learn
 * when a message was displayed by using a unique subdomain per recipient, and one lookup serves the whole company.
 */
internal object LogoDomainResolver {

    @Suppress("ReturnCount")
    fun resolve(emailAddress: String): String? {
        val host = emailAddress.substringAfterLast('@', missingDelimiterValue = "")
            .trim()
            .trimEnd('.', '>')
            .lowercase()
        if (host.isEmpty() || !HOST_REGEX.matches(host)) return null

        val domain = registrableDomain(host) ?: return null
        return domain.takeUnless { it in FreeMailDomains.ALL }
    }

    @Suppress("ReturnCount")
    private fun registrableDomain(host: String): String? {
        val labels = host.split('.')
        if (labels.size < 2) return null

        val tld = labels.last()
        if (!tld.all { it in 'a'..'z' }) return null
        val secondLevel = labels[labels.size - 2]
        val keep = if (tld.length == 2 && secondLevel in COUNTRY_SECOND_LEVEL_LABELS && labels.size >= 3) 3 else 2
        if (labels.size < keep) return null

        return labels.takeLast(keep).joinToString(".")
    }

    private val HOST_REGEX = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

    /** Second-level labels used under country TLDs, e.g. `com.br`, `co.uk`, `org.pt`. */
    private val COUNTRY_SECOND_LEVEL_LABELS = setOf(
        "com", "net", "org", "gov", "edu", "mil", "co", "ac", "or", "ne", "go",
        "ind", "adv", "art", "eng", "med", "blog", "eti", "inf", "jus", "leg", "mp", "nom", "tur", "srv",
    )
}

internal object FreeMailDomains {
    val ALL = setOf(
        "gmail.com", "googlemail.com",
        "outlook.com", "outlook.com.br", "hotmail.com", "hotmail.com.br", "live.com", "msn.com",
        "yahoo.com", "yahoo.com.br", "ymail.com", "rocketmail.com",
        "icloud.com", "me.com", "mac.com",
        "aol.com", "proton.me", "protonmail.com", "pm.me",
        "gmx.com", "gmx.net", "mail.com", "zoho.com", "yandex.com", "tutanota.com", "tuta.io",
        "uol.com.br", "bol.com.br", "terra.com.br", "ig.com.br", "globo.com", "globomail.com", "r7.com",
    )
}
