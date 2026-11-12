package net.thunderbird.feature.mail.message.pin.internal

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
import net.thunderbird.feature.mail.message.pin.PinnedMessageStore

internal class DefaultPinnedMessageStore(
    private val configStore: PinnedMessageConfigStore,
) : PinnedMessageStore {

    override fun getPinnedKeys(): Set<String> = runBlocking { configStore.config.first().keys }

    override suspend fun isPinned(key: String): Boolean = key in configStore.config.first().keys

    override suspend fun setPinned(key: String, pinned: Boolean) {
        configStore.update { current ->
            val keys = current?.keys.orEmpty()
            PinnedMessageConfig(keys = if (pinned) keys + key else keys - key)
        }
    }
}

internal data class PinnedMessageConfig(
    val keys: Set<String> = emptySet(),
)

internal interface PinnedMessageConfigStore : ConfigStore<PinnedMessageConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultPinnedMessageConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<PinnedMessageConfig>(provider, PinnedMessageConfigDefinition()),
    PinnedMessageConfigStore

private val PINNED_KEYS = ConfigKey.StringKey("pinned_message_keys")

// Message keys never contain a line break.
private const val SEPARATOR = "\n"

private class PinnedMessageConfigDefinition : ConfigDefinition<PinnedMessageConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "message_pin", feature = "pins")
    override val defaultValue: PinnedMessageConfig = PinnedMessageConfig()
    override val keys: List<ConfigKey<*>> = listOf(PINNED_KEYS)
    override val mapper: ConfigMapper<PinnedMessageConfig> = object : ConfigMapper<PinnedMessageConfig> {
        override fun toConfig(obj: PinnedMessageConfig): Config = Config().apply {
            this[PINNED_KEYS] = obj.keys.joinToString(SEPARATOR)
        }

        override fun fromConfig(config: Config): PinnedMessageConfig = PinnedMessageConfig(
            keys = config[PINNED_KEYS].orEmpty().split(SEPARATOR).filter { it.isNotEmpty() }.toSet(),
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
