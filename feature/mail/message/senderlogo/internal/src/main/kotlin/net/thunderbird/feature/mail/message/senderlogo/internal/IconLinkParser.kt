package net.thunderbird.feature.mail.message.senderlogo.internal

/** An icon advertised by a web page through `<link rel="icon">` or `<link rel="apple-touch-icon">`. */
internal data class IconLink(
    val href: String,
    val size: Int,
    val isTouchIcon: Boolean,
)

/**
 * Extracts icon links from the HTML of a home page and orders them from most to least suitable for an avatar:
 * touch icons first (they are square and large), then the largest declared size. SVG icons are skipped because
 * Android can't decode them as bitmaps.
 */
internal object IconLinkParser {

    fun parse(html: String): List<IconLink> {
        return LINK_TAG.findAll(html)
            .mapNotNull { match -> toIconLink(match.value) }
            .sortedWith(compareByDescending<IconLink> { it.isTouchIcon }.thenByDescending { it.size })
            .distinctBy { it.href }
            .toList()
    }

    @Suppress("ReturnCount")
    private fun toIconLink(tag: String): IconLink? {
        val rel = attribute(tag, "rel")?.lowercase() ?: return null
        val relTokens = rel.split(WHITESPACE)
        val isTouchIcon = relTokens.any { it.startsWith("apple-touch-icon") }
        if (!isTouchIcon && "icon" !in relTokens) return null

        val href = attribute(tag, "href")?.trim()?.replace("&amp;", "&")
        if (href.isNullOrEmpty() || href.startsWith("data:")) return null

        val type = attribute(tag, "type")?.lowercase().orEmpty()
        if (type.contains("svg") || href.substringBefore('?').lowercase().endsWith(".svg")) return null

        return IconLink(href = href, size = declaredSize(tag, isTouchIcon), isTouchIcon = isTouchIcon)
    }

    private fun declaredSize(tag: String, isTouchIcon: Boolean): Int {
        val sizes = attribute(tag, "sizes")?.lowercase()
        val largest = sizes?.split(WHITESPACE)
            ?.mapNotNull { it.substringBefore('x').toIntOrNull() }
            ?.maxOrNull()
        return largest ?: if (isTouchIcon) DEFAULT_TOUCH_ICON_SIZE else 0
    }

    private fun attribute(tag: String, name: String): String? {
        val regex = Regex("""\s$name\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
        val match = regex.find(tag) ?: return null
        return match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }
    }

    private const val DEFAULT_TOUCH_ICON_SIZE = 180
    private val LINK_TAG = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val WHITESPACE = Regex("\\s+")
}
