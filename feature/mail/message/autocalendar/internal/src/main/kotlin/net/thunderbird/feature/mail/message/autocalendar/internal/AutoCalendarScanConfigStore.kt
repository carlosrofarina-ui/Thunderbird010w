package net.thunderbird.feature.mail.message.autocalendar.internal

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
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarScanStore
import net.thunderbird.feature.mail.message.autocalendar.BillPrefilterReason
import net.thunderbird.feature.mail.message.autocalendar.EvaluatedMessage
import net.thunderbird.feature.mail.message.autocalendar.EvaluatedMessages
import net.thunderbird.feature.mail.message.autocalendar.PendingBillMessage
import net.thunderbird.feature.mail.message.autocalendar.PendingBills

internal data class AutoCalendarScanConfig(
    val cursors: Map<String, Long> = emptyMap(),
    val pending: List<PendingBillMessage> = emptyList(),
    val evaluated: List<EvaluatedMessage> = emptyList(),
)

internal interface AutoCalendarScanConfigStore : ConfigStore<AutoCalendarScanConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultAutoCalendarScanConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<AutoCalendarScanConfig>(provider, AutoCalendarScanConfigDefinition()),
    AutoCalendarScanConfigStore

internal class DefaultAutoCalendarScanStore(
    private val configStore: AutoCalendarScanConfigStore,
) : AutoCalendarScanStore {

    override suspend fun getCursor(accountUuid: String): Long? = configStore.config.first().cursors[accountUuid]

    override suspend fun setCursor(accountUuid: String, cursorMillis: Long) {
        configStore.update { current ->
            val config = current ?: AutoCalendarScanConfig()
            config.copy(cursors = config.cursors + (accountUuid to cursorMillis))
        }
    }

    override suspend fun getPending(): List<PendingBillMessage> = configStore.config.first().pending

    override suspend fun addPending(message: PendingBillMessage) {
        configStore.update { current ->
            val config = current ?: AutoCalendarScanConfig()
            if (config.pending.any { it.matches(message.accountUuid, message.messageId) }) {
                config
            } else {
                config.copy(pending = PendingBills.prune(config.pending + message))
            }
        }
    }

    override suspend fun removePending(accountUuid: String, messageId: String) {
        configStore.update { current ->
            val config = current ?: AutoCalendarScanConfig()
            config.copy(pending = config.pending.filterNot { it.matches(accountUuid, messageId) })
        }
    }

    override suspend fun getEvaluated(): List<EvaluatedMessage> = configStore.config.first().evaluated

    override suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long) {
        configStore.update { current ->
            val config = current ?: AutoCalendarScanConfig()
            val already = config.evaluated.mapTo(mutableSetOf()) { it.accountUuid to it.messageId }
            val added = messageIds.distinct()
                .filter { (accountUuid to it) !in already }
                .map { EvaluatedMessage(accountUuid, it, atMillis) }
            config.copy(evaluated = EvaluatedMessages.prune(config.evaluated + added))
        }
    }

    private fun PendingBillMessage.matches(accountUuid: String, messageId: String) =
        this.accountUuid == accountUuid && this.messageId == messageId
}

private val CURSORS = ConfigKey.StringKey("auto_calendar_scan_cursors_json")
private val PENDING = ConfigKey.StringKey("auto_calendar_scan_pending_json")
private val EVALUATED = ConfigKey.StringKey("auto_calendar_scan_evaluated_json")

/** Turns the scan state into JSON and back. Items that cannot be read are dropped instead of failing everything. */
internal object AutoCalendarScanCodec {
    private const val ACCOUNT = "account"
    private const val MESSAGE = "message"
    private const val DATE = "date"
    private const val REASON = "reason"
    private const val RECORDED = "recorded"
    private const val CATEGORY = "category"

    fun encodeCursors(cursors: Map<String, Long>): String = buildJsonObject {
        cursors.forEach { (account, cursor) -> put(account, JsonPrimitive(cursor)) }
    }.toString()

    fun decodeCursors(raw: String): Map<String, Long> {
        val obj = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyMap()
        return obj.mapNotNull { (account, value) ->
            runCatching { value.jsonPrimitive.longOrNull }.getOrNull()?.let { account to it }
        }.toMap()
    }

