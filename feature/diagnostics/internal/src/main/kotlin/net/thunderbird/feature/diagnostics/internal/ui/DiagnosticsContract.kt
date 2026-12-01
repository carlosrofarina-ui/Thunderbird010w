package net.thunderbird.feature.diagnostics.internal.ui

import java.io.File
import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsEntry

internal interface DiagnosticsContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val entries: List<DiagnosticsEntry> = emptyList(),
        val isLoading: Boolean = true,
    )

    sealed interface Event {
        data object OnShareClick : Event
        data object OnClearClick : Event
        data object OnBackClick : Event
    }

    sealed interface Effect {
        data object NavigateBack : Effect
        data class ShareReport(val file: File) : Effect
    }
}
