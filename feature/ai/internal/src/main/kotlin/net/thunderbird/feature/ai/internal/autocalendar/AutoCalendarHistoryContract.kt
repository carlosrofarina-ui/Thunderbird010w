package net.thunderbird.feature.ai.internal.autocalendar

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry

internal interface AutoCalendarHistoryContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    enum class Message {
        Added,
        NoCalendar,
        PermissionDenied,
        Failed,
    }

    data class State(
        val isLoading: Boolean = true,
        val entries: List<AutoCalendarEntry> = emptyList(),
        val message: Message? = null,
    )

    sealed interface Event {
        data class OnAddClick(val entry: AutoCalendarEntry) : Event
        data class OnIgnoreClick(val entry: AutoCalendarEntry) : Event
        data class OnUndoClick(val entry: AutoCalendarEntry) : Event
        data object OnMessageShown : Event
        data object OnBackClick : Event
    }

    sealed interface Effect {
        data object NavigateBack : Effect
    }
}
