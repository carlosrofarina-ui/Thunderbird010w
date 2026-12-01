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
            quickRepliesEnabled = config.quickRepliesEnabled,
            baseUrl = config.baseUrl,
            model = config.model,
            apiKey = config.encryptedApiKey.takeIf { it.isNotEmpty() }?.let(secretCipher::decrypt).orEmpty(),
            telegramEnabled = config.telegramEnabled,
            telegramBotToken = config.encryptedTelegramBotToken.takeIf { it.isNotEmpty() }
                ?.let(secretCipher::decrypt).orEmpty(),
            telegramChatId = config.encryptedTelegramChatId.takeIf { it.isNotEmpty() }
                ?.let(secretCipher::decrypt).orEmpty(),
            monthlyLimitUsd = config.monthlyLimitUsd,
        )
    }

    override suspend fun save(settings: AiSettings) {
        val encryptedApiKey = settings.apiKey.takeIf { it.isNotEmpty() }?.let(secretCipher::encrypt).orEmpty()
        val encryptedTelegramBotToken = settings.telegramBotToken.takeIf { it.isNotEmpty() }
            ?.let(secretCipher::encrypt).orEmpty()
        val encryptedTelegramChatId = settings.telegramChatId.takeIf { it.isNotEmpty() }
            ?.let(secretCipher::encrypt).orEmpty()
        configStore.update {
            AiSettingsConfig(
                isEnabled = settings.isEnabled,
                isThreadSummaryEnabled = settings.isThreadSummaryEnabled,
                quickRepliesEnabled = settings.quickRepliesEnabled,
                baseUrl = settings.baseUrl.trim().trimEnd('/'),
                model = settings.model.trim(),
                encryptedApiKey = encryptedApiKey,
                telegramEnabled = settings.telegramEnabled,
                encryptedTelegramBotToken = encryptedTelegramBotToken,
                encryptedTelegramChatId = encryptedTelegramChatId,
                monthlyLimitUsd = settings.monthlyLimitUsd,
            )
        }
    }
}
