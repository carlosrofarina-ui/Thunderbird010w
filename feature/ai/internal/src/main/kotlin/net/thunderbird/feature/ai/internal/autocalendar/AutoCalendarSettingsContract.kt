package net.thunderbird.feature.ai.internal.autocalendar

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarMode
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings

internal interface AutoCalendarSettingsContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class CalendarOption(val id: Long, val name: String, val accountName: String)

    data class State(
        val isLoading: Boolean = true,
        val enabled: Boolean = false,
        val mode: AutoCalendarMode = AutoCalendarMode.Ask,
        val hasCalendarPermission: Boolean = false,
        val calendars: List<CalendarOption> = emptyList(),
        val calendarsFailed: Boolean = false,
        val selectedCalendarId: Long? = null,
        val reminderMinutes: Set<Int> = emptySet(),
        val intervalMinutes: Int = AutoCalendarSettings.DEFAULT_INTERVAL_MINUTES,
        val billsEnabled: Boolean = true,
        val meetingsEnabled: Boolean = false,
        val meetingReminderMinutes: Set<Int> = emptySet(),
        val includePaymentCode: Boolean = false,
        val notificationsGranted: Boolean = true,
    ) {
        /** Reminder choices shown: the usual ones plus any other value that is already saved. */
        val reminderChoices: List<Int>
            get() = (REMINDER_CHOICES + reminderMinutes).distinct().sortedDescending()

        /** Meeting reminder choices shown: the usual ones plus any other value that is already saved. */
        val meetingReminderChoices: List<Int>
            get() = (MEETING_REMINDER_CHOICES + meetingReminderMinutes).distinct().sortedDescending()

        val intervalChoices: List<Int>
            get() = (INTERVAL_CHOICES + intervalMinutes).distinct().sorted()

        val needsNotificationPermission: Boolean
            get() = mode != AutoCalendarMode.SuggestOnly && !notificationsGranted
    }

    sealed interface Event {
        data class OnEnabledChange(val enabled: Boolean) : Event
        data class OnModeChange(val mode: AutoCalendarMode) : Event
        data class OnCalendarSelected(val calendarId: Long) : Event
        data class OnReminderToggle(val minutes: Int) : Event
        data class OnIntervalSelected(val minutes: Int) : Event
        data class OnBillsChange(val enabled: Boolean) : Event
        data class OnMeetingsChange(val enabled: Boolean) : Event
        data class OnMeetingReminderToggle(val minutes: Int) : Event
        data class OnPaymentCodeChange(val include: Boolean) : Event
        data object OnRequestCalendarPermissionClick : Event
        data object OnCalendarPermissionResult : Event
        data object OnRequestNotificationPermissionClick : Event
        data class OnNotificationPermissionResult(val granted: Boolean) : Event
        data object OnHistoryClick : Event
        data object OnBackClick : Event
    }

    sealed interface Effect {
        data object NavigateBack : Effect
        data object OpenHistory : Effect
        data object RequestCalendarPermission : Effect
        data object RequestNotificationPermission : Effect
    }

    companion object {
        const val MINUTES_PER_HOUR = 60
        const val WEEK_MINUTES = 7 * AutoCalendarSettings.MINUTES_PER_DAY

        val REMINDER_CHOICES = listOf(
            WEEK_MINUTES,
            2 * AutoCalendarSettings.MINUTES_PER_DAY,
            AutoCalendarSettings.MINUTES_PER_DAY,
            MINUTES_PER_HOUR,
            0,
        )
        val MEETING_REMINDER_CHOICES = listOf(MINUTES_PER_HOUR, 30, 15, 10, 0)
        val INTERVAL_CHOICES = listOf(
            AutoCalendarSettings.MIN_INTERVAL_MINUTES,
            2 * AutoCalendarSettings.MIN_INTERVAL_MINUTES,
            MINUTES_PER_HOUR,
            3 * MINUTES_PER_HOUR,
            6 * MINUTES_PER_HOUR,
            AutoCalendarSettings.MINUTES_PER_DAY,
        )
    }
}
