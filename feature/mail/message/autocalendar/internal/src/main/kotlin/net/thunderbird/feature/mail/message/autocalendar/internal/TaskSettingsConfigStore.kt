package net.thunderbird.feature.mail.message.autocalendar.internal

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
import net.thunderbird.feature.mail.message.autocalendar.TaskSettings
import net.thunderbird.feature.mail.message.autocalendar.TaskSettingsRepository

internal data class TaskSettingsConfig(
    val enabled: Boolean = true,
)

internal interface TaskSettingsConfigStore : ConfigStore<TaskSettingsConfig>

/** Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app. */
internal class DefaultTaskSettingsConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<TaskSettingsConfig>(provider, TaskSettingsConfigDefinition()),
    TaskSettingsConfigStore

internal class DefaultTaskSettingsRepository(
    private val configStore: TaskSettingsConfigStore,
) : TaskSettingsRepository {

    override val settings = configStore.config.map { TaskSettings(enabled = it.enabled) }

    override suspend fun update(transform: (TaskSettings) -> TaskSettings) {
        configStore.update { current ->
            val enabled = current?.enabled ?: TaskSettingsConfig().enabled
            TaskSettingsConfig(enabled = transform(TaskSettings(enabled = enabled)).enabled)
        }
    }
}

private val ENABLED = ConfigKey.BooleanKey("task_enabled")

private class TaskSettingsConfigDefinition : ConfigDefinition<TaskSettingsConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "task_settings", feature = "settings")
    override val defaultValue: TaskSettingsConfig = TaskSettingsConfig()
    override val keys: List<ConfigKey<*>> = listOf(ENABLED)
    override val mapper: ConfigMapper<TaskSettingsConfig> = object : ConfigMapper<TaskSettingsConfig> {
        override fun toConfig(obj: TaskSettingsConfig): Config = Config().apply {
            this[ENABLED] = obj.enabled
        }

        override fun fromConfig(config: Config): TaskSettingsConfig = TaskSettingsConfig(
            enabled = config[ENABLED] ?: TaskSettingsConfig().enabled,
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
