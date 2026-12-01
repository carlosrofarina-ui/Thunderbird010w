package net.thunderbird.feature.ai.internal.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonIcon
import net.thunderbird.components.ui.bolt.atom.button.ButtonIconDefaults
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.icon.Icons
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextTitleSmall
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observeWithoutEffect
import net.thunderbird.feature.ai.AiThreadMessage
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryContract.Event
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryContract.Phase
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryContract.State
import net.thunderbird.feature.ai.internal.ui.AiCardError
import net.thunderbird.feature.ai.internal.ui.AiOnCard
import net.thunderbird.feature.ai.internal.ui.AiOnCardVariant
import net.thunderbird.feature.ai.internal.ui.AiSparkleIcon
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import net.thunderbird.feature.ai.internal.ui.aiSurface
import org.koin.compose.viewmodel.koinViewModel

/**
 * "Summarize the whole conversation": sends the messages of the thread (newest first when they do not all fit) and
 * shows a card with the summary, decisions, pending items and owners. Hidden when [threadKey] is blank.
 */
@Composable
internal fun AiThreadSummaryAction(
    accountId: String,
    messageKey: String,
    threadKey: String,
    messagesProvider: suspend () -> List<AiThreadMessage>,
    modifier: Modifier = Modifier,
) {
    if (threadKey.isBlank()) return

    val viewModel: AiThreadSummaryContract.ViewModel =
        koinViewModel<AiThreadSummaryViewModel>(key = "thread-summary-$messageKey")
    val (state, dispatch) = viewModel.observeWithoutEffect()
    AiThreadSummaryContent(
        state = state.value,
        onSummarizeClick = { dispatch(Event.OnSummarizeClick(accountId, threadKey, messagesProvider)) },
        onEvent = { dispatch(it) },
        modifier = modifier,
    )
}

@Composable
internal fun AiThreadSummaryContent(
    state: State,
    onSummarizeClick: () -> Unit,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.isAvailable) return

    Column(
        modifier = modifier.padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.half),
    ) {
        if (state.phase == Phase.Idle) {
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_thread_summary_action),
                onClick = onSummarizeClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AiThreadSummaryTestTags.SUMMARIZE),
            )
        } else {
            AiThreadSummaryCard(state = state, onSummarizeClick = onSummarizeClick, onEvent = onEvent)
        }
    }

    if (state.isConsentDialogVisible) {
        AlertDialog(
            title = stringResource(R.string.ai_internal_consent_title),
            text = stringResource(R.string.ai_internal_thread_summary_consent_text),
            confirmText = stringResource(R.string.ai_internal_consent_accept),
            onConfirmClick = { onEvent(Event.OnConsentAccept) },
            onDismissRequest = { onEvent(Event.OnConsentDecline) },
            dismissText = stringResource(R.string.ai_internal_consent_decline),
            onDismissClick = { onEvent(Event.OnConsentDecline) },
        )
    }
}

@Composable
private fun AiThreadSummaryCard(
    state: State,
    onSummarizeClick: () -> Unit,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = modifier
            .fillMaxWidth()
            .aiSurface()
            .padding(BoltTheme.spacings.double),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        ) {
            AiSparkleIcon(modifier = Modifier.size(20.dp))
            TextTitleSmall(
                text = stringResource(R.string.ai_internal_thread_summary_title),
                color = AiOnCard,
                modifier = Modifier.weight(1f),
            )
            if (state.phase == Phase.Running) {
                CircularProgressIndicator(modifier = Modifier.size(BoltTheme.spacings.triple))
            }
            ButtonIcon(
                onClick = { onEvent(Event.OnCloseClick) },
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.ai_internal_summary_close),
                colors = ButtonIconDefaults.buttonIconColors(contentColor = AiOnCardVariant),
            )
        }

        state.summary?.let { summary ->
            if (summary.summary.isNotEmpty()) {
                TextBodyMedium(
                    text = summary.summary,
                    color = AiOnCard,
                    modifier = Modifier.testTag(AiThreadSummaryTestTags.SUMMARY),
                )
            }
            AiThreadSummarySection(R.string.ai_internal_thread_summary_decisions, summary.decisions)
            AiThreadSummarySection(R.string.ai_internal_thread_summary_pending, summary.pending)
            AiThreadSummarySection(R.string.ai_internal_thread_summary_owners, summary.owners)
        }

        if (state.isFromCache) {
            TextBodySmall(
                text = stringResource(R.string.ai_internal_thread_summary_cached),
                color = AiOnCardVariant,
            )
        }

        if (state.phase is Phase.Failed) {
            TextBodyMedium(
                text = aiErrorMessage(state.phase.error) + state.errorDetail?.let { " ($it)" }.orEmpty(),
                color = AiCardError,
                modifier = Modifier.testTag(AiThreadSummaryTestTags.ERROR),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_summary_retry),
                onClick = onSummarizeClick,
            )
        }
    }
}

@Composable
private fun AiThreadSummarySection(titleRes: Int, text: String) {
    if (text.isEmpty()) return
    Column(modifier = Modifier.padding(top = BoltTheme.spacings.half)) {
        TextTitleSmall(text = stringResource(titleRes), color = AiOnCard)
        TextBodyMedium(text = text, color = AiOnCard)
    }
}

internal object AiThreadSummaryTestTags {
    const val SUMMARIZE = "AiThreadSummarySummarize"
    const val SUMMARY = "AiThreadSummarySummary"
    const val ERROR = "AiThreadSummaryError"
}

@PreviewLightDark
@Composable
private fun AiThreadSummaryContentPreview() {
    PreviewWithThemes {
        AiThreadSummaryContent(
            state = State(
                isAvailable = true,
                phase = Phase.Done,
                summary = ParsedThreadSummary(
                    summary = "The team approved the budget.",
                    decisions = "- Launch on Friday",
                    pending = "- Send the invoices",
                    owners = "- Ana: invoices",
                ),
            ),
            onSummarizeClick = {},
            onEvent = {},
        )
    }
}
