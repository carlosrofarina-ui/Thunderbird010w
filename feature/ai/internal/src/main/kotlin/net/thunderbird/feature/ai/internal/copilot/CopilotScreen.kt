package net.thunderbird.feature.ai.internal.copilot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.copilot.CopilotNewsletterSender
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleLarge
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.molecule.input.TextInput
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.internal.R

@Composable
internal fun CopilotScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CopilotContract.ViewModel = koinViewModel<CopilotViewModel>(),
    mailbox: CopilotMailbox = koinInject(),
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    lateinit var dispatchEvent: (CopilotContract.Event) -> Unit
    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            is CopilotContract.Effect.OpenMessage -> mailbox.openMessage(context, effect.key)
            is CopilotContract.Effect.Reply -> mailbox.reply(context, effect.key)
            is CopilotContract.Effect.Unsubscribe -> coroutineScope.launch {
                if (!mailbox.unsubscribe(context, effect.key)) {
                    dispatchEvent(CopilotContract.Event.OnUnsubscribeFailed)
                }
            }
            CopilotContract.Effect.Close -> onBack()
        }
    }
    dispatchEvent = dispatch
    val openShortcut = state.value.openShortcut

    BackHandler(enabled = openShortcut != null) { dispatch(CopilotContract.Event.OnBack) }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(openShortcut?.titleRes ?: R.string.ai_internal_copilot_title),
                onBackClick = { dispatch(CopilotContract.Event.OnBack) },
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        if (openShortcut == null) {
            CopilotContent(
                onShortcutClick = { dispatch(CopilotContract.Event.OnShortcutClick(it)) },
                modifier = Modifier.padding(innerPadding),
            )
        } else {
            CopilotMessageList(
                state = state.value,
                onEvent = { dispatch(it) },
                modifier = Modifier.padding(innerPadding),
            )
        }
    }
}

@Composable
private fun CopilotMessageList(
    state: CopilotContract.State,
    onEvent: (CopilotContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(BoltTheme.spacings.double),
    ) {
        if (state.openShortcut == CopilotShortcut.Unsubscribe) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_copilot_unsubscribe_hint))
        }
        if (state.openShortcut == CopilotShortcut.ReadReceipts) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_copilot_read_receipts_hint))
        }
        if (state.unsubscribeFailed) {
            TextBodyMedium(
                text = stringResource(R.string.ai_internal_copilot_unsubscribe_failed),
                color = BoltTheme.colors.error,
            )
        }
        when {
            state.isLoading -> CircularProgressIndicator()
            state.senders.isNotEmpty() -> state.senders.forEach { sender ->
                CopilotSenderCard(sender = sender, onEvent = onEvent)
            }
            state.messages.isEmpty() -> TextBodyMedium(text = stringResource(R.string.ai_internal_copilot_empty))
            else -> state.messages.forEach { message ->
                CopilotMessageCard(
                    message = message,
                    showReply = state.openShortcut == CopilotShortcut.PendingReplies,
                    onEvent = onEvent,
                )
            }
        }
    }
}

@Composable
private fun CopilotSenderCard(
    sender: CopilotNewsletterSender,
    onEvent: (CopilotContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    CardOutlined(modifier = modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = sender.sender, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextBodyMedium(
                text = stringResource(
                    R.string.ai_internal_copilot_sender_count,
                    sender.messageCount,
                    sender.accountName,
                ),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_copilot_unsubscribe_action),
                onClick = { onEvent(CopilotContract.Event.OnUnsubscribeClick(sender.key)) },
            )
        }
    }
}

@Composable
private fun CopilotMessageCard(
    message: CopilotMessage,
    showReply: Boolean,
    onEvent: (CopilotContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    CardOutlined(
        onClick = { onEvent(CopilotContract.Event.OnMessageClick(message.key)) },
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = message.sender, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextBodyMedium(text = message.subject, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (message.preview.isNotBlank()) {
                TextBodyMedium(text = message.preview, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (showReply) {
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_copilot_reply),
                    onClick = { onEvent(CopilotContract.Event.OnReplyClick(message.key)) },
                )
            }
        }
    }
}

@Composable
internal fun CopilotContent(
    onShortcutClick: (CopilotShortcut) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(BoltTheme.spacings.double),
    ) {
        TextTitleLarge(text = stringResource(R.string.ai_internal_copilot_greeting))
        CopilotShortcut.entries.forEach { shortcut ->
            CopilotShortcutCard(shortcut = shortcut, onClick = { onShortcutClick(shortcut) })
        }
        CopilotAskSection()
    }
}

