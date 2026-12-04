package net.thunderbird.feature.ai.internal.focus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import java.text.DateFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.button.ButtonText
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.atom.textfield.TextFieldOutlined
import net.thunderbird.components.ui.bolt.molecule.input.SwitchInput
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.focus.FocusDuration
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun FocusScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FocusViewModel = koinViewModel<FocusViewModel>(),
) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(R.string.ai_internal_focus_title),
                onBackClick = onBack,
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        FocusContent(
            state = state,
            actions = FocusActionsUi(
                onStart = viewModel::start,
                onStop = viewModel::stop,
                onScheduleEnabled = viewModel::setScheduleEnabled,
                onToggleDay = viewModel::toggleDay,
                onShiftStart = viewModel::shiftStart,
                onShiftEnd = viewModel::shiftEnd,
                onAddVip = viewModel::addVip,
                onRemoveVip = viewModel::removeVip,
            ),
            modifier = Modifier.padding(innerPadding),
        )
    }
}

internal class FocusActionsUi(
    val onStart: (FocusDuration) -> Unit,
    val onStop: () -> Unit,
    val onScheduleEnabled: (Boolean) -> Unit,
    val onToggleDay: (DayOfWeek) -> Unit,
    val onShiftStart: (Int) -> Unit,
    val onShiftEnd: (Int) -> Unit,
    val onAddVip: (String) -> Unit,
    val onRemoveVip: (String) -> Unit,
)

@Composable
internal fun FocusContent(
    state: FocusUiState,
    actions: FocusActionsUi,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = BoltTheme.spacings.double),
    ) {
        StatusCard(state, actions)
        ScheduleCard(state, actions)
        VipCard(state, actions)
        TextBodyMedium(
            text = stringResource(R.string.ai_internal_focus_privacy),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        )
    }
}

@Composable
private fun FocusCard(content: @Composable () -> Unit) {
    CardOutlined(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            content()
        }
    }
}

@Composable
private fun StatusCard(state: FocusUiState, actions: FocusActionsUi) {
    FocusCard {
        TextTitleMedium(text = stringResource(R.string.ai_internal_focus_status_title))
        if (state.isDoNotDisturbOn) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_focus_dnd_on))
        }
        if (state.isActive) {
            TextBodyMedium(
                text = state.endsAtMillis?.let {
                    stringResource(R.string.ai_internal_focus_active_until, formatTime(it))
                } ?: stringResource(R.string.ai_internal_focus_active_manual),
            )
            TextBodyMedium(text = stringResource(R.string.ai_internal_focus_held_count, state.heldCount))
            ButtonFilled(text = stringResource(R.string.ai_internal_focus_turn_off), onClick = actions.onStop)
        } else {
            TextBodyMedium(text = stringResource(R.string.ai_internal_focus_inactive))
            FocusDuration.entries.forEach { duration ->
                ButtonOutlined(
                    text = stringResource(durationLabel(duration)),
                    onClick = { actions.onStart(duration) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ScheduleCard(state: FocusUiState, actions: FocusActionsUi) {
    val schedule = state.schedule
    FocusCard {
        TextTitleMedium(text = stringResource(R.string.ai_internal_focus_schedule_title))
        SwitchInput(
            text = stringResource(R.string.ai_internal_focus_schedule_enabled),
            checked = schedule.enabled,
            onCheckedChange = actions.onScheduleEnabled,
        )
        if (schedule.enabled) {
            DayOfWeek.entries.forEach { day ->
                SwitchInput(
                    text = day.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                    checked = day in schedule.days,
                    onCheckedChange = { actions.onToggleDay(day) },
                )
            }
            TimeStepper(
                label = stringResource(R.string.ai_internal_focus_schedule_from, schedule.start.toString()),
                onShift = actions.onShiftStart,
            )
            TimeStepper(
                label = stringResource(R.string.ai_internal_focus_schedule_to, schedule.end.toString()),
                onShift = actions.onShiftEnd,
            )
        }
    }
}

@Composable
private fun TimeStepper(label: String, onShift: (Int) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = Modifier.fillMaxWidth(),
    ) {
        TextBodyMedium(text = label, modifier = Modifier.weight(1f))
        ButtonOutlined(text = "−30", onClick = { onShift(-TIME_STEP_MINUTES) })
        ButtonOutlined(text = "+30", onClick = { onShift(TIME_STEP_MINUTES) })
    }
}

@Composable
private fun VipCard(state: FocusUiState, actions: FocusActionsUi) {
    var newVip by remember { mutableStateOf("") }
    FocusCard {
        TextTitleMedium(text = stringResource(R.string.ai_internal_focus_vip_title))
        TextBodyMedium(text = stringResource(R.string.ai_internal_focus_vip_text))
        state.vips.forEach { vip ->
            Row(modifier = Modifier.fillMaxWidth()) {
                TextBodyMedium(text = vip, modifier = Modifier.weight(1f), overflow = TextOverflow.Ellipsis)
                ButtonText(
                    text = stringResource(R.string.ai_internal_focus_vip_remove),
                    onClick = { actions.onRemoveVip(vip) },
                )
            }
        }
        TextFieldOutlined(
            value = newVip,
            onValueChange = { newVip = it },
            label = stringResource(R.string.ai_internal_focus_vip_hint),
            hasError = state.vipError,
            modifier = Modifier.fillMaxWidth(),
        )
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_focus_vip_add),
            onClick = {
                actions.onAddVip(newVip)
                newVip = ""
            },
        )
        if (state.suggestions.isNotEmpty()) {
            TextTitleMedium(text = stringResource(R.string.ai_internal_focus_vip_suggestions))
            state.suggestions.forEach { person ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextBodyMedium(
                        text = person.name.ifBlank { person.email } + " · " + person.email,
                        modifier = Modifier.weight(1f),
                        overflow = TextOverflow.Ellipsis,
                    )
                    ButtonText(
                        text = stringResource(R.string.ai_internal_focus_vip_add),
                        onClick = { actions.onAddVip(person.email) },
                    )
                }
            }
        }
    }
}

private fun durationLabel(duration: FocusDuration): Int = when (duration) {
    FocusDuration.Min30 -> R.string.ai_internal_focus_duration_30m
    FocusDuration.Hour1 -> R.string.ai_internal_focus_duration_1h
    FocusDuration.Hour2 -> R.string.ai_internal_focus_duration_2h
    FocusDuration.UntilTomorrow8 -> R.string.ai_internal_focus_duration_tomorrow
    FocusDuration.UntilOff -> R.string.ai_internal_focus_duration_off
}

private fun formatTime(millis: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))

private const val TIME_STEP_MINUTES = 30
