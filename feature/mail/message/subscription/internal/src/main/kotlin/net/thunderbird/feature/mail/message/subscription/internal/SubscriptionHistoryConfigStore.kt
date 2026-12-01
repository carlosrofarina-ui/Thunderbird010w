package net.thunderbird.feature.mail.message.subscription.internal

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import net.thunderbird.feature.mail.message.subscription.CancelledSubscription
import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore
import net.thunderbird.feature.mail.message.subscription.SubscriptionKey

internal const val MAX_HISTORY_ENTRIES = 500

internal data class SubscriptionHistoryConfig(
    val entries: List<CancelledSubscription> = emptyList(),
)

internal interface SubscriptionHistoryConfigStore : ConfigStore<SubscriptionHistoryConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultSubscriptionHistoryConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<SubscriptionHistoryConfig>(provider, SubscriptionHistoryConfigDefinition()),
    SubscriptionHistoryConfigStore

internal class DefaultSubscriptionHistoryStore(
    private val configStore: SubscriptionHistoryConfigStore,
) : SubscriptionHistoryStore {

    override fun all(): List<CancelledSubscription> = runBlocking {
        configStore.config.first().entries.sortedByDescending { it.cancelledAtMillis }
    }

    override fun record(accountId: String, address: String, cancelledAtMillis: Long) = runBlocking {
        val entry = CancelledSubscription(
            key = SubscriptionKey.of(accountId, address),
            accountId = accountId,
            address = address.lowercase(),
            cancelledAtMillis = cancelledAtMillis,
        )
        configStore.update { current ->
            SubscriptionHistoryConfig(
                entries = (listOf(entry) + current.entries.filterNot { it.key == entry.key })
                    .take(MAX_HISTORY_ENTRIES),
            )
        }
    }

    override fun clear() = runBlocking {
        configStore.update { SubscriptionHistoryConfig() }
    }
}

private val HISTORY = ConfigKey.StringKey("history_json")

internal object SubscriptionHistoryCodec {
    private const val KEY = "key"
    private const val ACCOUNT_ID = "accountId"
    private const val ADDRESS = "address"
    private const val CANCELLED_AT = "cancelledAt"

    fun encode(entries: List<CancelledSubscription>): String = buildJsonArray {
        entries.forEach { entry ->
            add(
                buildJsonObject {
                    put(KEY, JsonPrimitive(entry.key))
                    put(ACCOUNT_ID, JsonPrimitive(entry.accountId))
                    put(ADDRESS, JsonPrimitive(entry.address))
                    put(CANCELLED_AT, JsonPrimitive(entry.cancelledAtMillis))
                },
            )
        }
    }.toString()

    fun decode(raw: String): List<CancelledSubscription> {
        val array = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull().orEmpty()
        return array.mapNotNull { element -> (element as? JsonObject)?.toEntry() }
    }

    private fun JsonObject.toEntry(): CancelledSubscription? {
        val key = this[KEY]?.jsonPrimitive?.contentOrNull
        val accountId = this[ACCOUNT_ID]?.jsonPrimitive?.contentOrNull
        val address = this[ADDRESS]?.jsonPrimitive?.contentOrNull
        val cancelledAt = this[CANCELLED_AT]?.jsonPrimitive?.longOrNull
        return if (key != null && accountId != null && address != null && cancelledAt != null) {
            CancelledSubscription(key, accountId, address, cancelledAt)
        } else {
            null
        }
    }
}

private class SubscriptionHistoryConfigDefinition : ConfigDefinition<SubscriptionHistoryConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "subscriptions", feature = "history")
    override val defaultValue: SubscriptionHistoryConfig = SubscriptionHistoryConfig()
    override val keys: List<ConfigKey<*>> = listOf(HISTORY)
    override val mapper: ConfigMapper<SubscriptionHistoryConfig> = object : ConfigMapper<SubscriptionHistoryConfig> {
        override fun toConfig(obj: SubscriptionHistoryConfig): Config = Config().apply {
            this[HISTORY] = SubscriptionHistoryCodec.encode(obj.entries)
        }

        override fun fromConfig(config: Config): SubscriptionHistoryConfig {
            val raw = config[HISTORY] ?: return SubscriptionHistoryConfig()
            return SubscriptionHistoryConfig(entries = SubscriptionHistoryCodec.decode(raw))
        }
    }
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}
