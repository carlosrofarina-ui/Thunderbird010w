package net.thunderbird.feature.ai.internal.settings

import assertk.assertThat
import assertk.assertions.doesNotContain
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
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
}
