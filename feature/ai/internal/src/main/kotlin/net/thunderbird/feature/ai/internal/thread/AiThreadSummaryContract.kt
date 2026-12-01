package net.thunderbird.feature.ai.internal.thread

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiThreadMessage

internal interface AiThreadSummaryContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isAvailable: Boolean = false,
        val isConsentDialogVisible: Boolean = false,
        val phase: Phase = Phase.Idle,
        val summary: ParsedThreadSummary? = null,
        val isFromCache: Boolean = false,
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
            val threadKey: String,
            val messagesProvider: suspend () -> List<AiThreadMessage>,
        ) : Event

        data object OnConsentAccept : Event
        data object OnConsentDecline : Event
        data object OnCloseClick : Event
    }

    sealed interface Effect
}
