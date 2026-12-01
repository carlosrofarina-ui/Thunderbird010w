package net.thunderbird.feature.ai.internal.rule

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

internal class FakeRuleAiTextGenerator(
    private val results: List<AiTextResult> = listOf(AiTextResult.Delta("{}"), AiTextResult.Completed),
) : AiTextGenerator {
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests += request
        return results.asFlow()
    }
}

internal class FakeRuleConsentRepository(
    private val granted: Boolean = true,
) : AiConsentRepository {
    override suspend fun hasConsent(accountId: String): Boolean = granted

    override suspend fun grantConsent(accountId: String) = Unit
}
