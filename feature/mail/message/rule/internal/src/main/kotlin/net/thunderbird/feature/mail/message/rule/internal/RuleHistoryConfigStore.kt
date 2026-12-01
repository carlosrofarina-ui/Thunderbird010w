package net.thunderbird.feature.mail.message.rule.internal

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
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleHistoryEntry
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore

internal data class RuleHistoryConfig(
    val entries: List<RuleHistoryEntry> = emptyList(),
)

internal interface RuleHistoryConfigStore : ConfigStore<RuleHistoryConfig>

internal class DefaultRuleHistoryConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<RuleHistoryConfig>(provider, RuleHistoryConfigDefinition()),
    RuleHistoryConfigStore

internal class DefaultRuleHistoryStore(
    private val configStore: RuleHistoryConfigStore,
) : RuleHistoryStore {

    override suspend fun getAll(): List<RuleHistoryEntry> =
        configStore.config.first().entries.sortedByDescending { it.appliedAtMillis }

    override suspend fun add(entry: RuleHistoryEntry) {
        configStore.update { current ->
            val config = current ?: RuleHistoryConfig()
            val entries = (config.entries + entry)
                .sortedByDescending { it.appliedAtMillis }
                .take(RuleHistoryStore.MAX_ENTRIES)
            config.copy(entries = entries)
        }
    }

    override suspend fun markUndone(id: String, atMillis: Long) {
        configStore.update { current ->
            val config = current ?: RuleHistoryConfig()
            config.copy(
                entries = config.entries.map { entry ->
                    if (entry.id == id) entry.copy(undoneAtMillis = atMillis) else entry
                },
            )
        }
    }
}

private val HISTORY = ConfigKey.StringKey("mail_rule_history_json")

internal object RuleHistoryCodec {
    private const val ID = "id"
    private const val RULE_ID = "ruleId"
    private const val RULE_TITLE = "ruleTitle"
    private const val ACCOUNT = "account"
    private const val MESSAGE = "message"
    private const val SUBJECT = "subject"
    private const val SENDER = "sender"
    private const val ACTION = "action"
    private const val TYPE = "type"
    private const val FOLDER = "folder"
    private const val SOURCE = "source"
    private const val TARGET = "target"
    private const val RFC_MESSAGE_ID = "rfcMessageId"
    private const val APPLIED = "applied"
    private const val UNDONE = "undone"

    fun encode(entries: List<RuleHistoryEntry>): String = buildJsonArray {
        entries.forEach { entry ->
            add(
                buildJsonObject {
                    put(ID, JsonPrimitive(entry.id))
                    put(RULE_ID, JsonPrimitive(entry.ruleId))
                    put(RULE_TITLE, JsonPrimitive(entry.ruleTitle))
                    put(ACCOUNT, JsonPrimitive(entry.accountUuid))
                    put(MESSAGE, JsonPrimitive(entry.messageId))
                    put(SUBJECT, JsonPrimitive(entry.messageSubject))
                    put(SENDER, JsonPrimitive(entry.sender))
                    put(
                        ACTION,
                        buildJsonObject {
                            when (val action = entry.action) {
                                is RuleAction.MoveToFolder -> {
                                    put(TYPE, JsonPrimitive("MOVE"))
                                    put(FOLDER, JsonPrimitive(action.folder))
                                }

                                RuleAction.MarkAsRead -> put(TYPE, JsonPrimitive("MARK_READ"))

                                RuleAction.Star -> put(TYPE, JsonPrimitive("STAR"))

                                RuleAction.Archive -> put(TYPE, JsonPrimitive("ARCHIVE"))
                            }
                        },
                    )
                    put(SOURCE, JsonPrimitive(entry.sourceFolderId))
                    entry.targetFolderId?.let { put(TARGET, JsonPrimitive(it)) }
                    entry.rfcMessageId?.let { put(RFC_MESSAGE_ID, JsonPrimitive(it)) }
                    put(APPLIED, JsonPrimitive(entry.appliedAtMillis))
                    entry.undoneAtMillis?.let { put(UNDONE, JsonPrimitive(it)) }
                },
            )
        }
    }.toString()

    fun decode(raw: String): List<RuleHistoryEntry> {
        val array = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull().orEmpty()
        return array.mapNotNull { element -> (element as? JsonObject)?.toEntry() }
    }

    @Suppress("ReturnCount", "ComplexCondition")
    private fun JsonObject.toEntry(): RuleHistoryEntry? {
        val id = text(ID)
        val ruleId = text(RULE_ID)
        val account = text(ACCOUNT)
        val message = text(MESSAGE)
        val applied = number(APPLIED)
        val action = (this[ACTION] as? JsonObject)?.toAction()
        return if (id == null || ruleId == null || account == null || message == null || applied == null ||
            action == null
        ) {
            null
        } else {
            RuleHistoryEntry(
                id = id,
                ruleId = ruleId,
                ruleTitle = text(RULE_TITLE).orEmpty(),
                accountUuid = account,
                messageId = message,
                messageSubject = text(SUBJECT).orEmpty(),
                sender = text(SENDER).orEmpty(),
                action = action,
                sourceFolderId = number(SOURCE) ?: 0L,
                targetFolderId = number(TARGET),
                rfcMessageId = text(RFC_MESSAGE_ID),
                appliedAtMillis = applied,
                undoneAtMillis = number(UNDONE),
            )
        }
    }

    private fun JsonObject.toAction(): RuleAction? = when (text(TYPE)) {
        "MOVE" -> text(FOLDER)?.takeIf { it.isNotBlank() }?.let { RuleAction.MoveToFolder(it) }
        "MARK_READ" -> RuleAction.MarkAsRead
        "STAR" -> RuleAction.Star
        "ARCHIVE" -> RuleAction.Archive
        else -> null
    }

    private fun JsonObject.text(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }
        .getOrNull()

    private fun JsonObject.number(key: String): Long? = runCatching { this[key]?.jsonPrimitive?.longOrNull }
        .getOrNull()
}

private class RuleHistoryConfigDefinition : ConfigDefinition<RuleHistoryConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "mail_rule_history", feature = "history")
    override val defaultValue: RuleHistoryConfig = RuleHistoryConfig()
    override val keys: List<ConfigKey<*>> = listOf(HISTORY)
    override val mapper: ConfigMapper<RuleHistoryConfig> = object : ConfigMapper<RuleHistoryConfig> {
        override fun toConfig(obj: RuleHistoryConfig): Config = Config().apply {
            this[HISTORY] = RuleHistoryCodec.encode(obj.entries)
        }

        override fun fromConfig(config: Config): RuleHistoryConfig = RuleHistoryConfig(
            entries = config[HISTORY]?.let { RuleHistoryCodec.decode(it) }.orEmpty(),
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
