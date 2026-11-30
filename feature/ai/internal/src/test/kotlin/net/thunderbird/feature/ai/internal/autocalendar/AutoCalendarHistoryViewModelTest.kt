package net.thunderbird.feature.ai.internal.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.Event
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.Message
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryActions
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriteResult

@OptIn(ExperimentalCoroutinesApi::class)
class AutoCalendarHistoryViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should list the newest entries first`() = runTest {
        val store = FakeAutoCalendarEntryStore(
            listOf(
                entry("old", AutoCalendarEntryStatus.Ignored, 1),
                entry("new", AutoCalendarEntryStatus.Suggested, 2),
            ),
        )

        val testSubject = createTestSubject(store = store)

        assertThat(testSubject.state.value.entries.map { it.candidate.messageId }).containsExactly("new", "old")
        assertThat(testSubject.state.value.isLoading).isEqualTo(false)
    }

    @Test
    fun `should add a suggestion to the calendar and cancel its notification`() = runTest {
        val suggestion = entry("m1", AutoCalendarEntryStatus.Suggested, 1)
        val store = FakeAutoCalendarEntryStore(listOf(suggestion))
        val writer = FakeCalendarWriter()
        val notifier = FakeAutoCalendarNotifier()
        val testSubject = createTestSubject(store = store, writer = writer, notifier = notifier)

        testSubject.event(Event.OnAddClick(suggestion))

        val updated = testSubject.state.value.entries.single()
        assertThat(updated.status).isEqualTo(AutoCalendarEntryStatus.Added)
        assertThat(updated.eventId).isEqualTo(FakeCalendarWriter.INSERTED_EVENT_ID)
        assertThat(testSubject.state.value.message).isEqualTo(Message.Added)
        assertThat(notifier.cancelled).containsExactly("acc" to "m1")
    }

    @Test
    fun `should say a calendar is missing when none was chosen`() = runTest {
        val suggestion = entry("m1", AutoCalendarEntryStatus.Suggested, 1)
        val testSubject = createTestSubject(
            store = FakeAutoCalendarEntryStore(listOf(suggestion)),
            settings = AutoCalendarSettings(calendarId = null),
        )

        testSubject.event(Event.OnAddClick(suggestion))

        assertThat(testSubject.state.value.message).isEqualTo(Message.NoCalendar)
        assertThat(testSubject.state.value.entries.single().status).isEqualTo(AutoCalendarEntryStatus.Suggested)
    }

    @Test
    fun `should report a refused write`() = runTest {
        val suggestion = entry("m1", AutoCalendarEntryStatus.Suggested, 1)
        val writer = FakeCalendarWriter(insertResult = CalendarWriteResult.PermissionDenied)
        val testSubject = createTestSubject(store = FakeAutoCalendarEntryStore(listOf(suggestion)), writer = writer)

        testSubject.event(Event.OnAddClick(suggestion))

        assertThat(testSubject.state.value.message).isEqualTo(Message.PermissionDenied)
    }

    @Test
    fun `should ignore a suggestion`() = runTest {
        val suggestion = entry("m1", AutoCalendarEntryStatus.Suggested, 1)
        val testSubject = createTestSubject(store = FakeAutoCalendarEntryStore(listOf(suggestion)))

        testSubject.event(Event.OnIgnoreClick(suggestion))

        assertThat(testSubject.state.value.entries.single().status).isEqualTo(AutoCalendarEntryStatus.Ignored)
    }

    @Test
    fun `should undo an added entry and delete its event`() = runTest {
        val added = entry("m1", AutoCalendarEntryStatus.Added, 1, eventId = 5)
        val writer = FakeCalendarWriter()
        val testSubject = createTestSubject(store = FakeAutoCalendarEntryStore(listOf(added)), writer = writer)

        testSubject.event(Event.OnUndoClick(added))

        assertThat(writer.deleted).containsExactly(5L)
        assertThat(testSubject.state.value.entries.single().status).isEqualTo(AutoCalendarEntryStatus.Undone)
    }

    @Test
    fun `should clear the message once it was shown`() = runTest {
        val suggestion = entry("m1", AutoCalendarEntryStatus.Suggested, 1)
        val testSubject = createTestSubject(
            store = FakeAutoCalendarEntryStore(listOf(suggestion)),
            settings = AutoCalendarSettings(calendarId = null),
        )
        testSubject.event(Event.OnAddClick(suggestion))

        testSubject.event(Event.OnMessageShown)

        assertThat(testSubject.state.value.message).isNull()
    }

    private fun entry(id: String, status: AutoCalendarEntryStatus, updated: Long, eventId: Long? = null) =
        AutoCalendarEntry(
            candidate = AutoCalendarCandidate(
                accountUuid = "acc",
                messageId = id,
                category = AutoCalendarCategory.BillsAndInvoices,
                dueDate = LocalDate.now().plusDays(10),
                amountCents = 12345,
                issuer = "Energia",
            ),
            status = status,
            eventId = eventId,
            updatedAtMillis = updated,
        )

    private fun createTestSubject(
        store: FakeAutoCalendarEntryStore,
        writer: FakeCalendarWriter = FakeCalendarWriter(),
        notifier: FakeAutoCalendarNotifier = FakeAutoCalendarNotifier(),
        settings: AutoCalendarSettings = AutoCalendarSettings(calendarId = 1),
    ) = AutoCalendarHistoryViewModel(
        entryStore = store,
        actions = AutoCalendarEntryActions(store, writer, FakeAutoCalendarSettingsRepository(settings)),
        notifier = notifier,
    )
}
