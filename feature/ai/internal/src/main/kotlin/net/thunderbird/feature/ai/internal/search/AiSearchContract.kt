package net.thunderbird.feature.ai.internal.search

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.search.AiSearchFilters

internal interface AiSearchContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isLoading: Boolean = true,
        val question: String = "",
        val phase: Phase = Phase.Input,
        val filters: AiSearchFilters = AiSearchFilters(),
        val warning: Warning? = null,
        val isAiAvailable: Boolean = true,
    ) {
        val chips: ImmutableList<AiSearchChip>
            get() = filters.toChips().toImmutableList()

        val canSearch: Boolean
            get() = question.isNotBlank()
    }

    sealed interface Phase {
        data object Input : Phase
        data object Asking : Phase
        data object Review : Phase
        data object Fallback : Phase
    }

    enum class Warning {
        NotConfigured,
        MonthlyLimitReached,
        NotUnderstood,
        RequestFailed,
    }

    sealed interface Event {
        data class OnQuestionChange(val question: String) : Event
        data object OnAskClick : Event
        data class OnRemoveChip(val chip: AiSearchChip) : Event
        data object OnClearFilters : Event
        data class OnEditChip(val chip: AiSearchChip, val value: String) : Event
        data object OnSearchClick : Event
        data object OnDismiss : Event
    }

    sealed interface Effect {
        data class Search(val question: String, val filters: AiSearchFilters?) : Effect
        data object Dismiss : Effect
    }
}
