package net.thunderbird.feature.mail.message.snooze.internal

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
import net.thunderbird.feature.mail.message.snooze.SnoozedMessageStore

internal class DefaultSnoozedMessageStore(
    private val configStore: SnoozedMessageConfigStore,
) : SnoozedMessageStore {

    override fun getSnoozedKeys(nowMillis: Long): Set<String> = runBlocking {
        configStore.config.first().snoozes.filterValues { it > nowMillis }.keys
    }

    override suspend fun snooze(key: String, untilMillis: Long) {
        configStore.update { current -> SnoozedMessageConfig(current?.snoozes.orEmpty() + (key to untilMillis)) }
    }

    override suspend fun unsnooze(key: String) {
        configStore.update { current -> SnoozedMessageConfig(current?.snoozes.orEmpty() - key) }
    }
}

internal data class SnoozedMessageConfig(
    val snoozes: Map<String, Long> = emptyMap(),
)

internal interface SnoozedMessageConfigStore : ConfigStore<SnoozedMessageConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultSnoozedMessageConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<SnoozedMessageConfig>(provider, SnoozedMessageConfigDefinition()),
    SnoozedMessageConfigStore

private val SNOOZES = ConfigKey.StringKey("snoozed_messages")

// Message keys never contain a line break or a tab.
private const val ENTRY_SEPARATOR = "\n"
private const val FIELD_SEPARATOR = "\t"

private class SnoozedMessageConfigDefinition : ConfigDefinition<SnoozedMessageConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "message_snooze", feature = "snoozes")
    override val defaultValue: SnoozedMessageConfig = SnoozedMessageConfig()
    override val keys: List<ConfigKey<*>> = listOf(SNOOZES)
    override val mapper: ConfigMapper<SnoozedMessageConfig> = object : ConfigMapper<SnoozedMessageConfig> {
        override fun toConfig(obj: SnoozedMessageConfig): Config = Config().apply {
            this[SNOOZES] = obj.snoozes.entries.joinToString(ENTRY_SEPARATOR) { "${it.key}$FIELD_SEPARATOR${it.value}" }
        }

        override fun fromConfig(config: Config): SnoozedMessageConfig = SnoozedMessageConfig(
            snoozes = config[SNOOZES].orEmpty()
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
