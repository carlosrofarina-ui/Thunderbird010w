package net.thunderbird.feature.ai.internal.quickreply

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleSmall
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiQuickReplySuggestions
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.Effect
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.Event
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.Phase
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.State
import net.thunderbird.feature.ai.internal.ui.AiCardError
import net.thunderbird.feature.ai.internal.ui.AiOnCard
import net.thunderbird.feature.ai.internal.ui.AiOnCardVariant
import net.thunderbird.feature.ai.internal.ui.AiSparkleIcon
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import net.thunderbird.feature.ai.internal.ui.aiSurface
import org.koin.compose.viewmodel.koinViewModel

internal class DefaultAiQuickReplySuggestions : AiQuickReplySuggestions {
    @Suppress("UnstableCollections")
    @Composable
    override fun Content(
        accountId: String,
        messageKey: String,
        subject: String?,
        senderAddress: String?,
        selfAddresses: List<String>,
        textProvider: () -> String,
        onReplyClick: (String) -> Unit,
        modifier: Modifier,
    ) {
        val viewModel: AiQuickReplyContract.ViewModel =
            koinViewModel<AiQuickReplyViewModel>(key = "quick-reply-$messageKey")
        val (state, dispatch) = viewModel.observe { effect ->
            when (effect) {
                is Effect.OpenReply -> onReplyClick(effect.text)
            }
        }

        LaunchedEffect(messageKey) {
            dispatch(Event.OnOpen(accountId, messageKey, subject, senderAddress, selfAddresses, textProvider))
        }

        AiQuickReplyContent(
            state = state.value,
            onEvent = { dispatch(it) },
            modifier = modifier,
        )
    }
}

@Composable
internal fun AiQuickReplyContent(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.isAvailable || state.phase == Phase.Hidden) return

    Column(
        modifier = modifier.padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.half),
    ) {
        when (val phase = state.phase) {
            Phase.Hidden -> Unit

            Phase.Offer -> QuickReplyOffer(onEvent = onEvent)

            Phase.Loading -> QuickReplyLoading()

            Phase.Ready -> QuickReplyReady(suggestions = state.suggestions, onEvent = onEvent)

            Phase.Empty -> QuickReplyEmpty()

            is Phase.Failed -> QuickReplyFailed(
                error = phase.error,
                errorDetail = state.errorDetail,
                onEvent = onEvent,
            )
        }
    }

    if (state.isConsentDialogVisible) {
        AlertDialog(
            title = stringResource(R.string.ai_internal_consent_title),
            text = stringResource(R.string.ai_internal_quick_reply_consent_text),
            confirmText = stringResource(R.string.ai_internal_consent_accept),
            onConfirmClick = { onEvent(Event.OnConsentAccept) },
            onDismissRequest = { onEvent(Event.OnConsentDecline) },
            dismissText = stringResource(R.string.ai_internal_consent_decline),
            onDismissClick = { onEvent(Event.OnConsentDecline) },
        )
    }
}

@Composable
private fun QuickReplyOffer(onEvent: (Event) -> Unit) {
    QuickReplyCard {
        QuickReplyHeader()
        TextBodyMedium(
            text = stringResource(R.string.ai_internal_quick_reply_offer_text),
            color = AiOnCardVariant,
        )
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_quick_reply_action),
            onClick = { onEvent(Event.OnSuggestClick) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(AiQuickReplyTestTags.OFFER),
        )
    }
}

@Composable
private fun QuickReplyLoading() {
    QuickReplyCard {
        QuickReplyHeader(trailing = {
            CircularProgressIndicator(modifier = Modifier.size(BoltTheme.spacings.triple))
        })
    }
}

@Suppress("UnstableCollections")
@Composable
private fun QuickReplyReady(suggestions: List<String>, onEvent: (Event) -> Unit) {
    QuickReplyCard {
        QuickReplyHeader()
        suggestions.take(MAX_SUGGESTIONS).forEachIndexed { index, suggestion ->
            ButtonOutlined(
                text = suggestion,
                onClick = { onEvent(Event.OnSuggestionClick(suggestion)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AiQuickReplyTestTags.CHIP_PREFIX + index),
            )
        }
    }
}

@Composable
private fun QuickReplyEmpty() {
    QuickReplyCard {
        QuickReplyHeader()
        TextBodyMedium(
            text = stringResource(R.string.ai_internal_quick_reply_empty),
            color = AiOnCardVariant,
        )
    }
}

@Composable
private fun QuickReplyFailed(error: AiError, errorDetail: String?, onEvent: (Event) -> Unit) {
    QuickReplyCard {
        QuickReplyHeader()
        TextBodyMedium(
            text = aiErrorMessage(error) + errorDetail?.let { " ($it)" }.orEmpty(),
            color = AiCardError,
            modifier = Modifier.testTag(AiQuickReplyTestTags.ERROR),
        )
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_summary_retry),
            onClick = { onEvent(Event.OnRetryClick) },
            modifier = Modifier.testTag(AiQuickReplyTestTags.RETRY),
        )
    }
}

@Composable
private fun QuickReplyCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = Modifier
            .fillMaxWidth()
            .aiSurface()
            .padding(BoltTheme.spacings.double),
    ) {
        content()
    }
}

@Composable
private fun QuickReplyHeader(trailing: (@Composable () -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
    ) {
        AiSparkleIcon(modifier = Modifier.size(20.dp))
        TextTitleSmall(
            text = stringResource(R.string.ai_internal_quick_reply_title),
            color = AiOnCard,
            modifier = Modifier
                .weight(1f)
                .testTag(AiQuickReplyTestTags.TITLE),
        )
        trailing?.invoke()
    }
}

internal object AiQuickReplyTestTags {
    const val OFFER = "AiQuickReplyOffer"
    const val TITLE = "AiQuickReplyTitle"
    const val ERROR = "AiQuickReplyError"
    const val RETRY = "AiQuickReplyRetry"
    const val CHIP_PREFIX = "AiQuickReplyChip"
}

private const val MAX_SUGGESTIONS = 3

@PreviewLightDark
@Composable
private fun AiQuickReplyContentPreview() {
    PreviewWithThemes {
        AiQuickReplyContent(
            state = State(
                isAvailable = true,
                phase = Phase.Ready,
                suggestions = listOf("Sim, confirmo.", "Vou verificar e aviso.", "Obrigado pelo aviso."),
            ),
            onEvent = {},
        )
    }
}
