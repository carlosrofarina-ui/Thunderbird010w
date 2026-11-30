package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AutoCalendarEntryActionsTest {

    private val now = Instant.parse("2026-11-30T12:00:00Z")
    private val zone = ZoneId.of("UTC")
    private val entryStore = MemoryEntryStore()
    private val writer = RecordingWriter()
    private val settings = AutoCalendarSettings(calendarId = 5L)
    private val testSubject = AutoCalendarEntryActions(entryStore, writer, SettingsHolder(settings))

    private fun entry(status: AutoCalendarEntryStatus, eventId: Long? = null) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            "acc",
            "m1",
            AutoCalendarCategory.BillsAndInvoices,
            LocalDate.of(2026, 12, 10),
            12_345,
            "Enel",
        ),
        status = status,
        eventId = eventId,
        updatedAtMillis = 0,
        sender = "Enel <x@enel.com>",
        subject = "Fatura",
        paymentCode = "999",
    )

    @Test
    fun `should add a suggestion to the chosen calendar`() = runTest {
        entryStore.entry = entry(AutoCalendarEntryStatus.Suggested)

        val result = testSubject.add("acc", "m1", now, zone)

        assertThat(result).isEqualTo(AddToCalendarResult.Added)
        assertThat(writer.insertedIn).isEqualTo(5L)
        assertThat(entryStore.entry!!.status).isEqualTo(AutoCalendarEntryStatus.Added)
        assertThat(entryStore.entry!!.eventId).isEqualTo(77L)
    }

    @Test
    fun `should not write the payment code unless the setting is on`() = runTest {
        entryStore.entry = entry(AutoCalendarEntryStatus.Suggested)

        testSubject.add("acc", "m1", now, zone)

        assertThat(writer.lastEvent!!.description.contains("999")).isEqualTo(false)
    }

    @Test
    fun `should update the event when the entry already has one`() = runTest {
        entryStore.entry = entry(AutoCalendarEntryStatus.Added, eventId = 9L)

        testSubject.add("acc", "m1", now, zone)

        assertThat(writer.updated).isEqualTo(9L)
        assertThat(writer.insertedIn).isNull()
    }

    @Test
    fun `should create a new event when the old one was deleted`() = runTest {
        entryStore.entry = entry(AutoCalendarEntryStatus.Added, eventId = 9L)
        writer.updateResult = CalendarWriteResult.NotFound

        val result = testSubject.add("acc", "m1", now, zone)

        assertThat(result).isEqualTo(AddToCalendarResult.Added)
        assertThat(entryStore.entry!!.eventId).isEqualTo(77L)
    }

    @Test
    fun `should refuse an ignored entry and a missing one`() = runTest {
        assertThat(testSubject.add("acc", "m1", now, zone)).isEqualTo(AddToCalendarResult.NoEntry)
        entryStore.entry = entry(AutoCalendarEntryStatus.Ignored)
        assertThat(testSubject.add("acc", "m1", now, zone)).isEqualTo(AddToCalendarResult.NoEntry)
    }

    @Test
    fun `should report a missing calendar`() = runTest {
        val noCalendar = AutoCalendarEntryActions(entryStore, writer, SettingsHolder(AutoCalendarSettings()))
        entryStore.entry = entry(AutoCalendarEntryStatus.Suggested)

        assertThat(noCalendar.add("acc", "m1", now, zone)).isEqualTo(AddToCalendarResult.NoCalendar)
    }

    @Test
    fun `should ignore a suggestion`() = runTest {
        entryStore.entry = entry(AutoCalendarEntryStatus.Suggested)

        assertThat(testSubject.ignore("acc", "m1", now)).isEqualTo(true)
        assertThat(entryStore.entry!!.status).isEqualTo(AutoCalendarEntryStatus.Ignored)
    }

    @Test
    fun `should undo an added event`() = runTest {
        entryStore.entry = entry(AutoCalendarEntryStatus.Added, eventId = 9L)

        assertThat(testSubject.undo("acc", "m1", now)).isEqualTo(UndoResult.Undone)
        assertThat(writer.deleted).isEqualTo(9L)
        assertThat(entryStore.entry!!.status).isEqualTo(AutoCalendarEntryStatus.Undone)
        assertThat(entryStore.entry!!.eventId).isNull()
    }

    @Test
    fun `should count an already deleted event as undone but keep the entry on failure`() = runTest {
        entryStore.entry = entry(AutoCalendarEntryStatus.Added, eventId = 9L)
        writer.deleteResult = CalendarWriteResult.NotFound
        assertThat(testSubject.undo("acc", "m1", now)).isEqualTo(UndoResult.Undone)

        entryStore.entry = entry(AutoCalendarEntryStatus.Added, eventId = 9L)
        writer.deleteResult = CalendarWriteResult.Failed("x")
        assertThat(testSubject.undo("acc", "m1", now)).isEqualTo(UndoResult.Failed)
        assertThat(entryStore.entry!!.status).isEqualTo(AutoCalendarEntryStatus.Added)
    }

    private class SettingsHolder(initial: AutoCalendarSettings) : AutoCalendarSettingsRepository {
        override val settings: Flow<AutoCalendarSettings> = MutableStateFlow(initial)
        override suspend fun update(transform: (AutoCalendarSettings) -> AutoCalendarSettings) = Unit
    }

    private class MemoryEntryStore : AutoCalendarEntryStore {
        var entry: AutoCalendarEntry? = null
        override suspend fun get(accountUuid: String, messageId: String) = entry
        override suspend fun getAll() = listOfNotNull(entry)
        override suspend fun put(entry: AutoCalendarEntry) {
            this.entry = entry
        }

        override suspend fun remove(accountUuid: String, messageId: String) {
            entry = null
        }
    }

    private class RecordingWriter : CalendarWriter {
        var insertedIn: Long? = null
        var updated: Long? = null
        var deleted: Long? = null
        var lastEvent: AutoCalendarEvent? = null
        var updateResult: CalendarWriteResult<Unit> = CalendarWriteResult.Success(Unit)
        var deleteResult: CalendarWriteResult<Unit> = CalendarWriteResult.Success(Unit)

        override suspend fun listWritableCalendars(): CalendarWriteResult<List<WritableCalendar>> =
            CalendarWriteResult.Success(emptyList())

        override suspend fun insertEvent(calendarId: Long, event: AutoCalendarEvent): CalendarWriteResult<Long> {
            insertedIn = calendarId
            lastEvent = event
            return CalendarWriteResult.Success(77L)
        }

        override suspend fun updateEvent(eventId: Long, event: AutoCalendarEvent): CalendarWriteResult<Unit> {
            updated = eventId
            lastEvent = event
            return updateResult
        }

        override suspend fun deleteEvent(eventId: Long): CalendarWriteResult<Unit> {
            deleted = eventId
            return deleteResult
        }
    }
}
