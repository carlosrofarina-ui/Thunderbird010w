package net.thunderbird.feature.ai.internal.briefing

import net.thunderbird.core.ui.contract.mvi.BaseViewModel

internal interface BriefingContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val content: BriefingContent = BriefingContent(),
        val isLoading: Boolean = true,
        val summary: String = "",
        val isSummaryLoading: Boolean = false,
        val summaryFailed: Boolean = false,
    )

    sealed interface Event {
        data object OnRetrySummary : Event
    }

    /** The screen opens messages itself; there are no one-off effects. */
    sealed interface Effect
}