@Composable
private fun CopilotAskSection(
    modifier: Modifier = Modifier,
    viewModel: CopilotAskContract.ViewModel = koinViewModel<CopilotAskViewModel>(),
    mailbox: CopilotMailbox = koinInject(),
) {
    val context = LocalContext.current
    val (stateHolder, dispatch) = viewModel.observe { }
    val state = stateHolder.value

    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier.fillMaxWidth(),
    ) {
        TextInput(
            onTextChange = { dispatch(CopilotAskContract.Event.OnQuestionChange(it)) },
            text = state.question,
            label = stringResource(R.string.ai_internal_copilot_ask),
            isEnabled = state.isAvailable,
            isSingleLine = false,
            contentPadding = PaddingValues(),
            modifier = Modifier.testTag(CopilotTestTags.ASK),
        )
        if (state.isAvailable) {
            ButtonFilled(
                text = stringResource(R.string.ai_internal_copilot_ask_action),
                onClick = { dispatch(CopilotAskContract.Event.OnAskClick) },
                enabled = state.question.isNotBlank() && !state.isAnswering,
            )
        } else {
            TextBodyMedium(text = stringResource(R.string.ai_internal_compose_not_configured))
        }
        if (state.isAnswering && state.answer.isEmpty()) {
            CircularProgressIndicator()
        }
        if (state.answer.isNotEmpty()) {
            TextBodyMedium(text = state.answer)
        }
        state.error?.let { error ->
            TextBodyMedium(text = aiErrorMessage(error), color = BoltTheme.colors.error)
        }
        state.references.forEach { message ->
            CopilotMessageCard(
                message = message,
                showReply = false,
                onEvent = { event ->
                    if (event is CopilotContract.Event.OnMessageClick) mailbox.openMessage(context, event.key)
                },
            )
        }
    }

    if (state.isConsentDialogVisible) {
        AlertDialog(
            title = stringResource(R.string.ai_internal_consent_title),
            text = stringResource(R.string.ai_internal_copilot_ask_consent_text),
            confirmText = stringResource(R.string.ai_internal_copilot_ask_consent_accept),
            onConfirmClick = { dispatch(CopilotAskContract.Event.OnConsentAccept) },
            onDismissRequest = { dispatch(CopilotAskContract.Event.OnConsentDecline) },
            dismissText = stringResource(R.string.ai_internal_consent_decline),
            onDismissClick = { dispatch(CopilotAskContract.Event.OnConsentDecline) },
        )
    }
}

@Composable
private fun CopilotShortcutCard(
    shortcut: CopilotShortcut,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardOutlined(
        onClick = if (shortcut.isAvailable) onClick else null,
        modifier = modifier
            .fillMaxWidth()
            .testTag(CopilotTestTags.shortcut(shortcut)),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = stringResource(shortcut.titleRes))
            TextBodyMedium(
                text = if (shortcut.isAvailable) {
                    stringResource(shortcut.descriptionRes)
                } else {
                    stringResource(R.string.ai_internal_copilot_coming_soon)
                },
            )
        }
    }
}

internal val CopilotShortcut.titleRes: Int
    get() = when (this) {
        CopilotShortcut.ImportantMail -> R.string.ai_internal_copilot_important
        CopilotShortcut.PendingReplies -> R.string.ai_internal_copilot_pending
        CopilotShortcut.Unsubscribe -> R.string.ai_internal_copilot_unsubscribe
        CopilotShortcut.ReadReceipts -> R.string.ai_internal_copilot_read_receipts
    }

private val CopilotShortcut.descriptionRes: Int
    get() = when (this) {
        CopilotShortcut.ImportantMail -> R.string.ai_internal_copilot_important_description
        CopilotShortcut.PendingReplies -> R.string.ai_internal_copilot_pending_description
        CopilotShortcut.Unsubscribe -> R.string.ai_internal_copilot_unsubscribe_description
        CopilotShortcut.ReadReceipts -> R.string.ai_internal_copilot_read_receipts_description
    }

internal object CopilotTestTags {
    const val ASK = "CopilotAsk"

    fun shortcut(shortcut: CopilotShortcut) = "CopilotShortcut${shortcut.name}"
}

