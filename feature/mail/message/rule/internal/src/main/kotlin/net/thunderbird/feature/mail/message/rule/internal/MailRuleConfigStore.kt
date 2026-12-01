package net.thunderbird.feature.mail.message.rule.internal

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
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
import net.thunderbird.feature.mail.message.rule.MailRule
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions

internal data class MailRuleConfig(
    val rules: List<MailRule> = emptyList(),
)

internal interface MailRuleConfigStore : ConfigStore<MailRuleConfig>

/** Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app. */
internal class DefaultMailRuleConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<MailRuleConfig>(provider, MailRuleConfigDefinition()),
    MailRuleConfigStore

internal class DefaultMailRuleStore(
    private val configStore: MailRuleConfigStore,
) : MailRuleStore {

    override val rules: Flow<List<MailRule>> = configStore.config.map { it.rules }

    override suspend fun getAll(): List<MailRule> = configStore.config.first().rules

    override suspend fun save(rule: MailRule) {
        configStore.update { current ->
            val config = current ?: MailRuleConfig()
            val existing = config.rules.indexOfFirst { it.id == rule.id }
            val updated = if (existing >= 0) {
                config.rules.toMutableList().apply { this[existing] = rule }
            } else {
                config.rules + rule
            }
            config.copy(rules = updated)
        }
    }

    override suspend fun setEnabled(id: String, enabled: Boolean) {
        configStore.update { current ->
            val config = current ?: MailRuleConfig()
            config.copy(rules = config.rules.map { if (it.id == id) it.copy(isEnabled = enabled) else it })
        }
    }

    override suspend fun delete(id: String) {
        configStore.update { current ->
            val config = current ?: MailRuleConfig()
            config.copy(rules = config.rules.filterNot { it.id == id })
        }
    }
}

private val RULES = ConfigKey.StringKey("mail_rules_json")

/** Turns the rules into JSON and back. Items that cannot be read are dropped instead of failing everything. */
internal object MailRuleCodec {
    private const val ID = "id"
    private const val TITLE = "title"
    private const val DESCRIPTION = "description"
    private const val ENABLED = "enabled"
    private const val CREATED = "created"
    private const val CONDITIONS = "conditions"
    private const val SENDERS = "senders"
    private const val SUBJECT_WORDS = "subjectWords"
    private const val HAS_ATTACHMENT = "hasAttachment"
    private const val SEMANTIC = "semanticCategory"
    private const val ACTION = "action"
    private const val TYPE = "type"
    private const val FOLDER = "folder"

    fun encode(rules: List<MailRule>): String = buildJsonArray {
        rules.forEach { rule ->
            add(
                buildJsonObject {
                    put(ID, JsonPrimitive(rule.id))
                    put(TITLE, JsonPrimitive(rule.title))
                    put(DESCRIPTION, JsonPrimitive(rule.description))
                    put(ENABLED, JsonPrimitive(rule.isEnabled))
                    put(CREATED, JsonPrimitive(rule.createdAtMillis))
                    put(
                        CONDITIONS,
                        buildJsonObject {
                            put(SENDERS, stringArray(rule.conditions.senders))
                            put(SUBJECT_WORDS, stringArray(rule.conditions.subjectWords))
                            rule.conditions.hasAttachment?.let { put(HAS_ATTACHMENT, JsonPrimitive(it)) }
                            rule.conditions.semanticCategory?.let { put(SEMANTIC, JsonPrimitive(it)) }
                        },
                    )
                    put(
                        ACTION,
                        buildJsonObject {
                            when (val action = rule.action) {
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
                },
            )
        }
    }.toString()

    fun decode(raw: String): List<MailRule> {
        val array = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull().orEmpty()
        return array.mapNotNull { element -> (element as? JsonObject)?.toRule() }
    }

    private fun JsonObject.toRule(): MailRule? {
        val id = text(ID)
        val conditions = (this[CONDITIONS] as? JsonObject)?.toConditions()
        val action = (this[ACTION] as? JsonObject)?.toAction()
        if (id == null || conditions == null || action == null) return null
        return if (!conditions.isUsable) {
            null
        } else {
            MailRule(
                id = id,
                title = text(TITLE).orEmpty().ifBlank { id },
                description = text(DESCRIPTION).orEmpty(),
                conditions = conditions,
                action = action,
                isEnabled = boolean(ENABLED) ?: true,
                createdAtMillis = number(CREATED) ?: 0L,
            )
        }
    }

    private fun JsonObject.toConditions(): RuleConditions = RuleConditions(
        senders = stringList(SENDERS),
        subjectWords = stringList(SUBJECT_WORDS),
        hasAttachment = boolean(HAS_ATTACHMENT),
        semanticCategory = text(SEMANTIC)?.takeIf { it.isNotBlank() },
    )

    private fun JsonObject.toAction(): RuleAction? = when (text(TYPE)) {
        "MOVE" -> text(FOLDER)?.takeIf { it.isNotBlank() }?.let { RuleAction.MoveToFolder(it) }
        "MARK_READ" -> RuleAction.MarkAsRead
        "STAR" -> RuleAction.Star
        "ARCHIVE" -> RuleAction.Archive
        else -> null
    }

    private fun stringArray(values: List<String>): JsonArray = buildJsonArray {
        values.forEach { add(JsonPrimitive(it)) }
    }

    private fun JsonObject.text(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }
        .getOrNull()

    private fun JsonObject.boolean(key: String): Boolean? = runCatching { this[key]?.jsonPrimitive?.booleanOrNull }
        .getOrNull()

    private fun JsonObject.number(key: String): Long? = runCatching { this[key]?.jsonPrimitive?.longOrNull }
        .getOrNull()

    private fun JsonObject.stringList(key: String): List<String> = runCatching {
        (this[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }
    }.getOrNull().orEmpty()
}

private class MailRuleConfigDefinition : ConfigDefinition<MailRuleConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "mail_rules", feature = "rules")
    override val defaultValue: MailRuleConfig = MailRuleConfig()
    override val keys: List<ConfigKey<*>> = listOf(RULES)
    override val mapper: ConfigMapper<MailRuleConfig> = object : ConfigMapper<MailRuleConfig> {
        override fun toConfig(obj: MailRuleConfig): Config = Config().apply {
            this[RULES] = MailRuleCodec.encode(obj.rules)
        }

        override fun fromConfig(config: Config): MailRuleConfig = MailRuleConfig(
            rules = config[RULES]?.let { MailRuleCodec.decode(it) }.orEmpty(),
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