    fun encodePending(pending: List<PendingBillMessage>): String = buildJsonArray {
        pending.forEach { item ->
            add(
                buildJsonObject {
                    put(ACCOUNT, JsonPrimitive(item.accountUuid))
                    put(MESSAGE, JsonPrimitive(item.messageId))
                    put(DATE, JsonPrimitive(item.dateMillis))
                    put(REASON, JsonPrimitive(item.reason.name))
                    put(RECORDED, JsonPrimitive(item.recordedAtMillis))
                    // Bills have no category field, as before, so the stored data stays readable by older versions.
                    if (item.category != AutoCalendarCategory.BillsAndInvoices) {
                        put(CATEGORY, JsonPrimitive(item.category.key))
                    }
                },
            )
        }
    }.toString()

    fun encodeEvaluated(evaluated: List<EvaluatedMessage>): String = buildJsonArray {
        evaluated.forEach { item ->
            add(
                buildJsonObject {
                    put(ACCOUNT, JsonPrimitive(item.accountUuid))
                    put(MESSAGE, JsonPrimitive(item.messageId))
                    put(RECORDED, JsonPrimitive(item.evaluatedAtMillis))
                },
            )
        }
    }.toString()

    fun decodeEvaluated(raw: String): List<EvaluatedMessage> {
        val array = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull().orEmpty()
        return array.mapNotNull { element ->
            (element as? JsonObject)?.let { obj ->
                val account = obj.text(ACCOUNT)
                val message = obj.text(MESSAGE)
                val at = obj.number(RECORDED)
                if (account != null && message != null && at != null) EvaluatedMessage(account, message, at) else null
            }
        }
    }

    fun decodePending(raw: String): List<PendingBillMessage> {
        val array = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull().orEmpty()
        return array.mapNotNull { element -> (element as? JsonObject)?.toPending() }
    }

    private fun JsonObject.toPending(): PendingBillMessage? {
        val ids = text(ACCOUNT)?.let { account -> text(MESSAGE)?.let { message -> account to message } }
        val times = number(DATE)?.let { date -> number(RECORDED)?.let { recorded -> date to recorded } }
        val reason = text(REASON)?.let { name -> BillPrefilterReason.entries.firstOrNull { it.name == name } }
        // No category (data saved before meetings existed) means a bill; an unknown one is dropped.
        val rawCategory = text(CATEGORY)
        val category = if (rawCategory == null) {
            AutoCalendarCategory.BillsAndInvoices
        } else {
            AutoCalendarCategory.fromKey(rawCategory)
        }
        return category?.let {
            if (ids != null && times != null && reason != null) {
                PendingBillMessage(ids.first, ids.second, times.first, reason, times.second, it)
            } else {
                null
            }
        }
    }

    private fun JsonObject.text(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }
        .getOrNull()

    private fun JsonObject.number(key: String): Long? = runCatching { this[key]?.jsonPrimitive?.longOrNull }
        .getOrNull()
}

private class AutoCalendarScanConfigDefinition : ConfigDefinition<AutoCalendarScanConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "auto_calendar_scan", feature = "scan")
    override val defaultValue: AutoCalendarScanConfig = AutoCalendarScanConfig()
    override val keys: List<ConfigKey<*>> = listOf(CURSORS, PENDING, EVALUATED)
    override val mapper: ConfigMapper<AutoCalendarScanConfig> = object : ConfigMapper<AutoCalendarScanConfig> {
        override fun toConfig(obj: AutoCalendarScanConfig): Config = Config().apply {
            this[CURSORS] = AutoCalendarScanCodec.encodeCursors(obj.cursors)
            this[PENDING] = AutoCalendarScanCodec.encodePending(obj.pending)
            this[EVALUATED] = AutoCalendarScanCodec.encodeEvaluated(obj.evaluated)
        }

        override fun fromConfig(config: Config): AutoCalendarScanConfig = AutoCalendarScanConfig(
            cursors = config[CURSORS]?.let { AutoCalendarScanCodec.decodeCursors(it) }.orEmpty(),
            pending = config[PENDING]?.let { AutoCalendarScanCodec.decodePending(it) }.orEmpty(),
            evaluated = config[EVALUATED]?.let { AutoCalendarScanCodec.decodeEvaluated(it) }.orEmpty(),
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
