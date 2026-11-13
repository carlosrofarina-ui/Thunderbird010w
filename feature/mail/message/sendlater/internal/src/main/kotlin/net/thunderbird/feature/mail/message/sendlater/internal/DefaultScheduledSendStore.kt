package net.thunderbird.feature.mail.message.sendlater.internal

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import net.thunderbird.feature.mail.message.sendlater.ScheduledSendStore

internal class DefaultScheduledSendStore(
    private val configStore: ScheduledSendConfigStore,
) : ScheduledSendStore {

    override fun isHeld(key: String, nowMillis: Long): Boolean = runBlocking {
        val until = configStore.config.first().holds[key]
        until != null && until > nowMillis
    }

    override fun hold(key: String, untilMillis: Long) = runBlocking {
        configStore.update { current -> ScheduledSendConfig(current?.holds.orEmpty() + (key to untilMillis)) }
    }

    override fun release(key: String) = runBlocking {
        configStore.update { current -> ScheduledSendConfig(current?.holds.orEmpty() - key) }
    }
}

internal data class ScheduledSendConfig(
    val holds: Map<String, Long> = emptyMap(),
)

internal interface ScheduledSendConfigStore : ConfigStore<ScheduledSendConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultScheduledSendConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<ScheduledSendConfig>(provider, ScheduledSendConfigDefinition()),
    ScheduledSendConfigStore

private val HOLDS = ConfigKey.StringKey("scheduled_sends")

// Keys never contain a line break or a tab.
private const val ENTRY_SEPARATOR = "\n"
private const val FIELD_SEPARATOR = "\t"

private class ScheduledSendConfigDefinition : ConfigDefinition<ScheduledSendConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "send_later", feature = "holds")
    override val defaultValue: ScheduledSendConfig = ScheduledSendConfig()
    override val keys: List<ConfigKey<*>> = listOf(HOLDS)
    override val mapper: ConfigMapper<ScheduledSendConfig> = object : ConfigMapper<ScheduledSendConfig> {
        override fun toConfig(obj: ScheduledSendConfig): Config = Config().apply {
            this[HOLDS] = obj.holds.entries.joinToString(ENTRY_SEPARATOR) { "${it.key}$FIELD_SEPARATOR${it.value}" }
        }

        override fun fromConfig(config: Config): ScheduledSendConfig = ScheduledSendConfig(
            holds = config[HOLDS].orEmpty()
                .split(ENTRY_SEPARATOR)
                .mapNotNull { entry ->
                    val key = entry.substringBefore(FIELD_SEPARATOR, missingDelimiterValue = "")
                    val until = entry.substringAfter(FIELD_SEPARATOR, missingDelimiterValue = "").toLongOrNull()
                    if (key.isEmpty() || until == null) null else key to until
                }
                .toMap(),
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
