package net.thunderbird.feature.ai.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.client.AiConnection
import net.thunderbird.feature.ai.internal.settings.AiSettings
import org.junit.Test

class DefaultAiTextGeneratorTest {

    private val chatClient = FakeAiChatClient()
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

    private fun createTestSubject(settings: AiSettings, isAvailable: Boolean = true) = DefaultAiTextGenerator(
        availability = FakeAiFeatureAvailability(isAvailable),
        settingsRepository = FakeAiSettingsRepository(settings),
        chatClient = chatClient,
    )
}
