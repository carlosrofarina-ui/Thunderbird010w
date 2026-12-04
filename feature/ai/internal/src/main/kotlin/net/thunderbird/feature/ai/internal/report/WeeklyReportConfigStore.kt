package net.thunderbird.feature.ai.internal.report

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
import net.thunderbird.feature.ai.report.WeeklyReportSettings

internal interface WeeklyReportConfigStore : ConfigStore<WeeklyReportSettings>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultWeeklyReportConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<WeeklyReportSettings>(provider, WeeklyReportConfigDefinition()),
    WeeklyReportConfigStore

private object WeeklyReportConfigKeys {
    val ENABLED = ConfigKey.BooleanKey("weekly_report_enabled")
    val DAY = ConfigKey.IntKey("weekly_report_day")
    val HOUR = ConfigKey.IntKey("weekly_report_hour")
    val MINUTE = ConfigKey.IntKey("weekly_report_minute")
}

private class WeeklyReportConfigDefinition : ConfigDefinition<WeeklyReportSettings> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "ai_weekly_report", feature = "settings")
    override val defaultValue: WeeklyReportSettings = WeeklyReportSettings()
    override val keys: List<ConfigKey<*>> = listOf(
        WeeklyReportConfigKeys.ENABLED,
        WeeklyReportConfigKeys.DAY,
        WeeklyReportConfigKeys.HOUR,
        WeeklyReportConfigKeys.MINUTE,
    )
    override val mapper: ConfigMapper<WeeklyReportSettings> = object : ConfigMapper<WeeklyReportSettings> {
        override fun toConfig(obj: WeeklyReportSettings): Config = Config().apply {
            this[WeeklyReportConfigKeys.ENABLED] = obj.enabled
            this[WeeklyReportConfigKeys.DAY] = obj.dayOfWeek
            this[WeeklyReportConfigKeys.HOUR] = obj.hour
            this[WeeklyReportConfigKeys.MINUTE] = obj.minute
        }

        override fun fromConfig(config: Config): WeeklyReportSettings {
            val default = WeeklyReportSettings()
            return WeeklyReportSettings(
                enabled = config[WeeklyReportConfigKeys.ENABLED] ?: default.enabled,
                dayOfWeek = config[WeeklyReportConfigKeys.DAY] ?: default.dayOfWeek,
                hour = config[WeeklyReportConfigKeys.HOUR] ?: default.hour,
                minute = config[WeeklyReportConfigKeys.MINUTE] ?: default.minute,
            )
        }
    }
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}
