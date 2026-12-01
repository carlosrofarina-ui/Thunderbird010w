package net.thunderbird.feature.mail.message.autocalendar.internal

import kotlinx.coroutines.flow.first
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
import net.thunderbird.feature.mail.message.autocalendar.EvaluatedMessage
import net.thunderbird.feature.mail.message.autocalendar.EvaluatedMessages
import net.thunderbird.feature.mail.message.autocalendar.PendingBillMessage
import net.thunderbird.feature.mail.message.autocalendar.PendingBills
import net.thunderbird.feature.mail.message.autocalendar.TaskScanStore

internal data class TaskScanConfig(
    val cursors: Map<String, Long> = emptyMap(),
    val pending: List<PendingBillMessage> = emptyList(),
    val evaluated: List<EvaluatedMessage> = emptyList(),
)

internal interface TaskScanConfigStore : ConfigStore<TaskScanConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app. This keeps the
 * task cursors and the ones of the automatic calendar independent.
 */
internal class DefaultTaskScanConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<TaskScanConfig>(provider, TaskScanConfigDefinition()),
    TaskScanConfigStore

internal class DefaultTaskScanStore(
    private val configStore: TaskScanConfigStore,
) : TaskScanStore {

    override suspend fun getCursor(accountUuid: String): Long? = configStore.config.first().cursors[accountUuid]

    override suspend fun setCursor(accountUuid: String, cursorMillis: Long) {
        configStore.update { current ->
            val config = current ?: TaskScanConfig()
            config.copy(cursors = config.cursors + (accountUuid to cursorMillis))
        }
    }

    override suspend fun getPending(): List<PendingBillMessage> = configStore.config.first().pending

    override suspend fun addPending(message: PendingBillMessage) {
        configStore.update { current ->
            val config = current ?: TaskScanConfig()
            if (config.pending.any { it.matches(message.accountUuid, message.messageId) }) {
                config
            } else {
                config.copy(pending = PendingBills.prune(config.pending + message))
            }
        }
    }

    override suspend fun removePending(accountUuid: String, messageId: String) {
        configStore.update { current ->
            val config = current ?: TaskScanConfig()
            config.copy(pending = config.pending.filterNot { it.matches(accountUuid, messageId) })
        }
    }

    override suspend fun getEvaluated(): List<EvaluatedMessage> = configStore.config.first().evaluated

    override suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long) {
        configStore.update { current ->
            val config = current ?: TaskScanConfig()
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

private val CURSORS = ConfigKey.StringKey("task_scan_cursors_json")
private val PENDING = ConfigKey.StringKey("task_scan_pending_json")
private val EVALUATED = ConfigKey.StringKey("task_scan_evaluated_json")

/**
 * Stores the scan state as JSON, with the same shape as the automatic calendar. The codec is shared so both stay
 * readable and no extra format has to be maintained.
 */
private class TaskScanConfigDefinition : ConfigDefinition<TaskScanConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "task_scan", feature = "scan")
    override val defaultValue: TaskScanConfig = TaskScanConfig()
    override val keys: List<ConfigKey<*>> = listOf(CURSORS, PENDING, EVALUATED)
    override val mapper: ConfigMapper<TaskScanConfig> = object : ConfigMapper<TaskScanConfig> {
        override fun toConfig(obj: TaskScanConfig): Config = Config().apply {
            this[CURSORS] = AutoCalendarScanCodec.encodeCursors(obj.cursors)
            this[PENDING] = AutoCalendarScanCodec.encodePending(obj.pending)
            this[EVALUATED] = AutoCalendarScanCodec.encodeEvaluated(obj.evaluated)
        }

        override fun fromConfig(config: Config): TaskScanConfig = TaskScanConfig(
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
