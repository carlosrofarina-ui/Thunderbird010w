package net.thunderbird.feature.ai.internal.usage

import kotlin.math.ceil
import net.thunderbird.feature.ai.AiPurpose

/**
 * What the provider reported about a call, when it reported anything.
 */
internal data class AiProviderUsage(
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val costUsd: Double? = null,
)

internal interface AiUsageRecorder {
    suspend fun record(
        purpose: AiPurpose,
        model: String,
        promptText: String,
        completionText: String,
        usage: AiProviderUsage?,
    )
}

internal object NoOpAiUsageRecorder : AiUsageRecorder {
    override suspend fun record(
        purpose: AiPurpose,
        model: String,
        promptText: String,
        completionText: String,
        usage: AiProviderUsage?,
    ) = Unit
}

internal class DefaultAiUsageRecorder(
    private val repository: AiUsageRepository,
    private val priceTable: AiPriceTable = AiPriceTable(),
    private val isEnabled: () -> Boolean = { true },
    private val clock: () -> Long = System::currentTimeMillis,
) : AiUsageRecorder {

    override suspend fun record(
        purpose: AiPurpose,
        model: String,
        promptText: String,
        completionText: String,
        usage: AiProviderUsage?,
    ) {
        if (!isEnabled()) return

        val inputTokens = usage?.promptTokens ?: estimateTokens(promptText)
        val outputTokens = usage?.completionTokens ?: estimateTokens(completionText)
        val providerCost = usage?.costUsd
        val costUsd = providerCost ?: priceTable.estimateCostUsd(model, inputTokens, outputTokens)

        repository.record(
            AiUsageEntry(
                timestampMillis = clock(),
                purpose = purpose,
                model = model,
                inputTokens = inputTokens,
                outputTokens = outputTokens,
                costUsd = costUsd,
                estimated = providerCost == null,
            ),
        )
    }

    private fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        // Roughly four characters per token, as the app cannot run the provider's tokenizer locally.
        return ceil(text.length / CHARS_PER_TOKEN).toInt()
    }

    private companion object {
        const val CHARS_PER_TOKEN = 4.0
    }
}
