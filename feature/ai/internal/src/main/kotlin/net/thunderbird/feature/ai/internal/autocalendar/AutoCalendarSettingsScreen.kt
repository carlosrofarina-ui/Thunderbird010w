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
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.molecule.input.SwitchInput
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.Effect
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.Event
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsContract.State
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
        if (state.meetingsEnabled) {
            MeetingReminderSection(state, onEvent)
        }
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
internal fun SectionTitle(text: String) {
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
