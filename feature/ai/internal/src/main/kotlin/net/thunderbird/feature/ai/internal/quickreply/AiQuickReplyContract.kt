package net.thunderbird.feature.ai.internal.quickreply

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError

internal interface AiQuickReplyContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isAvailable: Boolean = false,
        val phase: Phase = Phase.Hidden,
        val suggestions: List<String> = emptyList(),
        val isConsentDialogVisible: Boolean = false,
        val errorDetail: String? = null,
    )

    sealed interface Phase {
        /** The feature is off, the message does not ask for an answer, or there is no text to read. */
        data object Hidden : Phase

        /** The message asks for an answer, but the account has not consented yet. Nothing was sent. */
        data object Offer : Phase

        data object Loading : Phase

        data object Ready : Phase

        /** The provider answered but no usable suggestion came back. */
        data object Empty : Phase

        data class Failed(val error: AiError) : Phase
    }

    sealed interface Event {
        data class OnOpen(
            val accountId: String,
            val messageKey: String,
            val subject: String?,
            val senderAddress: String?,
            val selfAddresses: List<String>,
            val textProvider: () -> String,
        ) : Event

        data object OnSuggestClick : Event
        data object OnRetryClick : Event
        data object OnConsentAccept : Event
        data object OnConsentDecline : Event
        data class OnSuggestionClick(val suggestion: String) : Event
    }

    sealed interface Effect {
        /** Opens the composer as a reply with the suggestion already in the body. It never sends. */
        data class OpenReply(val text: String) : Effect
    }
}
