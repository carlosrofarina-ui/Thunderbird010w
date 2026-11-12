package net.thunderbird.feature.ai.internal.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.molecule.input.TextInput
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.organism.ModalBottomSheet
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.AiComposeAssistant
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.Effect
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.Event
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.Phase
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.QuickReply
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.State
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.Target
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import org.koin.compose.viewmodel.koinViewModel

private val MAX_DRAFT_HEIGHT = 320.dp

internal class DefaultAiComposeAssistant : AiComposeAssistant {
    @Composable
    override fun Content(
        accountId: String,
        originalMessage: String?,
        onInsert: (String) -> Unit,
        onDismiss: () -> Unit,
    ) {
        val viewModel: AiComposeContract.ViewModel = koinViewModel<AiComposeViewModel>()
        val (state, dispatch) = viewModel.observe { effect ->
            when (effect) {
                is Effect.Insert -> onInsert(effect.text)
                Effect.Dismiss -> onDismiss()
            }
        }

        ModalBottomSheet(onDismissRequest = { dispatch(Event.OnDismiss) }) {
            AiComposeContent(
                state = state.value,
                target = Target(accountId = accountId, originalMessage = originalMessage),
                onEvent = { dispatch(it) },
            )
        }
    }
}

@Composable
internal fun AiComposeContent(
    state: State,
    target: Target,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double)
            .padding(bottom = BoltTheme.spacings.triple),
    ) {
        TextTitleMedium(text = stringResource(R.string.ai_internal_compose_title))
        when {
            !state.isConfigured -> TextBodyMedium(text = stringResource(R.string.ai_internal_compose_not_configured))
            state.phase == Phase.Input -> AiComposeInput(state = state, target = target, onEvent = onEvent)
            else -> AiComposeDraft(state = state, onEvent = onEvent)
        }
    }

    if (state.isConsentDialogVisible) {
        AlertDialog(
            title = stringResource(R.string.ai_internal_consent_title),
            text = stringResource(R.string.ai_internal_compose_consent_text),
            confirmText = stringResource(R.string.ai_internal_consent_accept),
            onConfirmClick = { onEvent(Event.OnConsentAccept) },
            onDismissRequest = { onEvent(Event.OnConsentDecline) },
            dismissText = stringResource(R.string.ai_internal_consent_decline),
            onDismissClick = { onEvent(Event.OnConsentDecline) },
        )
    }
}

@Composable
private fun AiComposeInput(
    state: State,
    target: Target,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier.fillMaxWidth(),
    ) {
        TextInput(
            onTextChange = { onEvent(Event.OnInstructionChange(it)) },
            text = state.instruction,
            label = stringResource(R.string.ai_internal_compose_instruction),
            isSingleLine = false,
            contentPadding = PaddingValues(),
            modifier = Modifier.testTag(AiComposeTestTags.INSTRUCTION),
        )
        ButtonFilled(
            text = stringResource(R.string.ai_internal_compose_generate),
            onClick = { onEvent(Event.OnGenerateClick(target)) },
            enabled = state.instruction.isNotBlank(),
            modifier = Modifier.testTag(AiComposeTestTags.GENERATE),
        )
        if (target.originalMessage != null) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_compose_quick_replies))
            Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half)) {
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_compose_quick_positive),
                    onClick = { onEvent(Event.OnQuickReplyClick(QuickReply.Positive, target)) },
                )
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_compose_quick_negative),
                    onClick = { onEvent(Event.OnQuickReplyClick(QuickReply.Negative, target)) },
                )
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_compose_quick_delay),
                    onClick = { onEvent(Event.OnQuickReplyClick(QuickReply.Delay, target)) },
                )
            }
        }
    }
}

@Composable
private fun AiComposeDraft(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (state.draft.isNotEmpty()) {
            TextBodyMedium(
                text = state.draft,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = MAX_DRAFT_HEIGHT)
                    .verticalScroll(rememberScrollState())
                    .testTag(AiComposeTestTags.DRAFT),
            )
        }
        if (state.phase is Phase.Failed) {
            TextBodyMedium(
                text = aiErrorMessage(state.phase.error) + state.errorDetail?.let { " ($it)" }.orEmpty(),
                color = BoltTheme.colors.error,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_compose_edit_request),
                onClick = { onEvent(Event.OnEditRequestClick) },
            )
            ButtonFilled(
                text = stringResource(R.string.ai_internal_compose_insert),
                onClick = { onEvent(Event.OnInsertClick) },
                enabled = state.phase == Phase.Done,
                modifier = Modifier.testTag(AiComposeTestTags.INSERT),
            )
            if (state.phase == Phase.Running) {
                CircularProgressIndicator(modifier = Modifier.size(BoltTheme.spacings.triple))
            }
        }
    }
}

internal object AiComposeTestTags {
    const val INSTRUCTION = "AiComposeInstruction"
    const val GENERATE = "AiComposeGenerate"
    const val DRAFT = "AiComposeDraft"
    const val INSERT = "AiComposeInsert"
}
