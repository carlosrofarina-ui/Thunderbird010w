package net.thunderbird.feature.ai.internal.summary

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
 * Remembers for which accounts the user agreed to send message text to the AI provider.
 */
internal interface AiConsentRepository {
    suspend fun hasConsent(accountId: String): Boolean

    suspend fun grantConsent(accountId: String)
}

internal class DefaultAiConsentRepository(
    private val configStore: AiConsentConfigStore,
) : AiConsentRepository {

    override suspend fun hasConsent(accountId: String): Boolean {
        return configStore.config.map { accountId in it.accountIds }.first()
    }

    override suspend fun grantConsent(accountId: String) {
        configStore.update { current ->
            AiConsentConfig(accountIds = current?.accountIds.orEmpty() + accountId)
        }
    }
}

internal data class AiConsentConfig(
    val accountIds: Set<String> = emptySet(),
)

internal interface AiConsentConfigStore : ConfigStore<AiConsentConfig>

internal class DefaultAiConsentConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<AiConsentConfig>(provider, AiConsentConfigDefinition()),
    AiConsentConfigStore

private val CONSENTED_ACCOUNT_IDS = ConfigKey.StringKey("ai_consented_account_ids")
private const val SEPARATOR = ","

private class AiConsentConfigDefinition : ConfigDefinition<AiConsentConfig> {
    override val version: Int = 1

    // Each ConfigId gets its own DataStore, and the file is named after the backend alone. Sharing the "ai"
    // backend with the settings store would open two DataStores on one file, which crashes the app.
    override val id: ConfigId = ConfigId(backend = "ai_consent", feature = "consent")
    override val defaultValue: AiConsentConfig = AiConsentConfig()
    override val keys: List<ConfigKey<*>> = listOf(CONSENTED_ACCOUNT_IDS)
    override val mapper: ConfigMapper<AiConsentConfig> = object : ConfigMapper<AiConsentConfig> {
        override fun toConfig(obj: AiConsentConfig): Config = Config().apply {
            this[CONSENTED_ACCOUNT_IDS] = obj.accountIds.joinToString(SEPARATOR)
        }

        override fun fromConfig(config: Config): AiConsentConfig = AiConsentConfig(
            accountIds = config[CONSENTED_ACCOUNT_IDS].orEmpty().split(SEPARATOR).filter { it.isNotEmpty() }.toSet(),
        )
    }
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}
