package net.thunderbird.feature.ai.internal.autocalendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.Effect
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.Event
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.Message
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.State
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEventText
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun AutoCalendarHistoryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AutoCalendarHistoryContract.ViewModel = koinViewModel<AutoCalendarHistoryViewModel>(),
) {
    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            Effect.NavigateBack -> onBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(R.string.ai_internal_autocal_history_title),
                onBackClick = { dispatch(Event.OnBackClick) },
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        AutoCalendarHistoryContent(
            state = state.value,
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun AutoCalendarHistoryContent(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(BoltTheme.spacings.double),
    ) {
        state.message?.let {
            TextBodyMedium(text = messageText(it))
        }
        if (!state.isLoading && state.entries.isEmpty()) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_autocal_history_empty))
        }
        state.entries.forEach { entry -> EntryCard(entry, onEvent) }
    }
}

@Composable
private fun messageText(message: Message): String = when (message) {
    Message.Added -> stringResource(R.string.ai_internal_autocal_message_added)
    Message.NoCalendar -> stringResource(R.string.ai_internal_autocal_message_no_calendar)
    Message.PermissionDenied -> stringResource(R.string.ai_internal_autocal_message_permission)
    Message.Failed -> stringResource(R.string.ai_internal_autocal_message_failed)
}

@Composable
private fun EntryCard(entry: AutoCalendarEntry, onEvent: (Event) -> Unit) {
    val candidate = entry.candidate
    val meeting = candidate.meeting
    val date = candidate.dueDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            TextBodyMedium(text = typeText(entry.category))
            TextTitleMedium(text = candidate.issuer.ifBlank { entry.sender })
            if (meeting != null) {
                val time = meeting.startTime.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                TextBodyMedium(
                    text = listOfNotNull(
                        stringResource(R.string.ai_internal_autocal_starts, "$date $time"),
                        meeting.location,
                    ).joinToString(" · "),
                )
            } else {
                TextBodyMedium(
                    text = listOfNotNull(
                        candidate.amountCents?.let(AutoCalendarEventText::amount),
                        stringResource(R.string.ai_internal_autocal_due, date),
                    ).joinToString(" · "),
                )
            }
            TextBodyMedium(text = statusText(entry.status))
            EntryActions(entry, onEvent)
        }
    }
}

@Composable
private fun typeText(category: AutoCalendarCategory): String = when (category) {
    AutoCalendarCategory.BillsAndInvoices -> stringResource(R.string.ai_internal_autocal_type_bill)
    AutoCalendarCategory.Meetings -> stringResource(R.string.ai_internal_autocal_type_meeting)
}

@Composable
private fun statusText(status: AutoCalendarEntryStatus): String = when (status) {
    AutoCalendarEntryStatus.Suggested -> stringResource(R.string.ai_internal_autocal_status_suggested)
    AutoCalendarEntryStatus.Added -> stringResource(R.string.ai_internal_autocal_status_added)
    AutoCalendarEntryStatus.Ignored -> stringResource(R.string.ai_internal_autocal_status_ignored)
    AutoCalendarEntryStatus.Undone -> stringResource(R.string.ai_internal_autocal_status_undone)
    AutoCalendarEntryStatus.Failed -> stringResource(R.string.ai_internal_autocal_status_failed)
    AutoCalendarEntryStatus.Cancelled -> stringResource(R.string.ai_internal_autocal_status_cancelled)
}

@Composable
private fun EntryActions(entry: AutoCalendarEntry, onEvent: (Event) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        when (entry.status) {
            AutoCalendarEntryStatus.Suggested, AutoCalendarEntryStatus.Failed -> {
                ButtonFilled(
                    text = stringResource(R.string.ai_internal_autocal_action_add),
                    onClick = { onEvent(Event.OnAddClick(entry)) },
                )
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_autocal_action_ignore),
                    onClick = { onEvent(Event.OnIgnoreClick(entry)) },
                )
            }

            AutoCalendarEntryStatus.Added -> ButtonOutlined(
                text = stringResource(R.string.ai_internal_autocal_action_undo),
                onClick = { onEvent(Event.OnUndoClick(entry)) },
            )

            // Ignored, undone and cancelled entries stay as a record.
            AutoCalendarEntryStatus.Ignored, AutoCalendarEntryStatus.Undone, AutoCalendarEntryStatus.Cancelled -> Unit
        }
    }
}
