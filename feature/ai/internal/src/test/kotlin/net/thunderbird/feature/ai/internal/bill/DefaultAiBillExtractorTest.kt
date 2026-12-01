package net.thunderbird.feature.ai.internal.bill

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import java.time.LocalDate
import kotlin.test.Test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiBillResult
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

class DefaultAiBillExtractorTest {

    private val today = LocalDate.of(2026, 11, 30)
    private val generator = BillTextGenerator()
    private val consent = BillConsentRepository()

    @Test
    fun `should return the bill when configured and consented`() = runTest {
        consent.grantConsent("acc")

        val result = createTestSubject().extract("acc", "Fatura", "Vence dia 10", today)

        assertThat(result).isInstanceOf(AiBillResult.Found::class)
        assertThat(generator.requests).hasSize(1)
        assertThat(generator.requests.single().purpose).isEqualTo(AiPurpose.AutoCalendar)
    }

    @Test
    fun `should not send anything without consent`() = runTest {
        val result = createTestSubject().extract("acc", "Fatura", "Vence dia 10", today)

        assertThat(result).isEqualTo(AiBillResult.NoConsent)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should not send anything when the feature is unavailable or the assistant is incomplete`() = runTest {
        consent.grantConsent("acc")

        val unavailable = createTestSubject(available = false).extract("acc", null, "text", today)
        val incomplete = createTestSubject(settings = AiSettings()).extract("acc", null, "text", today)

        assertThat(unavailable).isEqualTo(AiBillResult.NotConfigured)
        assertThat(incomplete).isEqualTo(AiBillResult.NotConfigured)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should report provider failures`() = runTest {
        consent.grantConsent("acc")
        generator.results = listOf(AiTextResult.Failed(AiError.Network))

        val result = createTestSubject().extract("acc", null, "text", today)

        assertThat(result).isEqualTo(AiBillResult.Failed(AiError.Network))
    }

    @Test
    fun `should report not a bill for an unusable answer`() = runTest {
        consent.grantConsent("acc")
        generator.results = listOf(AiTextResult.Delta("sorry, no idea"), AiTextResult.Completed)

        val result = createTestSubject().extract("acc", null, "text", today)

        assertThat(result).isEqualTo(AiBillResult.NotABill)
    }

    private fun createTestSubject(
        settings: AiSettings = AiSettings(isEnabled = true, apiKey = "key"),
        available: Boolean = true,
    ) = DefaultAiBillExtractor(
        availability = FakeAiFeatureAvailability(available),
        settingsRepository = FakeAiSettingsRepository(settings),
        consentRepository = consent,
        textGenerator = generator,
    )
}

private class BillTextGenerator : AiTextGenerator {
    var results: List<AiTextResult> = listOf(
        AiTextResult.Delta("""{"found": true, "category": "bill", "issuer": "Enel", "amount": 99.9, """),
        AiTextResult.Delta(""""due": "2026-12-10", "payment_code": null, "confidence": 0.95}"""),
        AiTextResult.Completed,
    )
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        return results.asFlow()
    }
}

private class BillConsentRepository : AiConsentRepository {
    private val accountIds = mutableSetOf<String>()

    override suspend fun hasConsent(accountId: String): Boolean = accountId in accountIds

    override suspend fun grantConsent(accountId: String) {
        accountIds.add(accountId)
    }
}
