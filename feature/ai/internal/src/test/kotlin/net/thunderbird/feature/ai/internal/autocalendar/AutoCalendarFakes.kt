package net.thunderbird.feature.ai.internal.autocalendar

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEvent
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarNotifier
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.CalendarPermission
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriteResult
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriter
import net.thunderbird.feature.mail.message.autocalendar.WritableCalendar

internal class FakeAutoCalendarSettingsRepository(
    initial: AutoCalendarSettings = AutoCalendarSettings(),
) : AutoCalendarSettingsRepository {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<AutoCalendarSettings> = state

    override suspend fun update(transform: (AutoCalendarSettings) -> AutoCalendarSettings) {
        state.value = transform(state.value).sanitized()
    }

    val current: AutoCalendarSettings get() = state.value
}

internal class FakeCalendarPermission(var granted: Boolean = true) : CalendarPermission {
    override fun isGranted(): Boolean = granted
}

internal class FakeCalendarWriter(
    var calendars: CalendarWriteResult<List<WritableCalendar>> = CalendarWriteResult.Success(emptyList()),
    var insertResult: CalendarWriteResult<Long> = CalendarWriteResult.Success(INSERTED_EVENT_ID),
    var deleteResult: CalendarWriteResult<Unit> = CalendarWriteResult.Success(Unit),
) : CalendarWriter {
    val inserted = mutableListOf<AutoCalendarEvent>()
    val deleted = mutableListOf<Long>()

    override suspend fun listWritableCalendars() = calendars

    override suspend fun insertEvent(calendarId: Long, event: AutoCalendarEvent): CalendarWriteResult<Long> {
        inserted.add(event)
        return insertResult
    }

    override suspend fun updateEvent(eventId: Long, event: AutoCalendarEvent): CalendarWriteResult<Unit> =
        CalendarWriteResult.Success(Unit)

    override suspend fun deleteEvent(eventId: Long): CalendarWriteResult<Unit> {
        deleted.add(eventId)
        return deleteResult
    }

    companion object {
        const val INSERTED_EVENT_ID = 77L
    }
}

internal class FakeAutoCalendarEntryStore(entries: List<AutoCalendarEntry> = emptyList()) : AutoCalendarEntryStore {
    private val items = entries.toMutableList()

    override suspend fun get(accountUuid: String, messageId: String): AutoCalendarEntry? =
        items.firstOrNull { it.candidate.accountUuid == accountUuid && it.candidate.messageId == messageId }

    override suspend fun getAll(): List<AutoCalendarEntry> = items.toList()

    override suspend fun put(entry: AutoCalendarEntry) {
        items.removeAll {
            it.candidate.accountUuid == entry.candidate.accountUuid &&
                it.candidate.messageId == entry.candidate.messageId
        }
        items.add(entry)
    }

    override suspend fun remove(accountUuid: String, messageId: String) {
        items.removeAll { it.candidate.accountUuid == accountUuid && it.candidate.messageId == messageId }
    }
}

internal class FakeAutoCalendarNotifier : AutoCalendarNotifier {
    val cancelled = mutableListOf<Pair<String, String>>()

    override fun notifySuggestion(entry: AutoCalendarEntry) = Unit

    override fun notifyAdded(entry: AutoCalendarEntry) = Unit

    override fun cancel(accountUuid: String, messageId: String) {
        cancelled.add(accountUuid to messageId)
    }
}
