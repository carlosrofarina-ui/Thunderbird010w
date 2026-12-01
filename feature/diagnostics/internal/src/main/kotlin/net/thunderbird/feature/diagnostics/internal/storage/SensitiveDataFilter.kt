package net.thunderbird.feature.diagnostics.internal.storage

/**
 * Removes the data that must never leave the device through the diagnostics report.
 *
 * The recorded text comes from exception messages and stack traces, so it should not contain message content. Still,
 * a message or a URL may carry an address, a token or a key, so every entry passes through this filter before it is
 * stored and again before the report is exported.
 */
internal object SensitiveDataFilter {
    private const val MAX_LINE_LENGTH = 200

    private val BEARER_TOKEN = Regex("(?i)bearer\\s+[A-Za-z0-9._~+/=-]{8,}")
    private val KEY_VALUE = Regex("(?i)(api[_-]?key|token|secret|password|chat[_-]?id)\\s*[=:]\\s*[^\\s&\"']+")
    private val PROVIDER_KEY = Regex("\\bsk-[A-Za-z0-9_-]{10,}")
    private val URL_CREDENTIALS = Regex("(?i)(https?://)[^/\\s:@]+:[^/\\s@]+@")
    private val EMAIL_ADDRESS = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val LONG_TOKEN = Regex("\\b[A-Za-z0-9_-]{40,}\\b")

    fun sanitize(text: String): String {
        var result = text
        result = result.replace(BEARER_TOKEN, "Bearer [redacted]")
        result = result.replace(KEY_VALUE) { match -> "${match.groupValues[1]}=[redacted]" }
        result = result.replace(PROVIDER_KEY, "[api-key]")
        result = result.replace(URL_CREDENTIALS) { match -> "${match.groupValues[1]}[redacted]@" }
        result = result.replace(EMAIL_ADDRESS, "[email]")
        result = result.replace(LONG_TOKEN, "[token]")
        return result
    }

    fun firstLine(text: String, fallback: String): String {
        val line = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: fallback
        return line.take(MAX_LINE_LENGTH)
    }
}
