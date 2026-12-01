package net.thunderbird.feature.ai.internal.task

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.mail.message.autocalendar.EmailTask

internal interface TaskListContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val tasks: List<EmailTask> = emptyList(),
        val isLoading: Boolean = true,
    )

    sealed interface Event {
        data class OnDoneClick(val id: String) : Event
        data class OnReopenClick(val id: String) : Event
        data class OnDeleteClick(val id: String) : Event
        data class OnOpenEmailClick(val messageId: String) : Event
    }

    sealed interface Effect {
        data class OpenEmail(val messageId: String) : Effect
    }
}
