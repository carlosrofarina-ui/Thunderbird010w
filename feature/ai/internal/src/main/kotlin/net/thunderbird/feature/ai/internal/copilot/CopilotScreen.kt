@file:Suppress("TooManyFunctions")

package net.thunderbird.feature.ai.internal.copilot

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilledTonal
import net.thunderbird.components.ui.bolt.atom.button.ButtonIcon
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.button.ButtonSegmentedSingleChoice
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.icon.Icon
import net.thunderbird.components.ui.bolt.atom.icon.Icons
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleSmall
import net.thunderbird.components.ui.bolt.molecule.input.TextInput
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.core.ui.contract.mvi.observeWithoutEffect
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.copilot.CopilotNewsletterSender
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.copilot.CopilotDigestContract.ItemPhase
import net.thunderbird.feature.ai.internal.focus.FocusQuickButton
import net.thunderbird.feature.ai.internal.report.WeeklyReportContent
import net.thunderbird.feature.ai.internal.report.WeeklyReportContract
import net.thunderbird.feature.ai.internal.report.WeeklyReportViewModel
import net.thunderbird.feature.ai.internal.task.TaskListContract
import net.thunderbird.feature.ai.internal.task.TaskListViewModel
import net.thunderbird.feature.ai.internal.task.TasksContent
import net.thunderbird.feature.ai.internal.ui.AiCardError
import net.thunderbird.feature.ai.internal.ui.AiOnCard
import net.thunderbird.feature.ai.internal.ui.AiOnCardVariant
import net.thunderbird.feature.ai.internal.ui.AiSparkleIcon
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import net.thunderbird.feature.ai.internal.ui.aiSurface
import net.thunderbird.feature.ai.internal.voice.VoiceCommand
import net.thunderbird.feature.ai.internal.voice.VoiceInputButton
import net.thunderbird.feature.ai.internal.voice.VoiceSpeaker
import net.thunderbird.feature.ai.internal.voice.VoiceTestTags
import net.thunderbird.feature.ai.report.WeeklyReportAvailability
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val BubbleShape = RoundedCornerShape(24.dp)

@Suppress("LongMethod")
@Composable
internal fun CopilotScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CopilotContract.ViewModel = koinViewModel<CopilotViewModel>(),
    askViewModel: CopilotAskContract.ViewModel = koinViewModel<CopilotAskViewModel>(),
    mailbox: CopilotMailbox = koinInject(),
    availability: AiFeatureAvailability = koinInject(),
    weeklyReportAvailability: WeeklyReportAvailability = koinInject(),
    voiceSpeaker: VoiceSpeaker = koinInject(),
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
    val (askState, askDispatch) = askViewModel.observe { effect ->
        when (effect) {
            is CopilotAskContract.Effect.Speak -> voiceSpeaker.speak(effect.text)
            is CopilotAskContract.Effect.OpenComposer -> mailbox.compose(context, effect.text)
        }
    }
    val openShortcut = state.value.openShortcut

    BackHandler(enabled = openShortcut != null) { dispatch(CopilotContract.Event.OnBack) }

    DisposableEffect(Unit) { onDispose { voiceSpeaker.stop() } }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(openShortcut?.titleRes ?: R.string.ai_internal_copilot_title),
                onBackClick = { dispatch(CopilotContract.Event.OnBack) },
            )
        },
        bottomBar = {
            if (openShortcut == null) {
                CopilotAskBar(
                    state = askState.value,
                    showMicrophone = availability.isAvailable(AiFeature.Voice),
                    onEvent = { askDispatch(it) },
                )
            }
        },
        modifier = modifier,
    ) { innerPadding ->
        CopilotBody(
            openShortcut = openShortcut,
            state = state.value,
            askState = askState.value,
            showTasks = availability.isAvailable(AiFeature.Tasks),
            showWeekly = weeklyReportAvailability.isEnabled(),
            onOpenMessage = { mailbox.openMessage(context, it) },
            onShortcutClick = { dispatch(CopilotContract.Event.OnShortcutClick(it)) },
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
            extraContent = {
                if (availability.isAvailable(AiFeature.Focus)) FocusQuickButton()
            },
        )
    }

    CopilotAskDialogs(state = askState.value, onEvent = { askDispatch(it) })
}

