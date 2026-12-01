package net.thunderbird.feature.mail.message.subscription.internal

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import java.text.DateFormat
import java.util.Date
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.molecule.input.CheckboxInput
import net.thunderbird.components.ui.bolt.molecule.input.SwitchInput
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.mail.message.subscription.CancelledSubscription
import net.thunderbird.feature.mail.message.subscription.SubscriptionKey
import net.thunderbird.feature.mail.message.subscription.SubscriptionSender
import net.thunderbird.feature.mail.message.subscription.UnsubscribeMethod
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun SubscriptionsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SubscriptionsContract.ViewModel = koinViewModel<SubscriptionsViewModel>(),
) {
    val context = LocalContext.current
    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            is SubscriptionsContract.Effect.OpenLink -> {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(effect.url)))
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(R.string.subscription_internal_title),
                onBackClick = onBack,
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        SubscriptionsContent(
            state = state.value,
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun SubscriptionsContent(
    state: SubscriptionsContract.State,
    onEvent: (SubscriptionsContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(BoltTheme.spacings.double),
    ) {
        TextBodyMedium(text = stringResource(R.string.subscription_internal_intro))
        SenderSection(state = state, onEvent = onEvent)

        state.message?.let { message ->
            TextBodyMedium(text = messageText(message))
        }

        if (state.history.isNotEmpty()) {
            HistoryCard(history = state.history.toImmutableList(), onEvent = onEvent)
        }

        if (state.showConfirmation) {
            ConfirmationDialog(
                count = state.selectedKeys.size,
                moveToTrash = state.moveToTrash,
                onConfirm = { onEvent(SubscriptionsContract.Event.OnConfirmCancel) },
                onDismiss = { onEvent(SubscriptionsContract.Event.OnDismissConfirmation) },
            )
        }
    }
}

@Composable
private fun SenderSection(
    state: SubscriptionsContract.State,
    onEvent: (SubscriptionsContract.Event) -> Unit,
) {
    when {
        state.error == SubscriptionsContract.Error.LoadFailed -> {
            TextBodyMedium(text = stringResource(R.string.subscription_internal_load_failed))
        }

        state.isLoading -> TextBodyMedium(text = stringResource(R.string.subscription_internal_loading))

        state.senders.isEmpty() -> {
            TextBodyMedium(
                text = stringResource(R.string.subscription_internal_empty),
                modifier = Modifier.testTag(SubscriptionsTestTags.EMPTY),
            )
        }

        else -> {
            SelectionActions(state = state, onEvent = onEvent)
            state.senders.forEach { sender ->
                SenderCard(
                    sender = sender,
                    selected = SubscriptionKey.of(sender.accountId, sender.address) in state.selectedKeys,
                    onEvent = onEvent,
                )
            }
            MoveToTrashAndCancel(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun MoveToTrashAndCancel(
    state: SubscriptionsContract.State,
    onEvent: (SubscriptionsContract.Event) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        SwitchInput(
            text = stringResource(R.string.subscription_internal_move_to_trash),
            checked = state.moveToTrash,
            onCheckedChange = { onEvent(SubscriptionsContract.Event.OnMoveToTrashChange(it)) },
            modifier = Modifier.testTag(SubscriptionsTestTags.MOVE_TO_TRASH),
        )
        ButtonFilled(
            text = stringResource(R.string.subscription_internal_cancel_selected),
            onClick = { onEvent(SubscriptionsContract.Event.OnCancelClick) },
            enabled = state.selectedKeys.isNotEmpty() && !state.isWorking,
            modifier = Modifier.testTag(SubscriptionsTestTags.CANCEL),
        )
        if (state.isWorking) {
            TextBodyMedium(text = stringResource(R.string.subscription_internal_working))
        }
    }
}

@Composable
private fun SelectionActions(
    state: SubscriptionsContract.State,
    onEvent: (SubscriptionsContract.Event) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        ButtonOutlined(
            text = stringResource(R.string.subscription_internal_select_all),
            onClick = { onEvent(SubscriptionsContract.Event.OnSelectAll) },
            modifier = Modifier.testTag(SubscriptionsTestTags.SELECT_ALL),
        )
        if (state.selectedKeys.isNotEmpty()) {
            ButtonOutlined(
                text = stringResource(R.string.subscription_internal_clear_selection),
                onClick = { onEvent(SubscriptionsContract.Event.OnClearSelection) },
            )
        }
    }
}

@Composable
private fun SenderCard(
    sender: SubscriptionSender,
    selected: Boolean,
    onEvent: (SubscriptionsContract.Event) -> Unit,
) {
    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            CheckboxInput(
                text = sender.name ?: sender.address,
                checked = selected,
                onCheckedChange = {
                    onEvent(
                        SubscriptionsContract.Event.OnToggleSender(
                            SubscriptionKey.of(sender.accountId, sender.address),
                        ),
                    )
                },
                modifier = Modifier.testTag(SubscriptionsTestTags.SENDER_PREFIX + sender.address),
            )
            if (sender.name != null) {
                TextBodySmall(text = sender.address)
            }
            TextBodyMedium(
                text = stringResource(R.string.subscription_internal_message_count, sender.messageCount),
            )
            TextBodySmall(text = methodText(sender.method))
        }
    }
}

@Composable
private fun HistoryCard(
    history: ImmutableList<CancelledSubscription>,
    onEvent: (SubscriptionsContract.Event) -> Unit,
) {
    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            TextTitleMedium(text = stringResource(R.string.subscription_internal_history_title))
            history.forEach { entry ->
                TextBodySmall(text = historyText(entry))
            }
            ButtonOutlined(
                text = stringResource(R.string.subscription_internal_history_clear),
                onClick = { onEvent(SubscriptionsContract.Event.OnClearHistory) },
                modifier = Modifier.testTag(SubscriptionsTestTags.CLEAR_HISTORY),
            )
        }
    }
}

@Composable
private fun ConfirmationDialog(
    count: Int,
    moveToTrash: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val confirmationText = stringResource(R.string.subscription_internal_confirm_text, count)
    val moveToTrashText = stringResource(R.string.subscription_internal_confirm_move_to_trash)
    AlertDialog(
        title = stringResource(R.string.subscription_internal_confirm_title),
        text = if (moveToTrash) "$confirmationText\n\n$moveToTrashText" else confirmationText,
        confirmText = stringResource(R.string.subscription_internal_confirm),
        onConfirmClick = onConfirm,
        dismissText = stringResource(R.string.subscription_internal_dismiss),
        onDismissClick = onDismiss,
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(SubscriptionsTestTags.CONFIRMATION),
    )
}

@Composable
private fun methodText(method: UnsubscribeMethod): String = when (method) {
    is UnsubscribeMethod.OneClick -> stringResource(R.string.subscription_internal_method_one_click)
    is UnsubscribeMethod.Mailto -> stringResource(R.string.subscription_internal_method_mail)
    is UnsubscribeMethod.Link -> stringResource(R.string.subscription_internal_method_link)
}

@Composable
private fun messageText(message: SubscriptionsContract.Message): String = when (message) {
    is SubscriptionsContract.Message.Done -> stringResource(R.string.subscription_internal_done, message.count)

    is SubscriptionsContract.Message.Partial -> stringResource(
        R.string.subscription_internal_partial,
        message.done,
        message.failed,
    )

    SubscriptionsContract.Message.Failed -> stringResource(R.string.subscription_internal_failed)
}

@Composable
private fun historyText(entry: CancelledSubscription): String {
    val date = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(entry.cancelledAtMillis))
    return stringResource(R.string.subscription_internal_history_entry, entry.address, date)
}
