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
import net.thunderbird.feature.mail.message.rule.EvaluatedRuleMessage
import net.thunderbird.feature.mail.message.rule.RuleScanStore

internal data class RuleScanConfig(
    val cursors: Map<String, Long> = emptyMap(),
    val evaluated: List<EvaluatedRuleMessage> = emptyList(),
)

internal interface RuleScanConfigStore : ConfigStore<RuleScanConfig>

internal class DefaultRuleScanConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<RuleScanConfig>(provider, RuleScanConfigDefinition()),
    RuleScanConfigStore

internal class DefaultRuleScanStore(
    private val configStore: RuleScanConfigStore,
) : RuleScanStore {

    override suspend fun getCursor(accountUuid: String): Long? =
        configStore.config.first().cursors[accountUuid]

    override suspend fun setCursor(accountUuid: String, cursorMillis: Long) {
        configStore.update { current ->
            val config = current ?: RuleScanConfig()
            config.copy(cursors = config.cursors + (accountUuid to cursorMillis))
        }
    }

    override suspend fun getEvaluated(): List<EvaluatedRuleMessage> = configStore.config.first().evaluated

    override suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long) {
        configStore.update { current ->
            val config = current ?: RuleScanConfig()
            val already = config.evaluated.mapTo(mutableSetOf()) { it.accountUuid to it.messageId }
            val added = messageIds.distinct()
                .filter { (accountUuid to it) !in already }
                .map { EvaluatedRuleMessage(accountUuid, it, atMillis) }
            config.copy(evaluated = prune(config.evaluated + added))
        }
    }

    private fun prune(evaluated: List<EvaluatedRuleMessage>): List<EvaluatedRuleMessage> =
        if (evaluated.size <= MAX_EVALUATED) {
            evaluated
        } else {
            evaluated.sortedByDescending { it.evaluatedAtMillis }.take(MAX_EVALUATED)
        }

    private companion object {
        private const val MAX_EVALUATED = 1000
    }
}

private val CURSORS = ConfigKey.StringKey("mail_rule_scan_cursors_json")
private val EVALUATED = ConfigKey.StringKey("mail_rule_scan_evaluated_json")

internal object RuleScanCodec {
    private const val ACCOUNT = "account"
    private const val MESSAGE = "message"
    private const val EVALUATED_AT = "evaluatedAt"

    fun encodeCursors(cursors: Map<String, Long>): String = buildJsonObject {
        cursors.forEach { (account, cursor) -> put(account, JsonPrimitive(cursor)) }
    }.toString()

    fun decodeCursors(raw: String): Map<String, Long> {
        val obj = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyMap()
        return obj.mapNotNull { (account, value) ->
            runCatching { value.jsonPrimitive.longOrNull }.getOrNull()?.let { account to it }
        }.toMap()
    }

    fun encodeEvaluated(evaluated: List<EvaluatedRuleMessage>): String = buildJsonArray {
        evaluated.forEach { item ->
            add(
                buildJsonObject {
                    put(ACCOUNT, JsonPrimitive(item.accountUuid))
                    put(MESSAGE, JsonPrimitive(item.messageId))
                    put(EVALUATED_AT, JsonPrimitive(item.evaluatedAtMillis))
                },
            )
        }
    }.toString()

    fun decodeEvaluated(raw: String): List<EvaluatedRuleMessage> {
        val array = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull().orEmpty()
        return array.mapNotNull { element ->
            (element as? JsonObject)?.let { obj ->
                val account = obj.text(ACCOUNT)
                val message = obj.text(MESSAGE)
                val at = obj.number(EVALUATED_AT)
                if (account != null && message != null && at != null) {
                    EvaluatedRuleMessage(account, message, at)
                } else {
                    null
                }
            }
        }
    }

    private fun JsonObject.text(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }
        .getOrNull()

    private fun JsonObject.number(key: String): Long? = runCatching { this[key]?.jsonPrimitive?.longOrNull }
        .getOrNull()
}

private class RuleScanConfigDefinition : ConfigDefinition<RuleScanConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "mail_rule_scan", feature = "scan")
    override val defaultValue: RuleScanConfig = RuleScanConfig()
    override val keys: List<ConfigKey<*>> = listOf(CURSORS, EVALUATED)
    override val mapper: ConfigMapper<RuleScanConfig> = object : ConfigMapper<RuleScanConfig> {
        override fun toConfig(obj: RuleScanConfig): Config = Config().apply {
            this[CURSORS] = RuleScanCodec.encodeCursors(obj.cursors)
            this[EVALUATED] = RuleScanCodec.encodeEvaluated(obj.evaluated)
        }

        override fun fromConfig(config: Config): RuleScanConfig = RuleScanConfig(
            cursors = config[CURSORS]?.let { RuleScanCodec.decodeCursors(it) }.orEmpty(),
            evaluated = config[EVALUATED]?.let { RuleScanCodec.decodeEvaluated(it) }.orEmpty(),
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
