@file:Suppress("MagicNumber", "ReturnCount")

package net.thunderbird.feature.ai.internal.focus

import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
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
import net.thunderbird.feature.focus.FocusDuration
import net.thunderbird.feature.focus.FocusSchedule
import net.thunderbird.feature.focus.FocusState
import net.thunderbird.feature.focus.FocusStore
import net.thunderbird.feature.focus.HeldMessage

/** The whole focus state as one JSON string, in the exclusive backend `focus_mode`. */
internal data class FocusConfig(val json: String = "")

internal interface FocusConfigStore : ConfigStore<FocusConfig>

internal class DefaultFocusConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<FocusConfig>(provider, FocusConfigDefinition()),
    FocusConfigStore

@Serializable
internal data class FocusStateDto(
    val manualStartedAtMillis: Long? = null,
    val manualEndsAtMillis: Long? = null,
    val scheduleSuppressedUntilMillis: Long? = null,
    val vips: List<String> = emptyList(),
    val scheduleEnabled: Boolean = false,
    val scheduleDays: List<Int> = listOf(1, 2, 3, 4, 5),
    val scheduleStartMinute: Int = 9 * 60,
    val scheduleEndMinute: Int = 12 * 60,
    val held: List<HeldDto> = emptyList(),
    val lastDuration: String = FocusDuration.Hour1.name,
)

@Serializable
internal data class HeldDto(
    val accountUuid: String,
    val messageId: String,
    val sender: String,
    val receivedAtMillis: Long,
    val urgent: Boolean = false,
)

internal object FocusStateCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(state: FocusState): String = json.encodeToString(FocusStateDto.serializer(), state.toDto())

    fun decode(raw: String): FocusState {
        if (raw.isBlank()) return FocusState()
        val dto = runCatching { json.decodeFromString(FocusStateDto.serializer(), raw) }.getOrNull()
            ?: return FocusState()
        return dto.toState()
    }

    private fun FocusState.toDto() = FocusStateDto(
        manualStartedAtMillis = manualStartedAtMillis,
        manualEndsAtMillis = manualEndsAtMillis,
        scheduleSuppressedUntilMillis = scheduleSuppressedUntilMillis,
        vips = vips.sorted(),
        scheduleEnabled = schedule.enabled,
        scheduleDays = schedule.days.map { it.value }.sorted(),
        scheduleStartMinute = schedule.start.toSecondOfDay() / SECONDS_PER_MINUTE,
        scheduleEndMinute = schedule.end.toSecondOfDay() / SECONDS_PER_MINUTE,
        held = held.map { HeldDto(it.accountUuid, it.messageId, it.sender, it.receivedAtMillis, it.urgent) },
        lastDuration = lastDuration.name,
    )

    private fun FocusStateDto.toState() = FocusState(
        manualStartedAtMillis = manualStartedAtMillis,
        manualEndsAtMillis = manualEndsAtMillis,
        scheduleSuppressedUntilMillis = scheduleSuppressedUntilMillis,
        vips = vips.toSet(),
        schedule = FocusSchedule(
            enabled = scheduleEnabled,
            days = scheduleDays.mapNotNull { runCatching { DayOfWeek.of(it) }.getOrNull() }.toSet(),
            start = minuteToTime(scheduleStartMinute),
            end = minuteToTime(scheduleEndMinute),
        ),
        held = held.map { HeldMessage(it.accountUuid, it.messageId, it.sender, it.receivedAtMillis, it.urgent) },
        lastDuration = FocusDuration.entries.firstOrNull { it.name == lastDuration } ?: FocusDuration.Hour1,
    )

    private fun minuteToTime(minute: Int): LocalTime = LocalTime.ofSecondOfDay(
        (minute.coerceIn(0, MINUTES_PER_DAY - 1) * SECONDS_PER_MINUTE).toLong(),
    )

    private const val SECONDS_PER_MINUTE = 60
    private const val MINUTES_PER_DAY = 24 * 60
}

/** Keeps a memory copy (needed by the synchronous notification path) and writes every change through. */
internal class DefaultFocusStore(
    private val configStore: FocusConfigStore,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : FocusStore {
    private val mutex = Mutex()
    private val flow = MutableStateFlow(FocusState())
    private var loaded = false

    override val state: StateFlow<FocusState> get() = flow

    init {
        scope.launch { get() }
    }

    override suspend fun get(): FocusState = mutex.withLock {
        ensureLoaded()
        flow.value
    }

    override suspend fun update(transform: (FocusState) -> FocusState) {
        mutex.withLock {
            ensureLoaded()
            val updated = transform(flow.value)
            flow.value = updated
            configStore.update { FocusConfig(FocusStateCodec.encode(updated)) }
        }
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        flow.value = FocusStateCodec.decode(configStore.config.first().json)
        loaded = true
    }
}

private val STATE_JSON = ConfigKey.StringKey("focus_state_json")

private class FocusConfigDefinition : ConfigDefinition<FocusConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "focus_mode", feature = "focus")
    override val defaultValue: FocusConfig = FocusConfig()
    override val keys: List<ConfigKey<*>> = listOf(STATE_JSON)
    override val mapper: ConfigMapper<FocusConfig> = object : ConfigMapper<FocusConfig> {
        override fun toConfig(obj: FocusConfig): Config = Config().apply { this[STATE_JSON] = obj.json }

        override fun fromConfig(config: Config): FocusConfig = FocusConfig(config[STATE_JSON].orEmpty())
    }
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}
