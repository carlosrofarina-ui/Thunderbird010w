package net.thunderbird.feature.mail.message.autocalendar.internal

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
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
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntries
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.MeetingDetails

internal data class AutoCalendarEntryConfig(
    val entries: List<AutoCalendarEntry> = emptyList(),
)

internal interface AutoCalendarEntryConfigStore : ConfigStore<AutoCalendarEntryConfig>

/**
 * Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app.
 */
internal class DefaultAutoCalendarEntryConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<AutoCalendarEntryConfig>(provider, AutoCalendarEntryConfigDefinition()),
    AutoCalendarEntryConfigStore

internal class DefaultAutoCalendarEntryStore(
    private val configStore: AutoCalendarEntryConfigStore,
) : AutoCalendarEntryStore {

    override suspend fun get(accountUuid: String, messageId: String): AutoCalendarEntry? =
        getAll().firstOrNull { it.matches(accountUuid, messageId) }

    override suspend fun getAll(): List<AutoCalendarEntry> = configStore.config.first().entries

    override suspend fun put(entry: AutoCalendarEntry) {
        configStore.update { current ->
            val others = current?.entries.orEmpty()
                .filterNot { it.matches(entry.candidate.accountUuid, entry.candidate.messageId) }
            AutoCalendarEntryConfig(entries = AutoCalendarEntries.prune(others + entry))
        }
    }

    override suspend fun remove(accountUuid: String, messageId: String) {
        configStore.update { current ->
            val kept = current?.entries.orEmpty().filterNot { it.matches(accountUuid, messageId) }
            AutoCalendarEntryConfig(entries = kept)
        }
    }

    private fun AutoCalendarEntry.matches(accountUuid: String, messageId: String) =
        candidate.accountUuid == accountUuid && candidate.messageId == messageId
}

private val ENTRIES = ConfigKey.StringKey("auto_calendar_entries_json")

/** Turns the entries into JSON and back. Entries that cannot be read are dropped instead of failing everything. */
internal object AutoCalendarEntryCodec {
    private const val ACCOUNT = "account"
    private const val MESSAGE = "message"
    private const val CATEGORY = "category"
    private const val DUE = "due"
    private const val AMOUNT = "amount"
    private const val ISSUER = "issuer"
    private const val STATUS = "status"
    private const val EVENT = "event"
    private const val UPDATED = "updated"
    private const val SENDER = "sender"
    private const val SUBJECT = "subject"
    private const val CODE = "code"
    private const val START = "start"
    private const val DURATION = "duration"
    private const val LOCATION = "location"
    private const val UID = "uid"
    private const val SEQUENCE = "sequence"

    fun encode(entries: List<AutoCalendarEntry>): String = buildJsonArray {
        entries.forEach { entry ->
            add(
                buildJsonObject {
                    put(ACCOUNT, JsonPrimitive(entry.candidate.accountUuid))
                    put(MESSAGE, JsonPrimitive(entry.candidate.messageId))
                    put(CATEGORY, JsonPrimitive(entry.candidate.category.key))
                    put(DUE, JsonPrimitive(entry.candidate.dueDate.toString()))
                    entry.candidate.amountCents?.let { put(AMOUNT, JsonPrimitive(it)) }
                    put(ISSUER, JsonPrimitive(entry.candidate.issuer))
                    // Only meetings have these; bills are written as before.
                    entry.candidate.meeting?.let { putMeeting(it) }
                    put(STATUS, JsonPrimitive(entry.status.name))
                    entry.eventId?.let { put(EVENT, JsonPrimitive(it)) }
                    put(UPDATED, JsonPrimitive(entry.updatedAtMillis))
                    put(SENDER, JsonPrimitive(entry.sender))
                    put(SUBJECT, JsonPrimitive(entry.subject))
                    entry.paymentCode?.let { put(CODE, JsonPrimitive(it)) }
                },
            )
        }
    }.toString()

