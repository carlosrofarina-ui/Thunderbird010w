package net.thunderbird.feature.ai.internal.usage

/**
 * Price of one model in US dollars per million tokens.
 */
internal data class AiPrice(
    val modelPrefix: String,
    val inputPerMillion: Double,
    val outputPerMillion: Double,
)

/**
 * Estimates the cost of a call when the provider does not send its own `usage.cost`.
 *
 * The default entries are approximate OpenRouter list prices. A deployment can replace the table through dependency
 * injection without touching the recorder.
 */
internal class AiPriceTable(
    private val entries: List<AiPrice> = DEFAULT_ENTRIES,
    private val fallback: AiPrice = FALLBACK,
) {

    fun priceFor(model: String): AiPrice {
        return entries
            .filter { model.contains(it.modelPrefix, ignoreCase = true) }
            .maxByOrNull { it.modelPrefix.length }
            ?: fallback
    }

    fun estimateCostUsd(model: String, inputTokens: Int, outputTokens: Int): Double {
        val price = priceFor(model)
        return inputTokens / TOKENS_PER_MILLION * price.inputPerMillion +
            outputTokens / TOKENS_PER_MILLION * price.outputPerMillion
    }

    companion object {
        private const val TOKENS_PER_MILLION = 1_000_000.0

        val DEFAULT_ENTRIES: List<AiPrice> = listOf(
            AiPrice("openai/gpt-4o-mini", inputPerMillion = 0.15, outputPerMillion = 0.60),
            AiPrice("openai/gpt-4o", inputPerMillion = 2.50, outputPerMillion = 10.00),
            AiPrice("anthropic/claude-3.5-sonnet", inputPerMillion = 3.00, outputPerMillion = 15.00),
            AiPrice("google/gemini-2.0-flash", inputPerMillion = 0.10, outputPerMillion = 0.40),
            AiPrice("openrouter/auto", inputPerMillion = 1.00, outputPerMillion = 3.00),
        )

        val FALLBACK = AiPrice(modelPrefix = "", inputPerMillion = 1.00, outputPerMillion = 3.00)
    }
}
