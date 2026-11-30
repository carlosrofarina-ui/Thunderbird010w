package net.thunderbird.feature.ai.internal.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.Event
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarMode
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriteResult
import net.thunderbird.feature.mail.message.autocalendar.WritableCalendar

@OptIn(ExperimentalCoroutinesApi::class)
class AutoCalendarSettingsViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val google = WritableCalendar(1, "Personal", "me@gmail.com", WritableCalendar.GOOGLE_ACCOUNT_TYPE, true)
    private val local = WritableCalendar(2, "Local", "device", "local", false)

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should list the calendars and pick the google one when none is chosen`() = runTest {
        val repository = FakeAutoCalendarSettingsRepository()
        val testSubject = createTestSubject(
            repository = repository,
            writer = FakeCalendarWriter(CalendarWriteResult.Success(listOf(local, google))),
        )

        val state = testSubject.state.value

        assertThat(state.hasCalendarPermission).isTrue()
        assertThat(state.calendars.map { it.id }).containsExactly(2L, 1L)
        assertThat(state.selectedCalendarId).isEqualTo(1L)
        assertThat(repository.current.calendarId).isEqualTo(1L)
    }

    @Test
    fun `should keep the calendar the user already chose`() = runTest {
        val repository = FakeAutoCalendarSettingsRepository(AutoCalendarSettings(calendarId = 2))
        val testSubject = createTestSubject(
            repository = repository,
            writer = FakeCalendarWriter(CalendarWriteResult.Success(listOf(local, google))),
        )

        assertThat(testSubject.state.value.selectedCalendarId).isEqualTo(2L)
    }

    @Test
    fun `should not list calendars without permission and should refuse to enable`() = runTest {
        val repository = FakeAutoCalendarSettingsRepository()
        val testSubject = createTestSubject(repository = repository, permission = FakeCalendarPermission(false))

        testSubject.event(Event.OnEnabledChange(true))

        assertThat(testSubject.state.value.hasCalendarPermission).isFalse()
        assertThat(testSubject.state.value.calendars.isEmpty()).isTrue()
        assertThat(repository.current.enabled).isFalse()
    }

    @Test
    fun `should enable once the permission is granted`() = runTest {
        val permission = FakeCalendarPermission(false)
        val repository = FakeAutoCalendarSettingsRepository()
        val testSubject = createTestSubject(repository = repository, permission = permission)

        permission.granted = true
        testSubject.event(Event.OnCalendarPermissionResult)
        testSubject.event(Event.OnEnabledChange(true))

        assertThat(testSubject.state.value.hasCalendarPermission).isTrue()
        assertThat(repository.current.enabled).isTrue()
    }

    @Test
    fun `should save mode, interval, code option and categories`() = runTest {
        val repository = FakeAutoCalendarSettingsRepository()
        val testSubject = createTestSubject(repository = repository)

        testSubject.event(Event.OnModeChange(AutoCalendarMode.Auto))
        testSubject.event(Event.OnIntervalSelected(180))
        testSubject.event(Event.OnPaymentCodeChange(true))
        testSubject.event(Event.OnBillsChange(false))

        assertThat(repository.current.mode).isEqualTo(AutoCalendarMode.Auto)
        assertThat(repository.current.intervalMinutes).isEqualTo(180)
        assertThat(repository.current.includePaymentCode).isTrue()
        assertThat(repository.current.categories.contains(AutoCalendarCategory.BillsAndInvoices)).isFalse()
        assertThat(testSubject.state.value.billsEnabled).isFalse()
    }

    @Test
    fun `should toggle reminders`() = runTest {
        val repository = FakeAutoCalendarSettingsRepository()
        val testSubject = createTestSubject(repository = repository)

        testSubject.event(Event.OnReminderToggle(1440))
        testSubject.event(Event.OnReminderToggle(60))

        assertThat(repository.current.reminderMinutes).containsExactly(60, 0)
        assertThat(testSubject.state.value.reminderChoices.contains(1440)).isTrue()
    }

    @Test
    fun `should ask for the notification permission only when the mode notifies`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(Event.OnNotificationPermissionResult(false))
        assertThat(testSubject.state.value.needsNotificationPermission).isTrue()

        testSubject.event(Event.OnModeChange(AutoCalendarMode.SuggestOnly))
        assertThat(testSubject.state.value.needsNotificationPermission).isFalse()
    }

    @Test
    fun `should start with bills on and meetings off`() = runTest {
        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.billsEnabled).isTrue()
        assertThat(testSubject.state.value.meetingsEnabled).isFalse()
        assertThat(testSubject.state.value.meetingReminderMinutes).containsExactly(15)
    }

    @Test
    fun `should turn meetings on and off without touching the bills`() = runTest {
        val repository = FakeAutoCalendarSettingsRepository()
        val testSubject = createTestSubject(repository = repository)

        testSubject.event(Event.OnMeetingsChange(true))

        assertThat(repository.current.categories).containsExactlyInAnyOrder(
            AutoCalendarCategory.BillsAndInvoices,
            AutoCalendarCategory.Meetings,
        )
        assertThat(testSubject.state.value.meetingsEnabled).isTrue()
        assertThat(testSubject.state.value.billsEnabled).isTrue()

        testSubject.event(Event.OnMeetingsChange(false))

        assertThat(repository.current.categories).containsExactly(AutoCalendarCategory.BillsAndInvoices)
        assertThat(testSubject.state.value.meetingsEnabled).isFalse()
    }

    @Test
    fun `should turn bills off without touching the meetings`() = runTest {
        val repository = FakeAutoCalendarSettingsRepository(
            AutoCalendarSettings(
                categories = setOf(AutoCalendarCategory.BillsAndInvoices, AutoCalendarCategory.Meetings),
            ),
        )
        val testSubject = createTestSubject(repository = repository)

        testSubject.event(Event.OnBillsChange(false))

        assertThat(repository.current.categories).containsExactly(AutoCalendarCategory.Meetings)
        assertThat(testSubject.state.value.billsEnabled).isFalse()
        assertThat(testSubject.state.value.meetingsEnabled).isTrue()
    }

    @Test
    fun `should toggle the meeting reminders apart from the bill reminders`() = runTest {
        val repository = FakeAutoCalendarSettingsRepository()
        val testSubject = createTestSubject(repository = repository)

        testSubject.event(Event.OnMeetingReminderToggle(30))
        testSubject.event(Event.OnMeetingReminderToggle(15))

        assertThat(repository.current.meetingReminderMinutes).containsExactly(30)
        assertThat(repository.current.reminderMinutes).containsExactly(1440, 0)
        assertThat(testSubject.state.value.meetingReminderChoices.containsAll(listOf(60, 30, 15, 10, 0))).isTrue()
    }

    private fun createTestSubject(
        repository: FakeAutoCalendarSettingsRepository = FakeAutoCalendarSettingsRepository(),
        writer: FakeCalendarWriter = FakeCalendarWriter(),
        permission: FakeCalendarPermission = FakeCalendarPermission(),
    ) = AutoCalendarSettingsViewModel(
        settingsRepository = repository,
        calendarWriter = writer,
        calendarPermission = permission,
    )
}
