package net.thunderbird.feature.ai.internal.usage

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
 * What is persisted. [recordsJson] is the whole local history, small enough to live in one config value.
 */
internal data class AiUsageConfig(
    val recordsJson: String = EMPTY_ARRAY,
    val warnedMonth: String = "",
) {
    private companion object {
        const val EMPTY_ARRAY = "[]"
    }
}

internal interface AiUsageConfigStore : ConfigStore<AiUsageConfig>

internal class DefaultAiUsageConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<AiUsageConfig>(provider, AiUsageConfigDefinition()),
    AiUsageConfigStore

private object AiUsageConfigKeys {
    val RECORDS = ConfigKey.StringKey("ai_usage_records")
    val WARNED_MONTH = ConfigKey.StringKey("ai_usage_warned_month")
}

private class AiUsageConfigDefinition : ConfigDefinition<AiUsageConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "ai_usage", feature = "records")
    override val defaultValue: AiUsageConfig = AiUsageConfig()
    override val keys: List<ConfigKey<*>> = listOf(
        AiUsageConfigKeys.RECORDS,
        AiUsageConfigKeys.WARNED_MONTH,
    )
    override val mapper: ConfigMapper<AiUsageConfig> = AiUsageConfigMapper()
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}

private class AiUsageConfigMapper : ConfigMapper<AiUsageConfig> {
    override fun toConfig(obj: AiUsageConfig): Config = Config().apply {
        this[AiUsageConfigKeys.RECORDS] = obj.recordsJson
        this[AiUsageConfigKeys.WARNED_MONTH] = obj.warnedMonth
    }

    override fun fromConfig(config: Config): AiUsageConfig {
        val default = AiUsageConfig()
        return AiUsageConfig(
            recordsJson = config[AiUsageConfigKeys.RECORDS] ?: default.recordsJson,
            warnedMonth = config[AiUsageConfigKeys.WARNED_MONTH] ?: default.warnedMonth,
        )
    }
}
