package net.thunderbird.feature.mail.message.autocalendar.internal

import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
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
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTasks

internal data class EmailTaskConfig(
    val tasks: List<EmailTask> = emptyList(),
)

internal interface EmailTaskConfigStore : ConfigStore<EmailTaskConfig>

/** Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app. */
internal class DefaultEmailTaskConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<EmailTaskConfig>(provider, EmailTaskConfigDefinition()),
    EmailTaskConfigStore

internal class DefaultEmailTaskStore(
    private val configStore: EmailTaskConfigStore,
    private val clock: () -> Long = System::currentTimeMillis,
) : EmailTaskStore {

    override suspend fun getAll(): List<EmailTask> = configStore.config.first().tasks

    override suspend fun get(id: String): EmailTask? = getAll().firstOrNull { it.id == id }

    override suspend fun putAll(tasks: List<EmailTask>) {
        configStore.update { current ->
            EmailTaskConfig(tasks = EmailTasks.merge(current?.tasks.orEmpty(), tasks))
        }
    }

    override suspend fun updateStatus(id: String, status: EmailTaskStatus) {
        updateAll { task ->
            when {
                task.id != id -> task

                status == EmailTaskStatus.Done -> task.copy(
                    status = status,
                    completedAtMillis = task.completedAtMillis ?: clock(),
                )

                else -> task.copy(status = status, completedAtMillis = null)
            }
        }
    }

    override suspend fun markNotified(ids: Collection<String>, dueDate: LocalDate) {
        updateAll { task ->
            if (task.id in ids && task.dueDate == dueDate) task.copy(notifiedForDueDate = dueDate) else task
        }
    }

    override suspend fun remove(id: String) {
        configStore.update { current ->
            EmailTaskConfig(tasks = current?.tasks.orEmpty().filterNot { it.id == id })
        }
    }

    private suspend fun updateAll(transform: (EmailTask) -> EmailTask) {
        configStore.update { current ->
            EmailTaskConfig(tasks = current?.tasks.orEmpty().map(transform))
        }
    }
}

private val TASKS = ConfigKey.StringKey("email_tasks_json")

/** Turns the tasks into JSON and back. Tasks that cannot be read are dropped instead of failing everything. */
internal object EmailTaskCodec {
    private const val ID = "id"
    private const val ACCOUNT = "account"
    private const val MESSAGE = "message"
    private const val DESCRIPTION = "description"
    private const val DUE = "due"
    private const val SENDER = "sender"
    private const val SUBJECT = "subject"
    private const val STATUS = "status"
    private const val CREATED = "created"
    private const val NOTIFIED = "notified"
    private const val COMPLETED = "completed"

    fun encode(tasks: List<EmailTask>): String = buildJsonArray {
        tasks.forEach { task ->
            add(
                buildJsonObject {
                    put(ID, JsonPrimitive(task.id))
                    put(ACCOUNT, JsonPrimitive(task.accountUuid))
                    put(MESSAGE, JsonPrimitive(task.messageId))
                    put(DESCRIPTION, JsonPrimitive(task.description))
                    task.dueDate?.let { put(DUE, JsonPrimitive(it.toString())) }
                    put(SENDER, JsonPrimitive(task.sender))
                    put(SUBJECT, JsonPrimitive(task.subject))
                    put(STATUS, JsonPrimitive(task.status.name))
                    put(CREATED, JsonPrimitive(task.createdAtMillis))
                    task.notifiedForDueDate?.let { put(NOTIFIED, JsonPrimitive(it.toString())) }
                    task.completedAtMillis?.let { put(COMPLETED, JsonPrimitive(it)) }
                },
            )
        }
    }.toString()

    fun decode(raw: String): List<EmailTask> {
        val array = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull().orEmpty()
        return array.mapNotNull { element -> (element as? JsonObject)?.toTask() }
    }

    @Suppress("ReturnCount")
    private fun JsonObject.toTask(): EmailTask? {
        val id = text(ID) ?: return null
        val account = text(ACCOUNT) ?: return null
        val message = text(MESSAGE) ?: return null
        val description = text(DESCRIPTION) ?: return null
        val status = text(STATUS)
            ?.let { name -> EmailTaskStatus.entries.firstOrNull { it.name == name } }
            ?: return null
        val created = this[CREATED]?.jsonPrimitive?.longOrNull ?: return null
        return EmailTask(
            id = id,
            accountUuid = account,
            messageId = message,
            description = description,
            dueDate = text(DUE)?.let(::parseDate),
            sender = text(SENDER).orEmpty(),
            subject = text(SUBJECT).orEmpty(),
            status = status,
            createdAtMillis = created,
            notifiedForDueDate = text(NOTIFIED)?.let(::parseDate),
            completedAtMillis = this[COMPLETED]?.jsonPrimitive?.longOrNull,
        )
    }

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    private fun parseDate(value: String): LocalDate? = try {
        LocalDate.parse(value)
    } catch (ignored: DateTimeParseException) {
        // Unreadable stored date: the task keeps no deadline.
        null
    }
}

private class EmailTaskConfigDefinition : ConfigDefinition<EmailTaskConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "email_tasks", feature = "tasks")
    override val defaultValue: EmailTaskConfig = EmailTaskConfig()
    override val keys: List<ConfigKey<*>> = listOf(TASKS)
    override val mapper: ConfigMapper<EmailTaskConfig> = object : ConfigMapper<EmailTaskConfig> {
        override fun toConfig(obj: EmailTaskConfig): Config = Config().apply {
            this[TASKS] = EmailTaskCodec.encode(obj.tasks)
        }

        override fun fromConfig(config: Config): EmailTaskConfig = EmailTaskConfig(
            tasks = config[TASKS]?.let { EmailTaskCodec.decode(it) }.orEmpty(),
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
