package net.thunderbird.feature.ai.internal.summary

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError

internal interface AiSummaryContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isAvailable: Boolean = false,
        val isConsentDialogVisible: Boolean = false,
        val phase: Phase = Phase.Idle,
        val summary: String = "",
        val errorDetail: String? = null,
    )

    sealed interface Phase {
        data object Idle : Phase
        data object Running : Phase
        data object Done : Phase
        data class Failed(val error: AiError) : Phase
    }

    sealed interface Event {
        data class OnSummarizeClick(
            val accountId: String,
            val subject: String?,
            val textProvider: () -> String,
        ) : Event

        data object OnConsentAccept : Event
        data object OnConsentDecline : Event
        data object OnCloseClick : Event
    }

    sealed interface Effect
}
