package net.thunderbird.feature.ai.internal.briefing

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
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings

internal data class DailyBriefingConfig(
    val enabled: Boolean = true,
    val hour: Int = DailyBriefingSettings.DEFAULT_HOUR,
    val minute: Int = DailyBriefingSettings.DEFAULT_MINUTE,
)

internal interface DailyBriefingConfigStore : ConfigStore<DailyBriefingConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultDailyBriefingConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<DailyBriefingConfig>(provider, DailyBriefingConfigDefinition()),
    DailyBriefingConfigStore

private object DailyBriefingConfigKeys {
    val ENABLED = ConfigKey.BooleanKey("daily_briefing_enabled")
    val HOUR = ConfigKey.IntKey("daily_briefing_hour")
    val MINUTE = ConfigKey.IntKey("daily_briefing_minute")
}

private class DailyBriefingConfigDefinition : ConfigDefinition<DailyBriefingConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "ai_briefing", feature = "settings")
    override val defaultValue: DailyBriefingConfig = DailyBriefingConfig()
    override val keys: List<ConfigKey<*>> = listOf(
        DailyBriefingConfigKeys.ENABLED,
        DailyBriefingConfigKeys.HOUR,
        DailyBriefingConfigKeys.MINUTE,
    )
    override val mapper: ConfigMapper<DailyBriefingConfig> = DailyBriefingConfigMapper()
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}

private class DailyBriefingConfigMapper : ConfigMapper<DailyBriefingConfig> {
    override fun toConfig(obj: DailyBriefingConfig): Config = Config().apply {
        this[DailyBriefingConfigKeys.ENABLED] = obj.enabled
        this[DailyBriefingConfigKeys.HOUR] = obj.hour
        this[DailyBriefingConfigKeys.MINUTE] = obj.minute
    }

    override fun fromConfig(config: Config): DailyBriefingConfig {
        val default = DailyBriefingConfig()
        return DailyBriefingConfig(
            enabled = config[DailyBriefingConfigKeys.ENABLED] ?: default.enabled,
            hour = config[DailyBriefingConfigKeys.HOUR] ?: default.hour,
            minute = config[DailyBriefingConfigKeys.MINUTE] ?: default.minute,
        )
    }
}
