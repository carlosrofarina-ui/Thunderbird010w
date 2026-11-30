package net.thunderbird.feature.ai.internal.autocalendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import net.thunderbird.components.ui.bolt.atom.button.RadioButton
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.molecule.input.CheckboxInput
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.Event
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.State
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarMode
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings

@Composable
internal fun ModeSection(state: State, onEvent: (Event) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        SectionTitle(stringResource(R.string.ai_internal_autocal_mode_title))
        val modes = listOf(
            AutoCalendarMode.Ask to R.string.ai_internal_autocal_mode_ask,
            AutoCalendarMode.Auto to R.string.ai_internal_autocal_mode_auto,
            AutoCalendarMode.SuggestOnly to R.string.ai_internal_autocal_mode_suggest,
        )
        Column(modifier = Modifier.padding(horizontal = BoltTheme.spacings.double)) {
            modes.forEach { (mode, label) ->
                RadioButton(
                    selected = state.mode == mode,
                    label = stringResource(label),
                    onClick = { onEvent(Event.OnModeChange(mode)) },
                )
            }
        }
    }
}

@Composable
internal fun CalendarSection(state: State, onEvent: (Event) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        SectionTitle(stringResource(R.string.ai_internal_autocal_calendar_title))
        Column(modifier = Modifier.padding(horizontal = BoltTheme.spacings.double)) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_autocal_calendar_hint))
            when {
                state.calendarsFailed -> TextBodyMedium(stringResource(R.string.ai_internal_autocal_calendar_failed))

                state.calendars.isEmpty() -> TextBodyMedium(stringResource(R.string.ai_internal_autocal_calendar_none))

                else -> state.calendars.forEach { calendar ->
                    RadioButton(
                        selected = state.selectedCalendarId == calendar.id,
                        label = stringResource(
                            R.string.ai_internal_autocal_calendar_option,
                            calendar.name,
                            calendar.accountName,
                        ),
                        onClick = { onEvent(Event.OnCalendarSelected(calendar.id)) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun ReminderSection(state: State, onEvent: (Event) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        SectionTitle(stringResource(R.string.ai_internal_autocal_reminders_title))
        state.reminderChoices.forEach { minutes ->
            CheckboxInput(
                text = reminderLabel(minutes),
                checked = minutes in state.reminderMinutes,
                onCheckedChange = { onEvent(Event.OnReminderToggle(minutes)) },
            )
        }
    }
}

@Composable
internal fun MeetingReminderSection(state: State, onEvent: (Event) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        SectionTitle(stringResource(R.string.ai_internal_autocal_meeting_reminders_title))
        state.meetingReminderChoices.forEach { minutes ->
            CheckboxInput(
                text = reminderLabel(minutes),
                checked = minutes in state.meetingReminderMinutes,
                onCheckedChange = { onEvent(Event.OnMeetingReminderToggle(minutes)) },
            )
        }
    }
}

@Composable
private fun reminderLabel(minutes: Int): String = when (minutes) {
    AutoCalendarSettingsContract.WEEK_MINUTES -> stringResource(R.string.ai_internal_autocal_reminder_week)
    2 * AutoCalendarSettings.MINUTES_PER_DAY -> stringResource(R.string.ai_internal_autocal_reminder_two_days)
    AutoCalendarSettings.MINUTES_PER_DAY -> stringResource(R.string.ai_internal_autocal_reminder_day)
    AutoCalendarSettingsContract.MINUTES_PER_HOUR -> stringResource(R.string.ai_internal_autocal_reminder_hour)
    0 -> stringResource(R.string.ai_internal_autocal_reminder_start)
    else -> stringResource(R.string.ai_internal_autocal_reminder_other, minutes)
}

@Composable
internal fun IntervalSection(state: State, onEvent: (Event) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        SectionTitle(stringResource(R.string.ai_internal_autocal_interval_title))
        Column(modifier = Modifier.padding(horizontal = BoltTheme.spacings.double)) {
            state.intervalChoices.forEach { minutes ->
                RadioButton(
                    selected = state.intervalMinutes == minutes,
                    label = intervalLabel(minutes),
                    onClick = { onEvent(Event.OnIntervalSelected(minutes)) },
                )
            }
        }
    }
}

@Composable
private fun intervalLabel(minutes: Int): String = when {
    minutes == AutoCalendarSettings.MINUTES_PER_DAY -> stringResource(R.string.ai_internal_autocal_interval_day)

    minutes == AutoCalendarSettingsContract.MINUTES_PER_HOUR ->
        stringResource(R.string.ai_internal_autocal_interval_hour)

    minutes > AutoCalendarSettingsContract.MINUTES_PER_HOUR &&
        minutes % AutoCalendarSettingsContract.MINUTES_PER_HOUR == 0 ->
        stringResource(
            R.string.ai_internal_autocal_interval_hours,
            minutes / AutoCalendarSettingsContract.MINUTES_PER_HOUR,
        )

    else -> stringResource(R.string.ai_internal_autocal_interval_minutes, minutes)
}

@Composable
internal fun CategorySection(state: State, onEvent: (Event) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        SectionTitle(stringResource(R.string.ai_internal_autocal_categories_title))
        CheckboxInput(
            text = stringResource(R.string.ai_internal_autocal_category_bills),
            checked = state.billsEnabled,
            onCheckedChange = { onEvent(Event.OnBillsChange(it)) },
        )
        CheckboxInput(
            text = stringResource(R.string.ai_internal_autocal_category_meetings),
            checked = state.meetingsEnabled,
            onCheckedChange = { onEvent(Event.OnMeetingsChange(it)) },
        )
        TextBodyMedium(
            text = stringResource(R.string.ai_internal_autocal_category_meetings_hint),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        )
        CheckboxInput(
            text = stringResource(R.string.ai_internal_autocal_payment_code),
            checked = state.includePaymentCode,
            onCheckedChange = { onEvent(Event.OnPaymentCodeChange(it)) },
        )
        TextBodyMedium(
            text = stringResource(R.string.ai_internal_autocal_payment_code_hint),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        )
    }
}