@Composable
private fun CopilotAskDialogs(
    state: CopilotAskContract.State,
    onEvent: (CopilotAskContract.Event) -> Unit,
) {
    if (state.isConsentDialogVisible) {
        CopilotAskConsentDialog(onEvent = onEvent)
    }
    state.pendingCommand?.let { command ->
        VoiceCommandDialog(
            command = command,
            onConfirm = { onEvent(CopilotAskContract.Event.OnCommandConfirm) },
            onCancel = { onEvent(CopilotAskContract.Event.OnCommandCancel) },
        )
    }
}

@Composable
internal fun VoiceCommandDialog(
    command: VoiceCommand,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        title = stringResource(R.string.ai_internal_voice_confirm_title),
        text = voiceCommandDescription(command),
        confirmText = stringResource(R.string.ai_internal_voice_confirm_run),
        onConfirmClick = onConfirm,
        onDismissRequest = onCancel,
        dismissText = stringResource(R.string.ai_internal_voice_confirm_cancel),
        onDismissClick = onCancel,
        modifier = Modifier.testTag(VoiceTestTags.CONFIRM_DIALOG),
    )
}

@Composable
private fun voiceCommandDescription(command: VoiceCommand): String = when (command) {
    is VoiceCommand.Reply -> stringResource(R.string.ai_internal_voice_confirm_reply, command.text)
    is VoiceCommand.CreateTask -> stringResource(R.string.ai_internal_voice_confirm_task, command.description)
    VoiceCommand.ReadImportant -> stringResource(R.string.ai_internal_voice_confirm_read)
    VoiceCommand.TodayAgenda -> stringResource(R.string.ai_internal_voice_confirm_today)
    is VoiceCommand.Question -> command.text
}

@Composable
private fun CopilotAskConsentDialog(onEvent: (CopilotAskContract.Event) -> Unit) {
    AlertDialog(
        title = stringResource(R.string.ai_internal_consent_title),
        text = stringResource(R.string.ai_internal_copilot_ask_consent_text),
        confirmText = stringResource(R.string.ai_internal_copilot_ask_consent_accept),
        onConfirmClick = { onEvent(CopilotAskContract.Event.OnConsentAccept) },
        onDismissRequest = { onEvent(CopilotAskContract.Event.OnConsentDecline) },
        dismissText = stringResource(R.string.ai_internal_consent_decline),
        onDismissClick = { onEvent(CopilotAskContract.Event.OnConsentDecline) },
    )
}

/** The hub: a greeting, the shortcuts as chips and the answer to the last question, in a chat-like layout. */
@Composable
internal fun CopilotContent(
    askState: CopilotAskContract.State,
    onShortcutClick: (CopilotShortcut) -> Unit,
    onOpenMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    showTasks: Boolean = true,
    extraContent: @Composable () -> Unit = {},
    showWeekly: Boolean = true,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(BoltTheme.spacings.double),
    ) {
        AssistantBubble {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            ) {
                AiSparkleIcon(modifier = Modifier.size(22.dp))
                TextTitleMedium(text = stringResource(R.string.ai_internal_copilot_greeting))
            }
        }

        CopilotShortcut.entries
            .filter { showTasks || it != CopilotShortcut.Tasks }
            .filter { showWeekly || it != CopilotShortcut.Weekly }
            .forEach { shortcut ->
                CopilotShortcutChip(shortcut = shortcut, onClick = { onShortcutClick(shortcut) })
            }

        extraContent()

        if (askState.question.isNotBlank() && (askState.isAnswering || askState.answer.isNotEmpty())) {
            UserBubble(text = askState.question)
        }
        if (askState.isAnswering && askState.answer.isEmpty()) {
            AssistantBubble { CircularProgressIndicator(modifier = Modifier.size(24.dp)) }
        }
        if (askState.answer.isNotEmpty()) {
            AssistantBubble { TextBodyMedium(text = askState.answer) }
        }
        askState.error?.let { error ->
            AssistantBubble { TextBodyMedium(text = aiErrorMessage(error), color = BoltTheme.colors.error) }
        }
        askState.references.forEach { message ->
            CopilotMessageCard(
                message = message,
                showReply = false,
                onEvent = { event ->
                    if (event is CopilotContract.Event.OnMessageClick) onOpenMessage(event.key)
                },
            )
        }
    }
}

