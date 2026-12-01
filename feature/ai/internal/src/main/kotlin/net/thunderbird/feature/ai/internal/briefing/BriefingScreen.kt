package net.thunderbird.feature.ai.internal.briefing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.briefing.BriefingContract.Event
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.MeetingKeys
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
internal fun BriefingScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BriefingContract.ViewModel = koinViewModel<BriefingViewModel>(),
    mailbox: CopilotMailbox = koinInject(),
) {
    val context = LocalContext.current
    val (state, dispatch) = viewModel.observe { }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(R.string.ai_internal_briefing_title),
                onBackClick = onBack,
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        BriefingScreenContent(
            state = state.value,
            onRetrySummary = { dispatch(Event.OnRetrySummary) },
            onOpenMessage = { key -> mailbox.openMessage(context, key) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun BriefingScreenContent(
    state: BriefingContract.State,
    onRetrySummary: () -> Unit,
    onOpenMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = state.content
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        contentPadding = PaddingValues(BoltTheme.spacings.double),
        modifier = modifier
            .fillMaxWidth()
            .testTag(BriefingTestTags.LIST),
    ) {
        item {
            SummaryCard(state = state, onRetrySummary = onRetrySummary)
        }
        if (!state.isLoading && content.isEmpty) {
            item {
                TextBodyMedium(
                    text = stringResource(R.string.ai_internal_briefing_empty),
                    modifier = Modifier.testTag(BriefingTestTags.EMPTY),
                )
            }
        }
        if (content.meetings.isNotEmpty()) {
            item { SectionTitle(R.string.ai_internal_briefing_meetings_title) }
            items(content.meetings, key = { "meeting:${it.candidate.messageId}" }) { entry ->
                MeetingCard(
                    entry = entry,
                    onClick = { onOpenMessage(MeetingKeys.sourceMessageId(entry.candidate.messageId)) },
                )
            }
        }
        if (content.importantUnread.isNotEmpty()) {
            item { SectionTitle(R.string.ai_internal_briefing_important_title) }
            items(content.importantUnread, key = { "message:${it.key}" }) { message ->
                MessageCard(message = message, onClick = { onOpenMessage(message.key) })
            }
        }
        if (content.overdueFollowUps.isNotEmpty()) {
            item { SectionTitle(R.string.ai_internal_briefing_followups_title) }
            items(content.overdueFollowUps, key = { "followup:${it.key}" }) { reminder ->
                FollowUpCard(reminder = reminder)
            }
        }
        if (content.tasks.isNotEmpty()) {
            item { SectionTitle(R.string.ai_internal_briefing_tasks_title) }
            items(content.tasks, key = { "task:${it.id}" }) { task ->
                TaskCard(task = task, onClick = { onOpenMessage(task.messageId) })
            }
        }
    }
}

@Composable
private fun SummaryCard(state: BriefingContract.State, onRetrySummary: () -> Unit) {
    if (state.summary.isBlank() && !state.isSummaryLoading && !state.summaryFailed) return

    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = stringResource(R.string.ai_internal_briefing_summary_title))
            when {
                state.summary.isNotBlank() -> TextBodyMedium(
                    text = state.summary,
                    modifier = Modifier.testTag(BriefingTestTags.SUMMARY),
                )

                state.summaryFailed -> {
                    TextBodyMedium(text = stringResource(R.string.ai_internal_briefing_summary_failed))
                    ButtonOutlined(
                        text = stringResource(R.string.ai_internal_briefing_summary_retry),
                        onClick = onRetrySummary,
                    )
                }

                else -> TextBodyMedium(text = stringResource(R.string.ai_internal_briefing_summary_loading))
            }
        }
    }
}

@Composable
private fun MeetingCard(entry: AutoCalendarEntry, onClick: () -> Unit) {
    val start = entry.candidate.meeting?.startTime?.format(TIME_FORMAT)
    CardOutlined(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(
                text = entry.candidate.issuer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (start != null) {
                TextBodyMedium(text = stringResource(R.string.ai_internal_briefing_starts, start))
            }
            entry.candidate.meeting?.location?.takeIf { it.isNotBlank() }?.let { location ->
                TextBodyMedium(text = location, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MessageCard(message: CopilotMessage, onClick: () -> Unit) {
    CardOutlined(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(
                text = message.subject.ifBlank { message.sender },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TextBodyMedium(
                text = listOf(message.sender, message.accountName)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FollowUpCard(reminder: FollowUpReminder) {
    val due = Instant.ofEpochMilli(reminder.dueMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(
                text = reminder.subject,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TextBodyMedium(
                text = stringResource(R.string.ai_internal_briefing_followup_due, due.format(DATE_FORMAT)),
            )
        }
    }
}

@Composable
private fun TaskCard(task: EmailTask, onClick: () -> Unit) {
    CardOutlined(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(
                text = task.description,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            task.dueDate?.let { due ->
                TextBodyMedium(
                    text = stringResource(R.string.ai_internal_briefing_task_due, due.format(DATE_FORMAT)),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: Int) {
    TextTitleMedium(text = stringResource(title))
}

internal object BriefingTestTags {
    const val LIST = "BriefingList"
    const val EMPTY = "BriefingEmpty"
    const val SUMMARY = "BriefingSummary"
}

@PreviewLightDark
@Composable
private fun BriefingScreenContentPreview() {
    PreviewWithThemes {
        BriefingScreenContent(
            state = BriefingContract.State(isLoading = false, summary = "Dia com três compromissos."),
            onRetrySummary = {},
            onOpenMessage = {},
        )
    }
}
