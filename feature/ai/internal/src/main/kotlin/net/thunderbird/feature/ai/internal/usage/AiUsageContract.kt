package net.thunderbird.feature.ai.internal.usage

import net.thunderbird.core.ui.contract.mvi.BaseViewModel

internal interface AiUsageContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isLoading: Boolean = true,
        val totalUsd: Double = 0.0,
        val limitUsd: Double = 0.0,
        val limitInput: String = "",
        val isLimitInvalid: Boolean = false,
        val byPurpose: List<AiUsagePurposeTotal> = emptyList(),
        val byDay: List<AiUsageDayTotal> = emptyList(),
    ) {
        val isWarning: Boolean
            get() = limitUsd > 0.0 && totalUsd >= limitUsd * WARNING_FRACTION

        val isLimitReached: Boolean
            get() = limitUsd > 0.0 && totalUsd >= limitUsd

        private companion object {
            const val WARNING_FRACTION = 0.8
        }
    }

    sealed interface Event {
        data object OnBackClick : Event
        data object OnClearClick : Event
        data class OnLimitChange(val input: String) : Event
        data object OnSaveLimitClick : Event
    }

    sealed interface Effect {
        data object NavigateBack : Effect
        data object Cleared : Effect
    }
}