@Composable
private fun CopilotBody(
    openShortcut: CopilotShortcut?,
    state: CopilotContract.State,
    askState: CopilotAskContract.State,
    showTasks: Boolean,
    showWeekly: Boolean,
    onOpenMessage: (String) -> Unit,
    onShortcutClick: (CopilotShortcut) -> Unit,
    onEvent: (CopilotContract.Event) -> Unit,
    modifier: Modifier = Modifier,
    extraContent: @Composable () -> Unit = {},
) {
    when (openShortcut) {
        null -> CopilotContent(
            askState = askState,
            onShortcutClick = onShortcutClick,
            onOpenMessage = onOpenMessage,
            showTasks = showTasks,
            extraContent = extraContent,
            showWeekly = showWeekly,
            modifier = modifier,
        )

        CopilotShortcut.ImportantMail -> CopilotDigest(onOpenMessage = onOpenMessage, modifier = modifier)

        CopilotShortcut.Tasks -> TasksPanel(onOpenMessage = onOpenMessage, modifier = modifier)

        CopilotShortcut.Weekly -> WeeklyReportPanel(modifier = modifier)

        else -> CopilotMessageList(state = state, onEvent = onEvent, modifier = modifier)
    }
}

@Composable
private fun WeeklyReportPanel(
    modifier: Modifier = Modifier,
    viewModel: WeeklyReportContract.ViewModel = koinViewModel<WeeklyReportViewModel>(),
) {
    val (state, dispatch) = viewModel.observe { }
    WeeklyReportContent(
        state = state.value,
        onSelectAccount = { dispatch(WeeklyReportContract.Event.OnSelectAccount(it)) },
        onGenerateInsight = { dispatch(WeeklyReportContract.Event.OnGenerateInsight) },
        onEvent = { dispatch(it) },
        modifier = modifier,
    )
}

@Composable
private fun TasksPanel(
    onOpenMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TaskListContract.ViewModel = koinViewModel<TaskListViewModel>(),
) {
    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            is TaskListContract.Effect.OpenEmail -> onOpenMessage(effect.messageId)
        }
    }
    TasksContent(
        state = state.value,
        onEvent = { dispatch(it) },
        modifier = modifier,
    )
}

@Composable
private fun AssistantBubble(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .clip(BubbleShape)
                .background(BoltTheme.colors.surfaceContainerHigh)
                .padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.oneHalf),
        ) {
            content()
        }
    }
}

@Composable
private fun UserBubble(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(horizontalArrangement = Arrangement.End, modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .clip(BubbleShape)
                .background(BoltTheme.colors.secondaryContainer)
                .padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.oneHalf),
        ) {
            TextBodyMedium(text = text, color = BoltTheme.colors.onSecondaryContainer)
        }
    }
}

@Composable
private fun CopilotShortcutChip(
    shortcut: CopilotShortcut,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.oneHalf),
        modifier = modifier
            .clip(BubbleShape)
            .background(BoltTheme.colors.surfaceContainer)
            .clickable(enabled = shortcut.isAvailable, role = Role.Button, onClick = onClick)
            .padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.oneHalf)
            .testTag(CopilotTestTags.shortcut(shortcut)),
    ) {
        Icon(imageVector = shortcut.icon, tint = BoltTheme.colors.primary, modifier = Modifier.size(22.dp))
        Column {
            TextLabelLarge(text = stringResource(shortcut.titleRes))
            TextBodySmall(
                text = if (shortcut.isAvailable) {
                    stringResource(shortcut.descriptionRes)
                } else {
                    stringResource(R.string.ai_internal_copilot_coming_soon)
                },
                color = BoltTheme.colors.onSurfaceVariant,
            )
        }
    }
}

