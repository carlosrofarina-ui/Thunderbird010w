package net.thunderbird.feature.ai.internal.autocalendar

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.CalendarOption
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.Effect
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.Event
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.State
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.CalendarChoice
import net.thunderbird.feature.mail.message.autocalendar.CalendarPermission
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriteResult
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriter

internal class AutoCalendarSettingsViewModel(
    private val settingsRepository: AutoCalendarSettingsRepository,
    private val calendarWriter: CalendarWriter,
    private val calendarPermission: CalendarPermission,
) : AutoCalendarSettingsContract.ViewModel(initialState = State()) {

    init {
        viewModelScope.launch {
            applySettings(settingsRepository.settings.first())
            refreshCalendars()
        }
    }

    @Suppress("CyclomaticComplexMethod")
    override fun event(event: Event) {
        when (event) {
            is Event.OnEnabledChange -> setEnabled(event.enabled)

            is Event.OnModeChange -> save { it.copy(mode = event.mode) }

            is Event.OnCalendarSelected -> save { it.copy(calendarId = event.calendarId) }

            is Event.OnReminderToggle -> save { it.copy(reminderMinutes = toggled(it.reminderMinutes, event.minutes)) }

            is Event.OnIntervalSelected -> save { it.copy(intervalMinutes = event.minutes) }

            is Event.OnBillsChange -> setCategory(AutoCalendarCategory.BillsAndInvoices, event.enabled)

            is Event.OnMeetingsChange -> setCategory(AutoCalendarCategory.Meetings, event.enabled)

            is Event.OnMeetingReminderToggle ->
                save { it.copy(meetingReminderMinutes = toggled(it.meetingReminderMinutes, event.minutes)) }

            is Event.OnPaymentCodeChange -> save { it.copy(includePaymentCode = event.include) }

            Event.OnRequestCalendarPermissionClick -> emitEffect(Effect.RequestCalendarPermission)

            Event.OnCalendarPermissionResult -> viewModelScope.launch { refreshCalendars() }

            Event.OnRequestNotificationPermissionClick -> emitEffect(Effect.RequestNotificationPermission)

            is Event.OnNotificationPermissionResult -> updateState { it.copy(notificationsGranted = event.granted) }

            Event.OnHistoryClick -> emitEffect(Effect.OpenHistory)

            Event.OnBackClick -> emitEffect(Effect.NavigateBack)
        }
    }

    private fun setEnabled(enabled: Boolean) {
        // Nothing can be written without the calendar permission, so the switch only turns on once it is granted.
        if (enabled && !calendarPermission.isGranted()) return
        save { it.copy(enabled = enabled) }
    }

    private fun toggled(current: List<Int>, minutes: Int): List<Int> =
        if (minutes in current) current - minutes else current + minutes

    private fun setCategory(category: AutoCalendarCategory, enabled: Boolean) {
        save { it.copy(categories = it.categories.withCategory(category, enabled)) }
    }

    private fun Set<AutoCalendarCategory>.withCategory(category: AutoCalendarCategory, enabled: Boolean) =
        if (enabled) this + category else this - category

    private fun save(transform: (AutoCalendarSettings) -> AutoCalendarSettings) {
        viewModelScope.launch {
            settingsRepository.update(transform)
            applySettings(settingsRepository.settings.first())
        }
    }

    private fun applySettings(settings: AutoCalendarSettings) {
        updateState {
            it.copy(
                isLoading = false,
                enabled = settings.enabled,
                mode = settings.mode,
                selectedCalendarId = settings.calendarId,
                reminderMinutes = settings.reminderMinutes.toSet(),
                intervalMinutes = settings.intervalMinutes,
                billsEnabled = AutoCalendarCategory.BillsAndInvoices in settings.categories,
                meetingsEnabled = AutoCalendarCategory.Meetings in settings.categories,
                meetingReminderMinutes = settings.meetingReminderMinutes.toSet(),
                includePaymentCode = settings.includePaymentCode,
            )
        }
    }

    private suspend fun refreshCalendars() {
        val granted = calendarPermission.isGranted()
        if (!granted) {
            updateState { it.copy(hasCalendarPermission = false, calendars = emptyList(), calendarsFailed = false) }
            return
        }
        when (val result = calendarWriter.listWritableCalendars()) {
            is CalendarWriteResult.Success -> {
                val calendars = result.value
                updateState {
                    it.copy(
                        hasCalendarPermission = true,
                        calendarsFailed = false,
                        calendars = calendars.map { calendar ->
                            CalendarOption(calendar.id, calendar.displayName, calendar.accountName)
                        },
                    )
                }
                chooseDefaultCalendar(calendars.map { it.id }, CalendarChoice.suggestDefault(calendars)?.id)
            }

            else -> updateState {
                it.copy(hasCalendarPermission = result !is CalendarWriteResult.PermissionDenied, calendarsFailed = true)
            }
        }
    }

    private suspend fun chooseDefaultCalendar(ids: List<Long>, suggested: Long?) {
        val current = state.value.selectedCalendarId
        if (suggested != null && (current == null || current !in ids)) {
            settingsRepository.update { it.copy(calendarId = suggested) }
            applySettings(settingsRepository.settings.first())
        }
    }
}
