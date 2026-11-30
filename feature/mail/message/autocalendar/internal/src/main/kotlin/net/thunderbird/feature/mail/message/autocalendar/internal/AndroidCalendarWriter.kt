package net.thunderbird.feature.mail.message.autocalendar.internal

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEvent
import net.thunderbird.feature.mail.message.autocalendar.CalendarPermission
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriteResult
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriter
import net.thunderbird.feature.mail.message.autocalendar.WritableCalendar

/**
 * Writes timed events (in the time zone of the device) with [CalendarContract]. Failures never carry
 * text of the event, only the name of the exception class, so nothing from an e-mail ends up in logs.
 */
internal class AndroidCalendarWriter(
    private val context: Context,
    private val permission: CalendarPermission,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CalendarWriter {

    override suspend fun listWritableCalendars(): CalendarWriteResult<List<WritableCalendar>> =
        guarded { queryCalendars() }

    override suspend fun insertEvent(calendarId: Long, event: AutoCalendarEvent): CalendarWriteResult<Long> =
        guarded {
            val uri = context.contentResolver.insert(
                CalendarContract.Events.CONTENT_URI,
                eventValues(event).apply { put(CalendarContract.Events.CALENDAR_ID, calendarId) },
            )
            val eventId = uri?.lastPathSegment?.toLongOrNull()
            if (eventId == null) {
                CalendarWriteResult.Failed("insert returned no event")
            } else {
                insertReminders(eventId, event.reminderMinutes)
                CalendarWriteResult.Success(eventId)
            }
        }

    override suspend fun updateEvent(eventId: Long, event: AutoCalendarEvent): CalendarWriteResult<Unit> = guarded {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        val updated = context.contentResolver.update(uri, eventValues(event), NOT_DELETED, null)
        if (updated == 0) {
            CalendarWriteResult.NotFound
        } else {
            deleteReminders(eventId)
            insertReminders(eventId, event.reminderMinutes)
            CalendarWriteResult.Success(Unit)
        }
    }

    override suspend fun deleteEvent(eventId: Long): CalendarWriteResult<Unit> = guarded {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        if (context.contentResolver.delete(uri, NOT_DELETED, null) == 0) {
            CalendarWriteResult.NotFound
        } else {
            CalendarWriteResult.Success(Unit)
        }
    }

    private suspend fun <T> guarded(block: () -> CalendarWriteResult<T>): CalendarWriteResult<T> {
        if (!permission.isGranted()) return CalendarWriteResult.PermissionDenied
        return withContext(dispatcher) {
            try {
                block()
            } catch (ignored: SecurityException) {
                // The user revoked the permission after the check above.
                CalendarWriteResult.PermissionDenied
            } catch (expected: CancellationException) {
                throw expected
            } catch (expected: RuntimeException) {
                // Providers throw several kinds of runtime exceptions; only the class name is reported.
                CalendarWriteResult.Failed(expected.javaClass.simpleName)
            }
        }
    }

    private fun queryCalendars(): CalendarWriteResult<List<WritableCalendar>> {
        val calendars = mutableListOf<WritableCalendar>()
        val cursor = context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            CALENDAR_PROJECTION,
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
            arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
            "${CalendarContract.Calendars._ID} ASC",
        ) ?: return CalendarWriteResult.Failed("calendar provider unavailable")
        cursor.use {
            while (it.moveToNext()) {
                val accountName = it.getString(COLUMN_ACCOUNT_NAME).orEmpty()
                calendars += WritableCalendar(
                    id = it.getLong(COLUMN_ID),
                    displayName = it.getString(COLUMN_DISPLAY_NAME).orEmpty().ifEmpty { accountName },
                    accountName = accountName,
                    accountType = it.getString(COLUMN_ACCOUNT_TYPE).orEmpty(),
                    isPrimary = accountName.isNotEmpty() && it.getString(COLUMN_OWNER_ACCOUNT) == accountName,
                )
            }
        }
        return CalendarWriteResult.Success(calendars)
    }

    /**
     * A timed event that starts at the given time of the due date, in the time zone of the device, and lasts
     * [AutoCalendarEvent.durationMinutes]. Reminders are then plain positive minutes before the start.
     */
    private fun eventValues(event: AutoCalendarEvent): ContentValues {
        val startTime = event.dueDate.atTime(event.startHour, event.startMinute).atZone(ZoneId.of(event.zoneId))
        val start = startTime.toInstant().toEpochMilli()
        return ContentValues().apply {
            put(CalendarContract.Events.TITLE, event.title)
            put(CalendarContract.Events.DESCRIPTION, event.description)
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, start + TimeUnit.MINUTES.toMillis(event.durationMinutes))
            put(CalendarContract.Events.EVENT_LOCATION, event.location.orEmpty())
            put(CalendarContract.Events.ALL_DAY, 0)
            put(CalendarContract.Events.EVENT_TIMEZONE, event.zoneId)
            put(CalendarContract.Events.HAS_ALARM, if (event.reminderMinutes.isEmpty()) 0 else 1)
            put(
                CalendarContract.Events.AVAILABILITY,
                if (event.showAsBusy) {
                    CalendarContract.Events.AVAILABILITY_BUSY
                } else {
                    CalendarContract.Events.AVAILABILITY_FREE
                },
            )
        }
    }

    /**
     * One reminder failing must not lose the event, so
     * each insert is guarded on its own.
     */
    private fun insertReminders(eventId: Long, minutes: List<Int>) {
        minutes.forEach { value ->
            val values = ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, eventId)
                put(CalendarContract.Reminders.MINUTES, value)
                put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            }
            try {
                context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, values)
            } catch (ignored: IllegalArgumentException) {
                // The provider refused this reminder; the event and the other reminders stay.
            }
        }
    }

    private fun deleteReminders(eventId: Long) {
        context.contentResolver.delete(
            CalendarContract.Reminders.CONTENT_URI,
            "${CalendarContract.Reminders.EVENT_ID} = ?",
            arrayOf(eventId.toString()),
        )
    }

    private companion object {
        /** An event the user deleted stays in the table, marked as deleted, until the next sync. */
        val NOT_DELETED = "${CalendarContract.Events.DELETED} = 0"
        val CALENDAR_PROJECTION = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.OWNER_ACCOUNT,
        )
        const val COLUMN_ID = 0
        const val COLUMN_DISPLAY_NAME = 1
        const val COLUMN_ACCOUNT_NAME = 2
        const val COLUMN_ACCOUNT_TYPE = 3
        const val COLUMN_OWNER_ACCOUNT = 4
    }
}
