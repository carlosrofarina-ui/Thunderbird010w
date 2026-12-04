package net.thunderbird.feature.ai.internal.contact

/** What the panel can tell about a contact from the address alone. */
internal object ContactIdentity {
    private val FREE_PROVIDERS = setOf(
        "gmail.com", "googlemail.com", "outlook.com", "hotmail.com", "live.com", "msn.com", "yahoo.com",
        "yahoo.com.br", "icloud.com", "me.com", "aol.com", "proton.me", "protonmail.com", "uol.com.br",
        "bol.com.br", "terra.com.br", "ig.com.br", "globo.com",
    )

    /** The domain of the address, which stands for the company; `null` for free mail providers or no domain. */
    fun company(address: String): String? {
        val domain = address.substringAfterLast('@', "").trim().lowercase()
        return domain.takeIf { it.contains('.') && it !in FREE_PROVIDERS }
    }

    fun initial(displayName: String, address: String): String =
        displayName.trim().ifEmpty { address.trim() }.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"

    enum class Unit { Minutes, Hours, Days }

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    /** The duration in its largest whole unit, rounded down; under a minute counts as 1 minute. */
    fun durationParts(millis: Long): Pair<Int, Unit> = when {
        millis >= DAY -> (millis / DAY).toInt() to Unit.Days
        millis >= HOUR -> (millis / HOUR).toInt() to Unit.Hours
        else -> (millis / MINUTE).toInt().coerceAtLeast(1) to Unit.Minutes
    }
}
