package net.thunderbird.feature.ai.internal.settings

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal interface AiSettingsRepository {
    val settings: Flow<AiSettings>

    suspend fun save(settings: AiSettings)
}

internal class DefaultAiSettingsRepository(
    private val configStore: AiSettingsConfigStore,
    private val secretCipher: SecretCipher,
) : AiSettingsRepository {

    override val settings: Flow<AiSettings> = configStore.config.map { config ->
        AiSettings(
            isEnabled = config.isEnabled,
            isThreadSummaryEnabled = config.isThreadSummaryEnabled,
            baseUrl = config.baseUrl,
            model = config.model,
            apiKey = config.encryptedApiKey.takeIf { it.isNotEmpty() }?.let(secretCipher::decrypt).orEmpty(),
        )
    }

    override suspend fun save(settings: AiSettings) {
        val encryptedApiKey = settings.apiKey.takeIf { it.isNotEmpty() }?.let(secretCipher::encrypt).orEmpty()
        configStore.update {
            AiSettingsConfig(
                isEnabled = settings.isEnabled,
                isThreadSummaryEnabled = settings.isThreadSummaryEnabled,
                baseUrl = settings.baseUrl.trim().trimEnd('/'),
                model = settings.model.trim(),
                encryptedApiKey = encryptedApiKey,
            )
        }
    }
}
