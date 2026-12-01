package net.thunderbird.feature.ai.internal.usage

import kotlinx.serialization.Serializable
import net.thunderbird.feature.ai.AiPurpose

/**
 * One call made to the AI provider. It never contains message text, addresses or the API key.
 */
@Serializable
internal data class AiUsageEntry(
    val timestampMillis: Long,
    val purpose: AiPurpose,
    val model: String,
    val inputTokens: Int,
    val outputTokens: Int,
    val costUsd: Double,
    val estimated: Boolean,
)

internal data class AiUsagePurposeTotal(
    val purpose: AiPurpose,
    val costUsd: Double,
    val calls: Int,
)

internal data class AiUsageDayTotal(
    val epochDay: Long,
    val costUsd: Double,
)

internal data class AiUsageTotals(
    val totalUsd: Double = 0.0,
    val byPurpose: List<AiUsagePurposeTotal> = emptyList(),
    val byDay: List<AiUsageDayTotal> = emptyList(),
)