    private fun JsonObjectBuilder.putMeeting(meeting: MeetingDetails) {
        put(START, JsonPrimitive(meeting.startTime.toString()))
        put(DURATION, JsonPrimitive(meeting.durationMinutes))
        meeting.location?.let { put(LOCATION, JsonPrimitive(it)) }
        meeting.uid?.let { put(UID, JsonPrimitive(it)) }
        put(SEQUENCE, JsonPrimitive(meeting.sequence))
    }

    fun decode(raw: String): List<AutoCalendarEntry> {
        val array = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull().orEmpty()
        return array.mapNotNull { element -> (element as? JsonObject)?.toEntry() }
    }

    private fun JsonObject.toEntry(): AutoCalendarEntry? {
        val candidate = toCandidate()
        val status = text(STATUS)?.let { name -> AutoCalendarEntryStatus.entries.firstOrNull { it.name == name } }
        val updated = this[UPDATED]?.jsonPrimitive?.longOrNull
        return if (candidate != null && status != null && updated != null) {
            AutoCalendarEntry(
                candidate = candidate,
                status = status,
                eventId = this[EVENT]?.jsonPrimitive?.longOrNull,
                updatedAtMillis = updated,
                sender = text(SENDER).orEmpty(),
                subject = text(SUBJECT).orEmpty(),
                paymentCode = text(CODE),
            )
        } else {
            null
        }
    }

    private fun JsonObject.toCandidate(): AutoCalendarCandidate? {
        val account = text(ACCOUNT)
        val message = text(MESSAGE)
        val category = text(CATEGORY)?.let(AutoCalendarCategory::fromKey)
        val due = text(DUE)?.let(::parseDate)
        // A meeting without a readable start time is dropped; a bill never has one.
        val meeting = toMeeting()
        return if (account != null && message != null && category != null) {
            due?.takeIf { category != AutoCalendarCategory.Meetings || meeting != null }?.let {
                AutoCalendarCandidate(
                    accountUuid = account,
                    messageId = message,
                    category = category,
                    dueDate = it,
                    amountCents = this[AMOUNT]?.jsonPrimitive?.longOrNull,
                    issuer = text(ISSUER).orEmpty(),
                    meeting = meeting,
                )
            }
        } else {
            null
        }
    }

    private fun JsonObject.toMeeting(): MeetingDetails? {
        val start = text(START)?.let(::parseTime) ?: return null
        return MeetingDetails(
            startTime = start,
            durationMinutes = this[DURATION]?.jsonPrimitive?.intOrNull ?: MeetingDetails.DEFAULT_DURATION_MINUTES,
            location = text(LOCATION),
            uid = text(UID),
            sequence = this[SEQUENCE]?.jsonPrimitive?.intOrNull ?: 0,
        )
    }

    private fun parseTime(value: String): LocalTime? = try {
        LocalTime.parse(value)
    } catch (ignored: DateTimeParseException) {
        // Unreadable stored time: the entry is dropped.
        null
    }

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    private fun parseDate(value: String): LocalDate? = try {
        LocalDate.parse(value)
    } catch (ignored: DateTimeParseException) {
        // Unreadable stored entry: it is dropped.
        null
    }
}

private class AutoCalendarEntryConfigDefinition : ConfigDefinition<AutoCalendarEntryConfig> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "auto_calendar_entries", feature = "entries")
    override val defaultValue: AutoCalendarEntryConfig = AutoCalendarEntryConfig()
    override val keys: List<ConfigKey<*>> = listOf(ENTRIES)
    override val mapper: ConfigMapper<AutoCalendarEntryConfig> = object : ConfigMapper<AutoCalendarEntryConfig> {
        override fun toConfig(obj: AutoCalendarEntryConfig): Config = Config().apply {
            this[ENTRIES] = AutoCalendarEntryCodec.encode(obj.entries)
        }

        override fun fromConfig(config: Config): AutoCalendarEntryConfig = AutoCalendarEntryConfig(
            entries = config[ENTRIES]?.let { AutoCalendarEntryCodec.decode(it) }.orEmpty(),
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
