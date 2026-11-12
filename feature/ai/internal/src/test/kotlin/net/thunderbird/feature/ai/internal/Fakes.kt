package net.thunderbird.feature.ai.internal

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.client.AiChatClient
import net.thunderbird.feature.ai.internal.client.AiConnection
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.settings.AiSettingsConfig
import net.thunderbird.feature.ai.internal.settings.AiSettingsConfigStore
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.SecretCipher

internal class FakeAiSettingsRepository(
    initialSettings: AiSettings = AiSettings(),
) : AiSettingsRepository {
    private val state = MutableStateFlow(initialSettings)
    val saved = mutableListOf<AiSettings>()

    override val settings: Flow<AiSettings> = state

    override suspend fun save(settings: AiSettings) {
        saved.add(settings)
        state.value = settings
    }
}

internal class FakeAiChatClient(
    private val results: List<AiTextResult> = listOf(AiTextResult.Delta("OK"), AiTextResult.Completed),
) : AiChatClient {
    val connections = mutableListOf<AiConnection>()
    val requests = mutableListOf<AiTextRequest>()

    override fun streamChat(connection: AiConnection, request: AiTextRequest): Flow<AiTextResult> {
        connections.add(connection)
        requests.add(request)
        return results.asFlow()
    }
}

internal class FakeAiFeatureAvailability(
    private val isAvailable: Boolean = true,
) : AiFeatureAvailability {
    override fun isAssistantAvailable(): Boolean = isAvailable

    override fun isAvailable(feature: AiFeature): Boolean = isAvailable
}

internal class FakeAiSettingsConfigStore(
    initialConfig: AiSettingsConfig = AiSettingsConfig(),
) : AiSettingsConfigStore {
    private val state = MutableStateFlow(initialConfig)

    val current: AiSettingsConfig
        get() = state.value

    override val config: Flow<AiSettingsConfig> = state

    override suspend fun update(transform: (AiSettingsConfig?) -> AiSettingsConfig) {
        state.value = transform(state.value)
    }

    override suspend fun clear() {
        state.value = AiSettingsConfig()
    }
}

/**
 * Reversible stand-in for the Android Keystore backed cipher, which is not available in unit tests.
 */
internal class FakeSecretCipher : SecretCipher {
    override fun encrypt(plainText: String): String = PREFIX + plainText.reversed()

    override fun decrypt(cipherText: String): String? {
        return cipherText.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.reversed()
    }

    private companion object {
        const val PREFIX = "encrypted:"
    }
}
