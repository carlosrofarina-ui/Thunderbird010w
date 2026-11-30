package net.thunderbird.feature.mail.message.autocalendar

import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first

enum class AddToCalendarResult {
    /** The event is in the calendar (created, or updated if it was there). */
    Added,

    /** There is no entry for this message, or it is not in a state that can be added. */
    NoEntry,

    /** No calendar was chosen, or the chosen one does not exist anymore. */
    NoCalendar,

    PermissionDenied,
    Failed,
}

enum class UndoResult {
    Undone,
    NoEntry,
    PermissionDenied,
    Failed,
}

/**
 * What the buttons "Add", "Ignore" and "Undo" do, and what the periodic check does to add a bill. It only changes the
 * entry and the calendar, and never touches the notification or the message.
 */
class AutoCalendarEntryActions(
    private val entryStore: AutoCalendarEntryStore,
    private val writer: CalendarWriter,
    private val settingsRepository: AutoCalendarSettingsRepository,
) {
    /**
     * Adds the event of the entry to the calendar, or updates it when the entry already has an event. On failure the
     * entry stays as it was, so the caller decides what to record.
     */
    suspend fun add(accountUuid: String, messageId: String, now: Instant, zone: ZoneId): AddToCalendarResult {
        val entry = entryStore.get(accountUuid, messageId)
        return if (entry == null || entry.status !in ADDABLE) {
            AddToCalendarResult.NoEntry
        } else {
            write(entry, now, zone)
        }
    }

    private suspend fun write(entry: AutoCalendarEntry, now: Instant, zone: ZoneId): AddToCalendarResult {
        val settings = settingsRepository.settings.first()
        val event = AutoCalendarEvents.build(entry, settings, now, zone)
        val existingEventId = entry.eventId?.takeIf { entry.status == AutoCalendarEntryStatus.Added }
        val updated = existingEventId?.let { writer.updateEvent(it, event) }
        return when {
            updated is CalendarWriteResult.Success -> {
                markAdded(entry, existingEventId, now)
                AddToCalendarResult.Added
            }

            updated is CalendarWriteResult.PermissionDenied -> AddToCalendarResult.PermissionDenied

            updated is CalendarWriteResult.Failed -> AddToCalendarResult.Failed

            else -> insert(entry, settings.calendarId, event, now)
        }
    }

    // Also reached when the event was deleted by the user (NotFound on update): a new one is created.
    private suspend fun insert(
        entry: AutoCalendarEntry,
        calendarId: Long?,
        event: AutoCalendarEvent,
        now: Instant,
    ): AddToCalendarResult {
        if (calendarId == null) return AddToCalendarResult.NoCalendar
        return when (val inserted = writer.insertEvent(calendarId, event)) {
            is CalendarWriteResult.Success -> {
                markAdded(entry, inserted.value, now)
                AddToCalendarResult.Added
            }

            CalendarWriteResult.NotFound -> AddToCalendarResult.NoCalendar

            CalendarWriteResult.PermissionDenied -> AddToCalendarResult.PermissionDenied

            is CalendarWriteResult.Failed -> AddToCalendarResult.Failed
        }
    }

    private suspend fun markAdded(entry: AutoCalendarEntry, eventId: Long?, now: Instant) {
        entryStore.put(
            entry.copy(
                status = AutoCalendarEntryStatus.Added,
                eventId = eventId,
                updatedAtMillis = now.toEpochMilli(),
            ),
        )
    }

    /** The user does not want this one: nothing is written, and it is never offered again. */
    suspend fun ignore(accountUuid: String, messageId: String, now: Instant): Boolean {
        val entry = entryStore.get(accountUuid, messageId) ?: return false
        entryStore.put(entry.copy(status = AutoCalendarEntryStatus.Ignored, updatedAtMillis = now.toEpochMilli()))
        return true
    }

    /** Removes the event the app added. An event the user already deleted counts as undone. */
    suspend fun undo(accountUuid: String, messageId: String, now: Instant): UndoResult {
        val entry = entryStore.get(accountUuid, messageId)
        if (entry == null || entry.status != AutoCalendarEntryStatus.Added) return UndoResult.NoEntry

        val deleted = entry.eventId?.let { writer.deleteEvent(it) }
        return when (deleted) {
            CalendarWriteResult.PermissionDenied -> UndoResult.PermissionDenied

            is CalendarWriteResult.Failed -> UndoResult.Failed

            else -> {
                entryStore.put(
                    entry.copy(
                        status = AutoCalendarEntryStatus.Undone,
                        eventId = null,
                        updatedAtMillis = now.toEpochMilli(),
                    ),
                )
                UndoResult.Undone
            }
        }
    }

    /**
     * The sender cancelled the meeting. The event the app added is removed; when that fails the entry is still marked
     * as cancelled (and keeps the event id), so the history tells the truth. Returns the changed entry, or `null` when
     * there is none.
     */
    suspend fun cancelMeeting(accountUuid: String, messageId: String, now: Instant): AutoCalendarEntry? {
        val entry = entryStore.get(accountUuid, messageId) ?: return null
        val eventId = entry.eventId?.takeIf { entry.status == AutoCalendarEntryStatus.Added }
        val deleted = eventId?.let { writer.deleteEvent(it) }
        val removed = deleted !is CalendarWriteResult.PermissionDenied && deleted !is CalendarWriteResult.Failed
        val cancelled = entry.copy(
            status = AutoCalendarEntryStatus.Cancelled,
            eventId = if (removed) null else entry.eventId,
            updatedAtMillis = now.toEpochMilli(),
        )
        entryStore.put(cancelled)
        return cancelled
    }

    private companion object {
        val ADDABLE = setOf(
            AutoCalendarEntryStatus.Suggested,
            AutoCalendarEntryStatus.Failed,
            AutoCalendarEntryStatus.Added,
        )
    }
}
