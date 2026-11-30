package net.thunderbird.feature.ai.internal.translate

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
import androidx.compose.ui.unit.dp
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleSmall
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observeWithoutEffect
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.translate.AiTranslateContract.Event
import net.thunderbird.feature.ai.internal.translate.AiTranslateContract.Phase
import net.thunderbird.feature.ai.internal.translate.AiTranslateContract.State
import net.thunderbird.feature.ai.internal.ui.AiCardError
import net.thunderbird.feature.ai.internal.ui.AiOnCard
import net.thunderbird.feature.ai.internal.ui.AiSparkleIcon
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import net.thunderbird.feature.ai.internal.ui.aiSurface
import org.koin.compose.viewmodel.koinViewModel

/**
 * "Translate": shows the message translated into the device language in a card, with a button to go back to the
 * original message. The offer is always available when the feature is on, since detecting the language reliably
 * is not possible without sending the text to the provider.
 */
@Composable
internal fun AiTranslateAction(
    accountId: String,
    messageKey: String,
    subject: String?,
    textProvider: () -> String,
    modifier: Modifier = Modifier,
) {
    val viewModel: AiTranslateContract.ViewModel = koinViewModel<AiTranslateViewModel>(key = "translate-$messageKey")
    val (state, dispatch) = viewModel.observeWithoutEffect()
    AiTranslateContent(
        state = state.value,
        onTranslateClick = { dispatch(Event.OnTranslateClick(accountId, subject, textProvider)) },
        onEvent = { dispatch(it) },
        modifier = modifier,
    )
}

@Composable
internal fun AiTranslateContent(
    state: State,
    onTranslateClick: () -> Unit,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.isAvailable) return

    Column(
        modifier = modifier.padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.half),
    ) {
        if (state.phase == Phase.Idle) {
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_translate_action),
                onClick = onTranslateClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AiTranslateTestTags.TRANSLATE),
            )
        } else {
            AiTranslateCard(state = state, onTranslateClick = onTranslateClick, onEvent = onEvent)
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
private fun AiTranslateCard(
    state: State,
    onTranslateClick: () -> Unit,
    onEvent: (Event) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = Modifier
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
                text = stringResource(R.string.ai_internal_translate_title),
                color = AiOnCard,
                modifier = Modifier.weight(1f),
            )
            if (state.phase == Phase.Running) {
                CircularProgressIndicator(modifier = Modifier.size(BoltTheme.spacings.triple))
            }
        }
        if (state.translation.isNotEmpty()) {
            TextBodyMedium(
                text = state.translation,
                color = AiOnCard,
                modifier = Modifier.testTag(AiTranslateTestTags.TRANSLATION),
            )
        }
        if (state.phase == Phase.Empty) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_translate_empty), color = AiOnCard)
        }
        if (state.phase is Phase.Failed) {
            TextBodyMedium(
                text = aiErrorMessage(state.phase.error) + state.errorDetail?.let { " ($it)" }.orEmpty(),
                color = AiCardError,
                modifier = Modifier.testTag(AiTranslateTestTags.ERROR),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_summary_retry),
                onClick = onTranslateClick,
            )
        }
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_translate_original),
            onClick = { onEvent(Event.OnCloseClick) },
            modifier = Modifier.testTag(AiTranslateTestTags.ORIGINAL),
        )
    }
}

internal object AiTranslateTestTags {
    const val TRANSLATE = "AiTranslateTranslate"
    const val TRANSLATION = "AiTranslateTranslation"
    const val ERROR = "AiTranslateError"
    const val ORIGINAL = "AiTranslateOriginal"
}
