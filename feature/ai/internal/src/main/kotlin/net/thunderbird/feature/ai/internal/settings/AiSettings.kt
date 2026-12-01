package net.thunderbird.feature.ai.internal.settings

internal data class AiSettings(
    val isEnabled: Boolean = false,
    val isThreadSummaryEnabled: Boolean = true,
    val quickRepliesEnabled: Boolean = true,
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val apiKey: String = "",
    val telegramEnabled: Boolean = true,
    val telegramBotToken: String = "",
    val telegramChatId: String = "",
    val monthlyLimitUsd: Double = 0.0,
) {
    val isComplete: Boolean
        get() = isBaseUrlValid(baseUrl) && model.isNotBlank() && apiKey.isNotBlank()

    /** A limit of zero or less means no monthly spending cap. */
    val hasMonthlyLimit: Boolean
        get() = monthlyLimitUsd > 0.0

    val isTelegramActive: Boolean
        get() = telegramEnabled && telegramBotToken.isNotBlank() && telegramChatId.isNotBlank()

    companion object {
        const val DEFAULT_BASE_URL = "https://openrouter.ai/api/v1"
        const val DEFAULT_MODEL = "openrouter/auto"

        private const val HTTPS_PREFIX = "https://"
        private const val HTTP_PREFIX = "http://"
        private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")

        /**
         * The API key travels in a request header, so plain HTTP is only accepted for a provider running on the
         * device itself.
         */
        fun isBaseUrlValid(baseUrl: String): Boolean {
            val url = baseUrl.trim()
            return when {
                url.startsWith(HTTPS_PREFIX) -> url.length > HTTPS_PREFIX.length

                url.startsWith(HTTP_PREFIX) -> {
                    url.removePrefix(HTTP_PREFIX).substringBefore('/').substringBefore(':') in LOCAL_HOSTS
                }

                else -> false
            }
        }
    }
}
