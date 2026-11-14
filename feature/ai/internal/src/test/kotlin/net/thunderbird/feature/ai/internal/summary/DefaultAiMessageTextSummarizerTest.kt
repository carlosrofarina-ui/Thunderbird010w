package net.thunderbird.feature.ai.internal.summary

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import kotlin.test.Test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiSummaryResult
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings

class DefaultAiMessageTextSummarizerTest {

    private val generator = RecordingTextGenerator()
    private val consent = InMemoryConsentRepository()

    @Test
    fun `should return the generated summary when configured and consented`() = runTest {
        consent.grantConsent("account-1")

        val result = createTestSubject().summarize("account-1", "Budget", "Please approve the budget.")

        assertThat(result).isEqualTo(AiSummaryResult.Success("• Approve budget"))
        assertThat(generator.requests).hasSize(1)
    }

    @Test
    fun `should not send anything without consent`() = runTest {
        val result = createTestSubject().summarize("account-1", "Budget", "Please approve the budget.")

        assertThat(result).isEqualTo(AiSummaryResult.NoConsent)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should report missing settings`() = runTest {
        consent.grantConsent("account-1")

        val result = createTestSubject(settings = AiSettings()).summarize("account-1", null, "text")

        assertThat(result).isEqualTo(AiSummaryResult.NotConfigured)
    }

    @Test
    fun `should report provider failures`() = runTest {
        consent.grantConsent("account-1")
        generator.results = listOf(AiTextResult.Failed(AiError.Unauthorized))

        val result = createTestSubject().summarize("account-1", null, "text")

        assertThat(result).isEqualTo(AiSummaryResult.Failed(AiError.Unauthorized))
    }

    private fun createTestSubject(settings: AiSettings = AiSettings(isEnabled = true, apiKey = "key")) =
        DefaultAiMessageTextSummarizer(
            availability = FakeAiFeatureAvailability(true),
            settingsRepository = FakeAiSettingsRepository(settings),
            consentRepository = consent,
            textGenerator = generator,
        )
}

private class RecordingTextGenerator : AiTextGenerator {
    var results: List<AiTextResult> = listOf(
        AiTextResult.Delta("• Approve"),
        AiTextResult.Delta(" budget"),
        AiTextResult.Completed,
    )
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        return results.asFlow()
    }
}

private class InMemoryConsentRepository : AiConsentRepository {
    private val accountIds = mutableSetOf<String>()

    override suspend fun hasConsent(accountId: String): Boolean = accountId in accountIds

    override suspend fun grantConsent(accountId: String) {
        accountIds.add(accountId)
    }
}