/** The question field pinned to the bottom of the hub, like a chat. */
@Composable
private fun CopilotAskBar(
    state: CopilotAskContract.State,
    showMicrophone: Boolean,
    onEvent: (CopilotAskContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BoltTheme.colors.surface)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.default),
    ) {
        if (!state.isAvailable) {
            TextBodySmall(
                text = stringResource(R.string.ai_internal_compose_not_configured),
                color = BoltTheme.colors.onSurfaceVariant,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        ) {
            TextInput(
                onTextChange = { onEvent(CopilotAskContract.Event.OnQuestionChange(it)) },
                text = state.question,
                label = stringResource(R.string.ai_internal_copilot_ask),
                isEnabled = state.isAvailable,
                isSingleLine = false,
                contentPadding = PaddingValues(),
                modifier = Modifier
                    .weight(1f)
                    .testTag(CopilotTestTags.ASK),
            )
            if (showMicrophone) {
                VoiceInputButton(
                    enabled = !state.isExecutingCommand,
                    onText = { onEvent(CopilotAskContract.Event.OnTranscript(it)) },
                )
            }
            ButtonIcon(
                onClick = { onEvent(CopilotAskContract.Event.OnAskClick) },
                imageVector = Icons.Outlined.Send,
                enabled = state.isAvailable && state.question.isNotBlank() && !state.isAnswering,
                contentDescription = stringResource(R.string.ai_internal_copilot_ask_action),
            )
        }
    }
}

/** The newest unread messages, each with a short AI summary and a button that opens it. */
@Composable
private fun CopilotDigest(
    onOpenMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CopilotDigestContract.ViewModel = koinViewModel<CopilotDigestViewModel>(),
) {
    val (stateHolder, dispatch) = viewModel.observeWithoutEffect()
    val state = stateHolder.value
    LaunchedEffect(Unit) { dispatch(CopilotDigestContract.Event.OnStart) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        contentPadding = PaddingValues(BoltTheme.spacings.double),
        modifier = modifier.fillMaxWidth(),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half)) {
                TextBodyMedium(text = stringResource(R.string.ai_internal_copilot_digest_count_label))
                ButtonSegmentedSingleChoice(
                    onClick = { count -> dispatch(CopilotDigestContract.Event.OnCountChange(count)) },
                    options = CopilotDigestContract.COUNT_OPTIONS.toImmutableList(),
                    optionTitle = { it.toString() },
                    selectedOption = state.count,
                )
                if (!state.isAiAvailable) {
                    TextBodySmall(
                        text = stringResource(R.string.ai_internal_copilot_digest_not_configured),
                        color = BoltTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }

        when {
            state.isLoading -> item { CircularProgressIndicator() }

            state.items.isEmpty() -> item {
                AssistantBubble { TextBodyMedium(text = stringResource(R.string.ai_internal_copilot_digest_empty)) }
            }

            else -> items(state.items, key = { it.message.key }) { item ->
                CopilotDigestCard(item = item, onOpenMessage = onOpenMessage)
            }
        }
    }

    if (state.isConsentDialogVisible) {
        AlertDialog(
            title = stringResource(R.string.ai_internal_consent_title),
            text = stringResource(R.string.ai_internal_copilot_digest_consent_text),
            confirmText = stringResource(R.string.ai_internal_copilot_ask_consent_accept),
            onConfirmClick = { dispatch(CopilotDigestContract.Event.OnConsentAccept) },
            onDismissRequest = { dispatch(CopilotDigestContract.Event.OnConsentDecline) },
            dismissText = stringResource(R.string.ai_internal_consent_decline),
            onDismissClick = { dispatch(CopilotDigestContract.Event.OnConsentDecline) },
        )
    }
}

