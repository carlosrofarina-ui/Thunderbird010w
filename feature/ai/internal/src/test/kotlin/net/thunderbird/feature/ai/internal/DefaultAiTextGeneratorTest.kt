package net.thunderbird.feature.ai.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.client.AiConnection
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.usage.AiUsageEntry
import net.thunderbird.feature.ai.internal.usage.FakeAiUsageRepository
import org.junit.Test

class DefaultAiTextGeneratorTest {

    private val chatClient = FakeAiChatClient()
    private val usageRepository = FakeAiUsageRepository()
    private val usageNotifier = RecordingUsageNotifier()
    private val request = AiTextRequest(instruction = "Summarize", content = "Hello")
    private val completeSettings = AiSettings(
        isEnabled = true,
        baseUrl = "https://example.com/v1",
        model = "some/model",
        apiKey = "key",
    )

    @Test
    fun `should send the request with the saved settings when enabled and complete`() = runTest {
        // Arrange
        val testSubject = createTestSubject(settings = completeSettings)

        // Act
        val result = testSubject.generate(request).toList()

        // Assert
        assertThat(result).containsExactly(AiTextResult.Delta("OK"), AiTextResult.Completed)
        assertThat(chatClient.connections).containsExactly(
            AiConnection(baseUrl = "https://example.com/v1", model = "some/model", apiKey = "key"),
        )
        assertThat(chatClient.requests.single()).isEqualTo(request)
    }

    @Test
    fun `should not send anything when the user has not enabled the assistant`() = runTest {
        val testSubject = createTestSubject(settings = completeSettings.copy(isEnabled = false))

        val result = testSubject.generate(request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.NotConfigured))
        assertThat(chatClient.requests).isEmpty()
    }

    @Test
    fun `should not send anything when the settings are incomplete`() = runTest {
        val testSubject = createTestSubject(settings = completeSettings.copy(apiKey = ""))

        val result = testSubject.generate(request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.NotConfigured))
        assertThat(chatClient.requests).isEmpty()
    }

    @Test
    fun `should not send anything when the assistant is not available in this build`() = runTest {
        val testSubject = createTestSubject(settings = completeSettings, isAvailable = false)

        val result = testSubject.generate(request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.NotConfigured))
        assertThat(chatClient.requests).isEmpty()
    }

    @Test
    fun `should block an automatic call when the monthly limit is reached`() = runTest {
        val testSubject = createTestSubject(
            settings = completeSettings.copy(monthlyLimitUsd = 1.0),
            spentUsd = 1.0,
        )

        val result = testSubject.generate(request.copy(purpose = AiPurpose.Tasks)).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.MonthlyLimitReached))
        assertThat(chatClient.requests).isEmpty()
    }

    @Test
    fun `should still allow a manual call when the monthly limit is reached`() = runTest {
        val testSubject = createTestSubject(
            settings = completeSettings.copy(monthlyLimitUsd = 1.0),
            spentUsd = 1.0,
        )

        val result = testSubject.generate(request.copy(purpose = AiPurpose.Summary)).toList()

        assertThat(result).containsExactly(AiTextResult.Delta("OK"), AiTextResult.Completed)
        assertThat(chatClient.requests).hasSize(1)
    }

    @Test
    fun `should never block when there is no limit`() = runTest {
        val testSubject = createTestSubject(settings = completeSettings, spentUsd = 100.0)

        val result = testSubject.generate(request.copy(purpose = AiPurpose.Briefing)).toList()

        assertThat(result).containsExactly(AiTextResult.Delta("OK"), AiTextResult.Completed)
    }

    @Test
    fun `should warn once when the spending reaches 80 percent`() = runTest {
        val testSubject = createTestSubject(
            settings = completeSettings.copy(monthlyLimitUsd = 1.0),
            spentUsd = 0.8,
        )

        testSubject.generate(request.copy(purpose = AiPurpose.Summary)).toList()
        testSubject.generate(request.copy(purpose = AiPurpose.Summary)).toList()

        assertThat(usageNotifier.warnings).isEqualTo(listOf(0.8 to 1.0))
    }

    @Test
    fun `should not warn below 80 percent`() = runTest {
        val testSubject = createTestSubject(
            settings = completeSettings.copy(monthlyLimitUsd = 1.0),
            spentUsd = 0.5,
        )

        testSubject.generate(request.copy(purpose = AiPurpose.Summary)).toList()

        assertThat(usageNotifier.warnings).isEmpty()
    }

    private fun createTestSubject(
        settings: AiSettings,
        isAvailable: Boolean = true,
        spentUsd: Double = 0.0,
    ): DefaultAiTextGenerator {
        if (spentUsd > 0.0) {
            usageRepository.entries += AiUsageEntry(
                timestampMillis = NOW,
                purpose = AiPurpose.Summary,
                model = "some/model",
                inputTokens = 0,
                outputTokens = 0,
                costUsd = spentUsd,
                estimated = false,
            )
        }
        return DefaultAiTextGenerator(
            availability = FakeAiFeatureAvailability(isAvailable),
            settingsRepository = FakeAiSettingsRepository(settings),
            chatClient = chatClient,
            usageRepository = usageRepository,
            usageNotifier = usageNotifier,
            clock = { NOW },
        )
    }

    private class RecordingUsageNotifier : net.thunderbird.feature.ai.internal.usage.AiUsageNotifier {
        val warnings = mutableListOf<Pair<Double, Double>>()

        override fun notifyWarning(totalUsd: Double, limitUsd: Double) {
            warnings.add(totalUsd to limitUsd)
        }
    }

    private companion object {
        const val NOW = 1_796_000_000_000L
    }
}
