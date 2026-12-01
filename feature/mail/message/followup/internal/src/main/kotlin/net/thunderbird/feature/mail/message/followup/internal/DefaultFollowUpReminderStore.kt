package net.thunderbird.feature.mail.message.followup.internal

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
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore

internal class DefaultFollowUpReminderStore(
    private val configStore: FollowUpConfigStore,
) : FollowUpReminderStore {

    override fun add(reminder: FollowUpReminder) = runBlocking {
        configStore.update { current -> FollowUpConfig(current?.reminders.orEmpty() + (reminder.key to reminder)) }
    }

    override fun get(key: String): FollowUpReminder? = runBlocking {
        configStore.config.first().reminders[key]
    }

    override fun getAll(): List<FollowUpReminder> = runBlocking {
        configStore.config.first().reminders.values.toList()
    }

    override fun remove(key: String) = runBlocking {
        configStore.update { current -> FollowUpConfig(current?.reminders.orEmpty() - key) }
    }
}

internal data class FollowUpConfig(
    val reminders: Map<String, FollowUpReminder> = emptyMap(),
)

internal interface FollowUpConfigStore : ConfigStore<FollowUpConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultFollowUpConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<FollowUpConfig>(provider, FollowUpConfigDefinition()),
    FollowUpConfigStore

private val REMINDERS = ConfigKey.StringKey("reminders")

// One reminder per line, fields separated by tabs. Line breaks and tabs are replaced before writing.
private const val ENTRY_SEPARATOR = "\n"
private const val FIELD_SEPARATOR = "\t"
private const val FIELD_COUNT = 5
private const val DUE_INDEX = 3

internal fun FollowUpReminder.encode(): String = listOf(
    key.clean(),
    accountId.clean(),
    messageIdHeader.clean(),
    dueMillis.toString(),
    subject.clean(),
).joinToString(FIELD_SEPARATOR)

internal fun decodeFollowUpReminder(line: String): FollowUpReminder? {
    val fields = line.split(FIELD_SEPARATOR, limit = FIELD_COUNT)
    val due = fields.getOrNull(DUE_INDEX)?.toLongOrNull()
    val complete = fields.size == FIELD_COUNT && fields[0].isNotEmpty() && fields[2].isNotEmpty()
    return if (!complete || due == null) {
        null
    } else {
        FollowUpReminder(
            key = fields[0],
            accountId = fields[1],
            messageIdHeader = fields[2],
            subject = fields[FIELD_COUNT - 1],
            dueMillis = due,
        )
    }
}

private fun String.clean(): String = replace('\n', ' ').replace('\r', ' ').replace('\t', ' ')

private class FollowUpConfigDefinition : ConfigDefinition<FollowUpConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "follow_up", feature = "reminders")
    override val defaultValue: FollowUpConfig = FollowUpConfig()
    override val keys: List<ConfigKey<*>> = listOf(REMINDERS)
    override val mapper: ConfigMapper<FollowUpConfig> = object : ConfigMapper<FollowUpConfig> {
        override fun toConfig(obj: FollowUpConfig): Config = Config().apply {
            this[REMINDERS] = obj.reminders.values.joinToString(ENTRY_SEPARATOR) { it.encode() }
        }

        override fun fromConfig(config: Config): FollowUpConfig = FollowUpConfig(
            reminders = config[REMINDERS].orEmpty()
                .split(ENTRY_SEPARATOR)
                .mapNotNull { decodeFollowUpReminder(it) }
                .associateBy { it.key },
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
