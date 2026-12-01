package net.thunderbird.feature.ai.internal.task

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import java.time.LocalDate
import kotlin.test.Test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTaskResult
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

class DefaultAiTaskExtractorTest {

    private val today = LocalDate.of(2026, 12, 1)
    private val generator = TaskTextGenerator()
    private val consent = TaskConsentRepository()

    @Test
    fun `should return the tasks when configured and consented`() = runTest {
        consent.grantConsent("acc")

        val result = createTestSubject().extract("acc", "Assunto", "Por favor, envie o relatório", today)

        assertThat(result).isInstanceOf(AiTaskResult.Found::class)
        assertThat((result as AiTaskResult.Found).tasks).hasSize(1)
        assertThat(generator.requests).hasSize(1)
        assertThat(generator.requests.single().purpose).isEqualTo(AiPurpose.Tasks)
    }

    @Test
    fun `should not send anything without consent`() = runTest {
        val result = createTestSubject().extract("acc", null, "text", today)

        assertThat(result).isEqualTo(AiTaskResult.NoConsent)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should not send anything when the feature is unavailable or the assistant is incomplete`() = runTest {
        consent.grantConsent("acc")

        val unavailable = createTestSubject(available = false).extract("acc", null, "text", today)
        val incomplete = createTestSubject(settings = AiSettings()).extract("acc", null, "text", today)

        assertThat(unavailable).isEqualTo(AiTaskResult.NotConfigured)
        assertThat(incomplete).isEqualTo(AiTaskResult.NotConfigured)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should report provider failures`() = runTest {
        consent.grantConsent("acc")
        generator.results = listOf(AiTextResult.Failed(AiError.Network))

        val result = createTestSubject().extract("acc", null, "text", today)

        assertThat(result).isEqualTo(AiTaskResult.Failed(AiError.Network))
    }

    @Test
    fun `should report no tasks for an unusable answer`() = runTest {
        consent.grantConsent("acc")
        generator.results = listOf(AiTextResult.Delta("sorry, no idea"), AiTextResult.Completed)

        val result = createTestSubject().extract("acc", null, "text", today)

        assertThat(result).isEqualTo(AiTaskResult.NoTasks)
    }

    private fun createTestSubject(
        settings: AiSettings = AiSettings(isEnabled = true, apiKey = "key"),
        available: Boolean = true,
    ) = DefaultAiTaskExtractor(
        availability = FakeAiFeatureAvailability(available),
        settingsRepository = FakeAiSettingsRepository(settings),
        consentRepository = consent,
        textGenerator = generator,
    )
}

private class TaskTextGenerator : AiTextGenerator {
    var results: List<AiTextResult> = listOf(
        AiTextResult.Delta("""{"found": true, "tasks": [{"description": "Enviar relatório", """),
        AiTextResult.Delta(""""due_date": "2026-12-05", "confidence": 0.9}]}"""),
        AiTextResult.Completed,
    )
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        return results.asFlow()
    }
}

private class TaskConsentRepository : AiConsentRepository {
    private val accountIds = mutableSetOf<String>()

    override suspend fun hasConsent(accountId: String): Boolean = accountId in accountIds

    override suspend fun grantConsent(accountId: String) {
        accountIds.add(accountId)
    }
}
