package net.thunderbird.feature.ai.internal.settings

import net.thunderbird.core.configstore.BaseConfigStore
import net.thunderbird.core.configstore.Config
import net.thunderbird.core.configstore.ConfigDefinition
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.ConfigKey
import net.thunderbird.core.configstore.ConfigMapper
import net.thunderbird.core.configstore.ConfigMigration
import net.thunderbird.core.configstore.ConfigMigrationResult
import net.thunderbird.core.configstore.ConfigStore
import net.thunderbird.core.configstore.backend.ConfigBackendProvider

/**
 * What is persisted. The API key is only ever stored encrypted, see [SecretCipher].
 */
internal data class AiSettingsConfig(
    val isEnabled: Boolean = false,
    val isThreadSummaryEnabled: Boolean = true,
    val quickRepliesEnabled: Boolean = true,
    val baseUrl: String = AiSettings.DEFAULT_BASE_URL,
    val model: String = AiSettings.DEFAULT_MODEL,
    val encryptedApiKey: String = "",
    val telegramEnabled: Boolean = true,
    val encryptedTelegramBotToken: String = "",
    val encryptedTelegramChatId: String = "",
    val monthlyLimitUsd: Double = 0.0,
)

internal interface AiSettingsConfigStore : ConfigStore<AiSettingsConfig>

internal class DefaultAiSettingsConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<AiSettingsConfig>(provider, AiSettingsConfigDefinition()),
    AiSettingsConfigStore

private object AiSettingsConfigKeys {
    val ENABLED = ConfigKey.BooleanKey("ai_enabled")
    val THREAD_SUMMARY_ENABLED = ConfigKey.BooleanKey("ai_thread_summary_enabled")
    val QUICK_REPLIES_ENABLED = ConfigKey.BooleanKey("ai_quick_replies_enabled")
    val BASE_URL = ConfigKey.StringKey("ai_base_url")
    val MODEL = ConfigKey.StringKey("ai_model")
    val ENCRYPTED_API_KEY = ConfigKey.StringKey("ai_encrypted_api_key")
    val TELEGRAM_ENABLED = ConfigKey.BooleanKey("ai_telegram_enabled")
    val ENCRYPTED_TELEGRAM_BOT_TOKEN = ConfigKey.StringKey("ai_encrypted_telegram_bot_token")
    val ENCRYPTED_TELEGRAM_CHAT_ID = ConfigKey.StringKey("ai_encrypted_telegram_chat_id")
    val MONTHLY_LIMIT_USD = ConfigKey.DoubleKey("ai_monthly_limit_usd")
}

private const val CONFIG_VERSION = 4

private class AiSettingsConfigDefinition : ConfigDefinition<AiSettingsConfig> {
    override val version: Int = CONFIG_VERSION
    override val id: ConfigId = ConfigId(backend = "ai", feature = "settings")
    override val defaultValue: AiSettingsConfig = AiSettingsConfig()
    override val keys: List<ConfigKey<*>> = listOf(
        AiSettingsConfigKeys.ENABLED,
        AiSettingsConfigKeys.THREAD_SUMMARY_ENABLED,
        AiSettingsConfigKeys.QUICK_REPLIES_ENABLED,
        AiSettingsConfigKeys.BASE_URL,
        AiSettingsConfigKeys.MODEL,
        AiSettingsConfigKeys.ENCRYPTED_API_KEY,
        AiSettingsConfigKeys.TELEGRAM_ENABLED,
        AiSettingsConfigKeys.ENCRYPTED_TELEGRAM_BOT_TOKEN,
        AiSettingsConfigKeys.ENCRYPTED_TELEGRAM_CHAT_ID,
        AiSettingsConfigKeys.MONTHLY_LIMIT_USD,
    )
    override val mapper: ConfigMapper<AiSettingsConfig> = AiSettingsConfigMapper()
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}

private class AiSettingsConfigMapper : ConfigMapper<AiSettingsConfig> {
    override fun toConfig(obj: AiSettingsConfig): Config = Config().apply {
        this[AiSettingsConfigKeys.ENABLED] = obj.isEnabled
        this[AiSettingsConfigKeys.THREAD_SUMMARY_ENABLED] = obj.isThreadSummaryEnabled
        this[AiSettingsConfigKeys.QUICK_REPLIES_ENABLED] = obj.quickRepliesEnabled
        this[AiSettingsConfigKeys.BASE_URL] = obj.baseUrl
        this[AiSettingsConfigKeys.MODEL] = obj.model
        this[AiSettingsConfigKeys.ENCRYPTED_API_KEY] = obj.encryptedApiKey
        this[AiSettingsConfigKeys.TELEGRAM_ENABLED] = obj.telegramEnabled
        this[AiSettingsConfigKeys.ENCRYPTED_TELEGRAM_BOT_TOKEN] = obj.encryptedTelegramBotToken
        this[AiSettingsConfigKeys.ENCRYPTED_TELEGRAM_CHAT_ID] = obj.encryptedTelegramChatId
        this[AiSettingsConfigKeys.MONTHLY_LIMIT_USD] = obj.monthlyLimitUsd
    }

    override fun fromConfig(config: Config): AiSettingsConfig {
        val default = AiSettingsConfig()
        return AiSettingsConfig(
            isEnabled = config[AiSettingsConfigKeys.ENABLED] ?: default.isEnabled,
            isThreadSummaryEnabled = config[AiSettingsConfigKeys.THREAD_SUMMARY_ENABLED]
                ?: default.isThreadSummaryEnabled,
            quickRepliesEnabled = config[AiSettingsConfigKeys.QUICK_REPLIES_ENABLED]
                ?: default.quickRepliesEnabled,
            baseUrl = config[AiSettingsConfigKeys.BASE_URL] ?: default.baseUrl,
            model = config[AiSettingsConfigKeys.MODEL] ?: default.model,
            encryptedApiKey = config[AiSettingsConfigKeys.ENCRYPTED_API_KEY] ?: default.encryptedApiKey,
            telegramEnabled = config[AiSettingsConfigKeys.TELEGRAM_ENABLED] ?: default.telegramEnabled,
            encryptedTelegramBotToken = config[AiSettingsConfigKeys.ENCRYPTED_TELEGRAM_BOT_TOKEN]
                ?: default.encryptedTelegramBotToken,
            encryptedTelegramChatId = config[AiSettingsConfigKeys.ENCRYPTED_TELEGRAM_CHAT_ID]
                ?: default.encryptedTelegramChatId,
            monthlyLimitUsd = config[AiSettingsConfigKeys.MONTHLY_LIMIT_USD] ?: default.monthlyLimitUsd,
        )
    }
}
