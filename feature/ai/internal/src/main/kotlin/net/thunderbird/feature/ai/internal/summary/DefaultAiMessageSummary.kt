package net.thunderbird.feature.ai.internal.summary

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonIcon
import net.thunderbird.components.ui.bolt.atom.button.ButtonIconDefaults
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.icon.Icons
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleSmall
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observeWithoutEffect
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiMessageSummary
import net.thunderbird.feature.ai.AiThreadMessage
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.calendar.AiCalendarAction
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.Event
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.Phase
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.State
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryAction
import net.thunderbird.feature.ai.internal.translate.AiTranslateAction
import net.thunderbird.feature.ai.internal.ui.AiCardError
import net.thunderbird.feature.ai.internal.ui.AiOnCard
import net.thunderbird.feature.ai.internal.ui.AiOnCardVariant
import net.thunderbird.feature.ai.internal.ui.AiSparkleIcon
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import net.thunderbird.feature.ai.internal.ui.aiSurface
import net.thunderbird.feature.ai.share.WhatsAppShare
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

internal class DefaultAiMessageSummary : AiMessageSummary {
    @Composable
    override fun Content(
        accountId: String,
        messageKey: String,
        subject: String?,
        textProvider: () -> String,
        threadKey: String,
        threadMessagesProvider: suspend () -> List<AiThreadMessage>,
        modifier: Modifier,
    ) {
        val viewModel: AiSummaryContract.ViewModel = koinViewModel<AiSummaryViewModel>(key = messageKey)
        val (state, dispatch) = viewModel.observeWithoutEffect()
        val context = LocalContext.current
        val canShareToWhatsApp = koinInject<AiFeatureAvailability>().isAvailable(AiFeature.Messaging)

        Column(modifier = modifier) {
            AiSummaryContent(
                state = state.value,
                onSummarizeClick = { dispatch(Event.OnSummarizeClick(accountId, subject, textProvider)) },
                onEvent = { dispatch(it) },
                onShareToWhatsApp = if (canShareToWhatsApp) {
                    { summary -> shareToWhatsApp(context, subject, summary) }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )
            AiThreadSummaryAction(
                accountId = accountId,
                messageKey = messageKey,
                threadKey = threadKey,
                messagesProvider = threadMessagesProvider,
                modifier = Modifier.fillMaxWidth(),
            )
            AiTranslateAction(
                accountId = accountId,
                messageKey = messageKey,
                subject = subject,
                textProvider = textProvider,
                modifier = Modifier.fillMaxWidth(),
            )
            AiCalendarAction(
                accountId = accountId,
                messageKey = messageKey,
                subject = subject,
                textProvider = textProvider,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun shareToWhatsApp(context: Context, subject: String?, summary: String) {
    val text = listOfNotNull(subject?.takeIf { it.isNotBlank() }, summary).joinToString(separator = "\n\n")
    try {
        context.startActivity(WhatsAppShare.createIntent(text))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.ai_internal_whatsapp_not_installed, Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun AiSummaryContent(
    state: State,
    onSummarizeClick: () -> Unit,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
    onShareToWhatsApp: ((String) -> Unit)? = null,
) {
    if (!state.isAvailable) return

    Column(
        modifier = modifier.padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.half),
    ) {
        if (state.phase == Phase.Idle) {
            AiSummarizeButton(
                onClick = onSummarizeClick,
                modifier = Modifier.testTag(AiSummaryTestTags.SUMMARIZE),
            )
        } else {
            AiSummaryCard(
                state = state,
                onSummarizeClick = onSummarizeClick,
                onEvent = onEvent,
                onShareToWhatsApp = onShareToWhatsApp,
            )
        }
    }

    if (state.isConsentDialogVisible) {
        AlertDialog(
            title = stringResource(R.string.ai_internal_consent_title),
            text = stringResource(R.string.ai_internal_consent_text),
            confirmText = stringResource(R.string.ai_internal_consent_accept),
            onConfirmClick = { onEvent(Event.OnConsentAccept) },
            onDismissRequest = { onEvent(Event.OnConsentDecline) },
            dismissText = stringResource(R.string.ai_internal_consent_decline),
            onDismissClick = { onEvent(Event.OnConsentDecline) },
        )
    }
}

@Composable
private fun AiSummaryCard(
    state: State,
    onSummarizeClick: () -> Unit,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
    onShareToWhatsApp: ((String) -> Unit)? = null,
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
                text = stringResource(R.string.ai_internal_summary_title),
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
        if (state.summary.isNotEmpty()) {
            TextBodyMedium(
                text = state.summary,
                color = AiOnCard,
                modifier = Modifier.testTag(AiSummaryTestTags.SUMMARY),
            )
        }
        // Only offered when the flag ai_messaging is on and the summary is complete.
        if (onShareToWhatsApp != null && state.phase == Phase.Done && state.summary.isNotEmpty()) {
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_summary_share_whatsapp),
                onClick = { onShareToWhatsApp(state.summary) },
                modifier = Modifier.testTag(AiSummaryTestTags.SHARE_WHATSAPP),
            )
        }
        if (state.phase is Phase.Failed) {
            TextBodyMedium(
                text = aiErrorMessage(state.phase.error) + state.errorDetail?.let { " ($it)" }.orEmpty(),
                color = AiCardError,
                modifier = Modifier.testTag(AiSummaryTestTags.ERROR),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_summary_retry),
                onClick = onSummarizeClick,
            )
        }
    }
}

@Composable
private fun AiSummarizeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.oneHalf),
        modifier = modifier
            .fillMaxWidth()
            .aiSurface()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.oneHalf),
    ) {
        AiSparkleIcon(modifier = Modifier.size(24.dp))
        TextTitleMedium(
            text = stringResource(R.string.ai_internal_summary_action),
            color = AiOnCard,
        )
    }
}

internal object AiSummaryTestTags {
    const val SUMMARIZE = "AiSummarySummarize"
    const val SUMMARY = "AiSummarySummary"
    const val ERROR = "AiSummaryError"
    const val SHARE_WHATSAPP = "AiSummaryShareWhatsApp"
}

@PreviewLightDark
@Composable
private fun AiSummaryContentPreview() {
    PreviewWithThemes {
        AiSummaryContent(
            state = State(isAvailable = true, phase = Phase.Done, summary = "• First point\n• Second point"),
            onSummarizeClick = {},
            onEvent = {},
        )
    }
}
