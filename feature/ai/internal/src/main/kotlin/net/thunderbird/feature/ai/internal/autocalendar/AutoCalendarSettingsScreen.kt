package net.thunderbird.feature.ai.internal.autocalendar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.core.content.ContextCompat
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.button.RadioButton
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.molecule.input.CheckboxInput
import net.thunderbird.components.ui.bolt.molecule.input.SwitchInput
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.Effect
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.Event
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.State
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarMode
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import net.thunderbird.feature.mail.message.autocalendar.CalendarPermission
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun AutoCalendarSettingsScreen(
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AutoCalendarSettingsContract.ViewModel = koinViewModel<AutoCalendarSettingsViewModel>(),
) {
    val context = LocalContext.current
    // The permissions are asked for here and nowhere else, after the screen explained what they are for.
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.event(Event.OnCalendarPermissionResult)
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.event(Event.OnNotificationPermissionResult(it))
    }

    LaunchedEffect(Unit) {
        viewModel.event(Event.OnNotificationPermissionResult(areNotificationsGranted(context)))
    }

    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            Effect.NavigateBack -> onBack()
            Effect.OpenHistory -> onOpenHistory()
            Effect.RequestCalendarPermission -> calendarLauncher.launch(CalendarPermission.REQUIRED)
            Effect.RequestNotificationPermission ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
        }
    }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(R.string.ai_internal_autocal_title),
                onBackClick = { dispatch(Event.OnBackClick) },
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        AutoCalendarSettingsContent(
            state = state.value,
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

private fun areNotificationsGranted(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

@Composable
internal fun AutoCalendarSettingsContent(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = BoltTheme.spacings.double),
    ) {
        TextBodyMedium(
            text = stringResource(R.string.ai_internal_autocal_intro),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        )
        if (!state.hasCalendarPermission) {
            PermissionSection(
                title = R.string.ai_internal_autocal_permission_title,
                text = R.string.ai_internal_autocal_permission_text,
                button = R.string.ai_internal_autocal_permission_button,
                onClick = { onEvent(Event.OnRequestCalendarPermissionClick) },
            )
        }
        SwitchInput(
            text = stringResource(R.string.ai_internal_autocal_enabled),
            checked = state.enabled,
            onCheckedChange = { onEvent(Event.OnEnabledChange(it)) },
        )
        ModeSection(state, onEvent)
        if (state.needsNotificationPermission) {
            PermissionSection(
                title = R.string.ai_internal_autocal_notifications_title,
                text = R.string.ai_internal_autocal_notifications_text,
                button = R.string.ai_internal_autocal_notifications_button,
                onClick = { onEvent(Event.OnRequestNotificationPermissionClick) },
            )
        }
        if (state.hasCalendarPermission) {
            CalendarSection(state, onEvent)
        }
        ReminderSection(state, onEvent)
        IntervalSection(state, onEvent)
        CategorySection(state, onEvent)
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_autocal_history_button),
            onClick = { onEvent(Event.OnHistoryClick) },
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    TextTitleMedium(text = text, modifier = Modifier.padding(horizontal = BoltTheme.spacings.double))
}

@Composable
private fun PermissionSection(title: Int, text: Int, button: Int, onClick: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
    ) {
        TextTitleMedium(text = stringResource(title))
        TextBodyMedium(text = stringResource(text))
        ButtonFilled(text = stringResource(button), onClick = onClick)
    }
}

@Composable
private fun ModeSection(state: State, onEvent: (Event) -> Unit) {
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

@Composable
private fun CalendarSection(state: State, onEvent: (Event) -> Unit) {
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

@Composable
private fun ReminderSection(state: State, onEvent: (Event) -> Unit) {
    SectionTitle(stringResource(R.string.ai_internal_autocal_reminders_title))
    state.reminderChoices.forEach { minutes ->
        CheckboxInput(
            text = reminderLabel(minutes),
            checked = minutes in state.reminderMinutes,
            onCheckedChange = { onEvent(Event.OnReminderToggle(minutes)) },
        )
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
private fun IntervalSection(state: State, onEvent: (Event) -> Unit) {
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
private fun CategorySection(state: State, onEvent: (Event) -> Unit) {
    SectionTitle(stringResource(R.string.ai_internal_autocal_categories_title))
    CheckboxInput(
        text = stringResource(R.string.ai_internal_autocal_category_bills),
        checked = state.billsEnabled,
        onCheckedChange = { onEvent(Event.OnBillsChange(it)) },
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

@PreviewLightDark
@Composable
private fun AutoCalendarSettingsContentPreview() {
    PreviewWithThemes {
        AutoCalendarSettingsContent(
            state = State(isLoading = false, hasCalendarPermission = true),
            onEvent = {},
        )
    }
}
