package net.thunderbird.feature.mail.message.subscription.internal

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.mail.message.subscription.CancelledSubscription
import net.thunderbird.feature.mail.message.subscription.SubscriptionKey
import net.thunderbird.feature.mail.message.subscription.SubscriptionSender

internal interface SubscriptionsContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val senders: List<SubscriptionSender> = emptyList(),
        val selectedKeys: Set<String> = emptySet(),
        val moveToTrash: Boolean = false,
        val isLoading: Boolean = true,
        val isWorking: Boolean = false,
        val history: List<CancelledSubscription> = emptyList(),
        val error: Error? = null,
        val message: Message? = null,
        val showConfirmation: Boolean = false,
    ) {
        val selectedSenders: List<SubscriptionSender>
            get() = senders.filter { SubscriptionKey.of(it.accountId, it.address) in selectedKeys }
    }

    sealed interface Event {
        data object OnLoad : Event

        data class OnToggleSender(val key: String) : Event

        data object OnSelectAll : Event

        data object OnClearSelection : Event

        data class OnMoveToTrashChange(val moveToTrash: Boolean) : Event

        data object OnCancelClick : Event

        data object OnConfirmCancel : Event

        data object OnDismissConfirmation : Event

        data object OnClearHistory : Event

        data object OnMessageShown : Event
    }

    sealed interface Effect {
        data class OpenLink(val url: String) : Effect
    }

    sealed interface Message {
        data class Done(val count: Int) : Message

        data class Partial(val done: Int, val failed: Int) : Message

        data object Failed : Message
    }

    sealed interface Error {
        data object LoadFailed : Error
    }
}
