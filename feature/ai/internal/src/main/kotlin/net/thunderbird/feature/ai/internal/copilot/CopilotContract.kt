package net.thunderbird.feature.ai.internal.copilot

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.copilot.CopilotNewsletterSender

internal interface CopilotContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val openShortcut: CopilotShortcut? = null,
        val isLoading: Boolean = false,
        val messages: List<CopilotMessage> = emptyList(),
        val senders: List<CopilotNewsletterSender> = emptyList(),
        val unsubscribeFailed: Boolean = false,
    )

    sealed interface Event {
        data class OnShortcutClick(val shortcut: CopilotShortcut) : Event
        data class OnMessageClick(val key: String) : Event
        data class OnReplyClick(val key: String) : Event
        data class OnUnsubscribeClick(val key: String) : Event
        data object OnUnsubscribeFailed : Event
        data object OnBack : Event
    }

    sealed interface Effect {
        data class OpenMessage(val key: String) : Effect
        data class Reply(val key: String) : Effect
        data class Unsubscribe(val key: String) : Effect
        data object Close : Effect
    }
}
