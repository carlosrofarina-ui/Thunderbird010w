package net.thunderbird.feature.ai.internal.attachment

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.attachment.BoletoInfo

internal interface AiAttachmentContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isAvailable: Boolean = false,
        val isConsentDialogVisible: Boolean = false,
        val phase: Phase = Phase.Idle,
        val summary: String = "",
        val boleto: BoletoInfo? = null,
        val warning: Warning? = null,
        val isTextTruncated: Boolean = false,
        val errorDetail: String? = null,
    )

    sealed interface Phase {
        data object Idle : Phase
        data object Extracting : Phase
        data object Running : Phase
        data object Done : Phase
        data class Failed(val error: AiError) : Phase
    }

    sealed interface Warning {
        data object NotConfigured : Warning
        data object MonthlyLimitReached : Warning
        data object NoText : Warning
        data object Failed : Warning
    }

    sealed interface Event {
        data class OnSummarizeClick(
            val accountId: String,
            val fileName: String,
            val mimeType: String?,
            val contentProvider: suspend () -> ByteArray?,
        ) : Event

        data object OnConsentAccept : Event
        data object OnConsentDecline : Event
        data object OnRetry : Event
        data object OnClose : Event
    }

    sealed interface Effect
}