@Composable
private fun CopilotDigestCard(
    item: CopilotDigestContract.Item,
    onOpenMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val message = item.message
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = modifier
            .fillMaxWidth()
            .aiSurface()
            .clickable(role = Role.Button) { onOpenMessage(message.key) }
            .padding(BoltTheme.spacings.double),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextTitleMedium(
                text = message.sender,
                color = AiOnCard,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextBodySmall(
                text = DateUtils.getRelativeTimeSpanString(message.dateMillis).toString(),
                color = AiOnCardVariant,
            )
        }
        TextTitleSmall(text = message.subject, color = AiOnCard, maxLines = 2, overflow = TextOverflow.Ellipsis)

        CopilotDigestSummary(item = item)

        ButtonFilledTonal(
            text = stringResource(R.string.ai_internal_copilot_digest_open),
            onClick = { onOpenMessage(message.key) },
        )
    }
}

/** The AI summary of one unread message, or its state while it isn't ready. */
@Composable
private fun CopilotDigestSummary(
    item: CopilotDigestContract.Item,
    modifier: Modifier = Modifier,
) {
    val message = item.message
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
    ) {
        when (val phase = item.phase) {
            ItemPhase.Done, ItemPhase.Running -> {
                AiSparkleIcon(modifier = Modifier.size(18.dp))
                if (item.summary.isEmpty()) {
                    TextBodyMedium(
                        text = stringResource(R.string.ai_internal_copilot_digest_summarizing),
                        color = AiOnCardVariant,
                    )
                } else {
                    TextBodyMedium(text = item.summary.trim(), color = AiOnCard)
                }
            }

            ItemPhase.Waiting -> TextBodyMedium(
                text = stringResource(R.string.ai_internal_copilot_digest_waiting),
                color = AiOnCardVariant,
            )

            ItemPhase.NotSummarized -> if (message.preview.isNotBlank()) {
                TextBodyMedium(
                    text = message.preview,
                    color = AiOnCard,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            is ItemPhase.Failed -> TextBodyMedium(
                text = aiErrorMessage(phase.error),
                color = AiCardError,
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

internal val CopilotShortcut.titleRes: Int
    get() = when (this) {
        CopilotShortcut.ImportantMail -> R.string.ai_internal_copilot_important
        CopilotShortcut.PendingReplies -> R.string.ai_internal_copilot_pending
        CopilotShortcut.Unsubscribe -> R.string.ai_internal_copilot_unsubscribe
        CopilotShortcut.ReadReceipts -> R.string.ai_internal_copilot_read_receipts
        CopilotShortcut.Tasks -> R.string.ai_internal_tasks_title
        CopilotShortcut.Weekly -> R.string.ai_internal_weekly_title
    }

private val CopilotShortcut.descriptionRes: Int
    get() = when (this) {
        CopilotShortcut.ImportantMail -> R.string.ai_internal_copilot_important_description
        CopilotShortcut.PendingReplies -> R.string.ai_internal_copilot_pending_description
        CopilotShortcut.Unsubscribe -> R.string.ai_internal_copilot_unsubscribe_description
        CopilotShortcut.ReadReceipts -> R.string.ai_internal_copilot_read_receipts_description
        CopilotShortcut.Tasks -> R.string.ai_internal_tasks_description
        CopilotShortcut.Weekly -> R.string.ai_internal_weekly_shortcut_description
    }

private val CopilotShortcut.icon: ImageVector
    get() = when (this) {
        CopilotShortcut.ImportantMail -> Icons.Outlined.MarkEmailUnread
        CopilotShortcut.PendingReplies -> Icons.Outlined.Reply
        CopilotShortcut.Unsubscribe -> Icons.Outlined.Close
        CopilotShortcut.ReadReceipts -> Icons.Outlined.MarkEmailRead
        CopilotShortcut.Tasks -> Icons.Outlined.Check
        CopilotShortcut.Weekly -> Icons.Outlined.AllInbox
    }

internal object CopilotTestTags {
    const val ASK = "CopilotAsk"

    fun shortcut(shortcut: CopilotShortcut) = "CopilotShortcut${shortcut.name}"
}
