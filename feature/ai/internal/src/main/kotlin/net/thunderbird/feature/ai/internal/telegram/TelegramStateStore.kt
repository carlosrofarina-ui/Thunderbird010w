package net.thunderbird.feature.ai.internal.telegram

import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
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
import net.thunderbird.feature.ai.telegram.TelegramAlertType

internal data class TelegramStateConfig(
    val lastUpdateId: Long = 0L,
    val targetsJson: String = EMPTY_OBJECT,
    val forwardedKeysJson: String = EMPTY_ARRAY,
) {
    private companion object {
        const val EMPTY_OBJECT = "{}"
        const val EMPTY_ARRAY = "[]"
    }
}

/** A message the app forwarded, so a reply to it in the chat can find the original message. */
internal data class TelegramForwardTarget(
    val messageKey: String,
    val alertType: TelegramAlertType,
)

internal interface TelegramStateStore {
    suspend fun lastUpdateId(): Long

    suspend fun setLastUpdateId(updateId: Long)

    suspend fun saveTarget(telegramMessageId: Long, target: TelegramForwardTarget)

    suspend fun target(telegramMessageId: Long): TelegramForwardTarget?

    suspend fun isForwarded(key: String): Boolean

    suspend fun markForwarded(key: String): Boolean
}

internal class DefaultTelegramStateStore(
    private val configStore: TelegramStateConfigStore,
) : TelegramStateStore {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    override suspend fun lastUpdateId(): Long = configStore.config.first().lastUpdateId

    override suspend fun setLastUpdateId(updateId: Long) {
        configStore.update { current -> (current ?: TelegramStateConfig()).copy(lastUpdateId = updateId) }
    }

    override suspend fun saveTarget(telegramMessageId: Long, target: TelegramForwardTarget) {
        configStore.update { current ->
            val state = current ?: TelegramStateConfig()
            val targets = decodeTargets(state.targetsJson).toMutableMap()
            targets[telegramMessageId.toString()] = StoredTarget(target.messageKey, target.alertType.name)
            state.copy(targetsJson = json.encodeToString(TargetsWrapper.serializer(), TargetsWrapper(targets)))
        }
    }

    @Suppress("ReturnCount")
    override suspend fun target(telegramMessageId: Long): TelegramForwardTarget? {
        val stored = decodeTargets(configStore.config.first().targetsJson)[telegramMessageId.toString()] ?: return null
        val type = runCatching { TelegramAlertType.valueOf(stored.alertType) }.getOrNull() ?: return null
        return TelegramForwardTarget(stored.messageKey, type)
    }

    override suspend fun isForwarded(key: String): Boolean =
        key in decodeForwarded(configStore.config.first().forwardedKeysJson)

    override suspend fun markForwarded(key: String): Boolean {
        var wasNew = false
        configStore.update { current ->
            val state = current ?: TelegramStateConfig()
            val keys = decodeForwarded(state.forwardedKeysJson).toMutableSet()
            if (keys.add(key)) {
                wasNew = true
                state.copy(
                    forwardedKeysJson = json.encodeToString(
                        ForwardedWrapper.serializer(),
                        ForwardedWrapper(keys.toList()),
                    ),
                )
            } else {
                state
            }
        }
        return wasNew
    }

    private fun decodeTargets(jsonText: String): Map<String, StoredTarget> = decodeOr(jsonText) {
        json.decodeFromString(TargetsWrapper.serializer(), it).targets
    }.orEmpty()

    private fun decodeForwarded(jsonText: String): Set<String> = decodeOr(jsonText) {
        json.decodeFromString(ForwardedWrapper.serializer(), it).keys.toSet()
    }.orEmpty()

    private fun <T> decodeOr(jsonText: String, decode: (String) -> T): T? {
        return try {
            decode(jsonText)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    @Serializable
    private data class StoredTarget(
        val messageKey: String,
        val alertType: String,
    )

    @Serializable
    private data class TargetsWrapper(
        val targets: Map<String, StoredTarget> = emptyMap(),
    )

    @Serializable
    private data class ForwardedWrapper(
        val keys: List<String> = emptyList(),
    )
}

internal interface TelegramStateConfigStore : ConfigStore<TelegramStateConfig>

internal class DefaultTelegramStateConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<TelegramStateConfig>(provider, TelegramStateConfigDefinition()),
    TelegramStateConfigStore

private object TelegramStateConfigKeys {
    val LAST_UPDATE_ID = ConfigKey.LongKey("ai_telegram_last_update_id")
    val TARGETS = ConfigKey.StringKey("ai_telegram_targets")
    val FORWARDED_KEYS = ConfigKey.StringKey("ai_telegram_forwarded_keys")
}

private class TelegramStateConfigDefinition : ConfigDefinition<TelegramStateConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "ai", feature = "telegram")
    override val defaultValue: TelegramStateConfig = TelegramStateConfig()
    override val keys: List<ConfigKey<*>> = listOf(
        TelegramStateConfigKeys.LAST_UPDATE_ID,
        TelegramStateConfigKeys.TARGETS,
        TelegramStateConfigKeys.FORWARDED_KEYS,
    )
    override val mapper: ConfigMapper<TelegramStateConfig> = TelegramStateConfigMapper()
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}

private class TelegramStateConfigMapper : ConfigMapper<TelegramStateConfig> {
    override fun toConfig(obj: TelegramStateConfig): Config = Config().apply {
        this[TelegramStateConfigKeys.LAST_UPDATE_ID] = obj.lastUpdateId
        this[TelegramStateConfigKeys.TARGETS] = obj.targetsJson
        this[TelegramStateConfigKeys.FORWARDED_KEYS] = obj.forwardedKeysJson
    }

    override fun fromConfig(config: Config): TelegramStateConfig {
        val default = TelegramStateConfig()
        return TelegramStateConfig(
            lastUpdateId = config[TelegramStateConfigKeys.LAST_UPDATE_ID] ?: default.lastUpdateId,
            targetsJson = config[TelegramStateConfigKeys.TARGETS] ?: default.targetsJson,
            forwardedKeysJson = config[TelegramStateConfigKeys.FORWARDED_KEYS] ?: default.forwardedKeysJson,
        )
    }
}
