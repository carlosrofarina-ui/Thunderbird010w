package net.thunderbird.feature.ai.internal.settings

import assertk.assertThat
import assertk.assertions.doesNotContain
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.internal.FakeAiSettingsConfigStore
import net.thunderbird.feature.ai.internal.FakeSecretCipher
import org.junit.Test

class DefaultAiSettingsRepositoryTest {

    private val configStore = FakeAiSettingsConfigStore()
    private val testSubject = DefaultAiSettingsRepository(
        configStore = configStore,
        secretCipher = FakeSecretCipher(),
    )

    @Test
    fun `save should not persist the api key in plain text`() = runTest {
        // Act
        testSubject.save(AiSettings(apiKey = "secret-key"))

        // Assert
        assertThat(configStore.current.encryptedApiKey).doesNotContain("secret-key")
    }

    @Test
    fun `settings should return what was saved`() = runTest {
        // Arrange
        val settings = AiSettings(
            isEnabled = true,
            baseUrl = "https://example.com/v1",
            model = "some/model",
            apiKey = "secret-key",
        )

        // Act
        testSubject.save(settings)
        val result = testSubject.settings.first()

        // Assert
        assertThat(result).isEqualTo(settings)
    }

    @Test
    fun `quick replies should be on by default`() = runTest {
        // Act
        val result = testSubject.settings.first()

        // Assert
        assertThat(result.quickRepliesEnabled).isTrue()
    }

    @Test
    fun `save should persist the quick replies switch`() = runTest {
        // Act
        testSubject.save(AiSettings(quickRepliesEnabled = false))
        val result = testSubject.settings.first()

        // Assert
        assertThat(configStore.current.quickRepliesEnabled).isFalse()
        assertThat(result.quickRepliesEnabled).isFalse()
    }

    @Test
    fun `save should normalize address and model`() = runTest {
        // Act
        testSubject.save(AiSettings(baseUrl = " https://example.com/v1/ ", model = " some/model "))

        // Assert
        assertThat(configStore.current.baseUrl).isEqualTo("https://example.com/v1")
        assertThat(configStore.current.model).isEqualTo("some/model")
    }

    @Test
    fun `settings should return an empty api key when the stored one cannot be decrypted`() = runTest {
        // Arrange
        configStore.update { AiSettingsConfig(encryptedApiKey = "not decryptable") }

        // Act
        val result = testSubject.settings.first()

        // Assert
        assertThat(result.apiKey).isEmpty()
    }

    @Test
    fun `save should not persist the telegram token or chat id in plain text`() = runTest {
        // Act
        testSubject.save(
            AiSettings(
                telegramBotToken = "test-bot-token",
                telegramChatId = "test-chat-id",
            ),
        )

        // Assert
        assertThat(configStore.current.encryptedTelegramBotToken).doesNotContain("test-bot-token")
        assertThat(configStore.current.encryptedTelegramChatId).doesNotContain("test-chat-id")
    }

    @Test
    fun `settings should return the saved telegram values`() = runTest {
        // Arrange
        val settings = AiSettings(
            telegramEnabled = false,
            telegramBotToken = "test-bot-token",
            telegramChatId = "test-chat-id",
        )

        // Act
        testSubject.save(settings)
        val result = testSubject.settings.first()

        // Assert
        assertThat(result).isEqualTo(settings)
    }

    @Test
    fun `settings should return empty telegram values when they cannot be decrypted`() = runTest {
        // Arrange
        configStore.update {
            AiSettingsConfig(
                encryptedTelegramBotToken = "not decryptable",
                encryptedTelegramChatId = "not decryptable",
            )
        }

        // Act
        val result = testSubject.settings.first()

        // Assert
        assertThat(result.telegramBotToken).isEmpty()
        assertThat(result.telegramChatId).isEmpty()
    }
}
