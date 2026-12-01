package net.thunderbird.feature.mail.message.subscription.internal

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore
import net.thunderbird.feature.mail.message.subscription.SubscriptionKey
import net.thunderbird.feature.mail.message.subscription.SubscriptionRepository
import net.thunderbird.feature.mail.message.subscription.SubscriptionSender
import net.thunderbird.feature.mail.message.subscription.UnsubscribeOutcome
import net.thunderbird.feature.mail.message.subscription.UnsubscribeSender

internal class SubscriptionsViewModel(
    private val repository: SubscriptionRepository,
    private val sender: UnsubscribeSender,
    private val historyStore: SubscriptionHistoryStore,
    private val now: () -> Long = System::currentTimeMillis,
) : SubscriptionsContract.ViewModel(initialState = SubscriptionsContract.State()) {

    init {
        load()
    }

    override fun event(event: SubscriptionsContract.Event) {
        when (event) {
            SubscriptionsContract.Event.OnLoad -> load()

            is SubscriptionsContract.Event.OnToggleSender -> updateState { state ->
                state.copy(
                    selectedKeys = if (event.key in state.selectedKeys) {
                        state.selectedKeys - event.key
                    } else {
                        state.selectedKeys + event.key
                    },
                )
            }

            SubscriptionsContract.Event.OnSelectAll -> updateState { state ->
                state.copy(selectedKeys = state.senders.map { SubscriptionKey.of(it.accountId, it.address) }.toSet())
            }

            SubscriptionsContract.Event.OnClearSelection -> updateState { it.copy(selectedKeys = emptySet()) }

            is SubscriptionsContract.Event.OnMoveToTrashChange -> updateState {
                it.copy(moveToTrash = event.moveToTrash)
            }

            SubscriptionsContract.Event.OnCancelClick -> updateState { state ->
                state.copy(showConfirmation = state.selectedKeys.isNotEmpty())
            }

            SubscriptionsContract.Event.OnConfirmCancel -> confirmCancellation()

            SubscriptionsContract.Event.OnDismissConfirmation -> updateState {
                it.copy(showConfirmation = false)
            }

            SubscriptionsContract.Event.OnClearHistory -> clearHistory()

            SubscriptionsContract.Event.OnMessageShown -> updateState {
                it.copy(message = null, error = null)
            }
        }
    }

    private fun load() {
        updateState { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val senders = runCatching { repository.findSenders() }.getOrNull()
            val history = historyStore.all()
            updateState { state ->
                if (senders == null) {
                    state.copy(isLoading = false, error = SubscriptionsContract.Error.LoadFailed)
                } else {
                    val availableKeys = senders.map { SubscriptionKey.of(it.accountId, it.address) }.toSet()
                    state.copy(
                        senders = senders,
                        selectedKeys = state.selectedKeys intersect availableKeys,
                        history = history,
                        isLoading = false,
                        error = null,
                    )
                }
            }
        }
    }

    private fun confirmCancellation() {
        val selected = state.value.selectedSenders
        if (selected.isEmpty()) {
            updateState { it.copy(showConfirmation = false) }
            return
        }

        updateState { it.copy(showConfirmation = false, isWorking = true, message = null) }
        viewModelScope.launch {
            var done = 0
            var failed = 0
            val succeeded = mutableListOf<SubscriptionSender>()
            val links = mutableListOf<String>()

            selected.forEach { subscriptionSender ->
                val outcome = runCatching {
                    sender.send(subscriptionSender.accountId, subscriptionSender.method)
                }.getOrNull()
                when (outcome) {
                    UnsubscribeOutcome.Done -> {
                        done++
                        succeeded += subscriptionSender
                        recordCancellation(subscriptionSender)
                    }

                    is UnsubscribeOutcome.OpenLink -> {
                        done++
                        succeeded += subscriptionSender
                        links += outcome.url
                        recordCancellation(subscriptionSender)
                    }

                    UnsubscribeOutcome.Failed, null -> failed++
                }
            }

            if (state.value.moveToTrash) {
                succeeded.forEach { subscriptionSender ->
                    runCatching {
                        repository.moveSenderMessagesToTrash(subscriptionSender.accountId, subscriptionSender.address)
                    }
                }
            }

            val senders = runCatching { repository.findSenders() }.getOrDefault(emptyList())
            val history = historyStore.all()
            updateState { state ->
                state.copy(
                    senders = senders,
                    selectedKeys = emptySet(),
                    history = history,
                    isWorking = false,
                    message = resultMessage(done = done, failed = failed),
                )
            }
            links.filter { it.isNotBlank() }.forEach { emitEffect(SubscriptionsContract.Effect.OpenLink(it)) }
        }
    }

    private fun recordCancellation(subscriptionSender: SubscriptionSender) {
        historyStore.record(
            accountId = subscriptionSender.accountId,
            address = subscriptionSender.address,
            cancelledAtMillis = now(),
        )
    }

    private fun clearHistory() {
        historyStore.clear()
        updateState { it.copy(history = historyStore.all()) }
    }

    private fun resultMessage(done: Int, failed: Int): SubscriptionsContract.Message? = when {
        done == 0 && failed > 0 -> SubscriptionsContract.Message.Failed
        failed > 0 -> SubscriptionsContract.Message.Partial(done = done, failed = failed)
        done > 0 -> SubscriptionsContract.Message.Done(done)
        else -> null
    }
}
