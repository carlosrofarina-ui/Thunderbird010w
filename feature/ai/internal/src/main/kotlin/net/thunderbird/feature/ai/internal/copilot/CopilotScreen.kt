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
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.activity.compose.BackHandler
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.copilot.CopilotNewsletterSender
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import net.thunderbird.components.ui.bolt.PreviewWithThemes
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
        TextInput(
            onTextChange = {},
            label = stringResource(R.string.ai_internal_copilot_ask),
            isEnabled = false,
            contentPadding = PaddingValues(),
            modifier = Modifier.testTag(CopilotTestTags.ASK),
        )
        TextBodyMedium(text = stringResource(R.string.ai_internal_copilot_coming_soon))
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

@PreviewLightDark
@Composable
private fun CopilotContentPreview() {
    PreviewWithThemes {
        CopilotContent(onShortcutClick = {})
    }
}
