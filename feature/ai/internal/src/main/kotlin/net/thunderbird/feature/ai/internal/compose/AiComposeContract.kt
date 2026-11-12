package net.thunderbird.feature.ai.internal.compose

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError

internal interface AiComposeContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isConfigured: Boolean = true,
        val instruction: String = "",
        val phase: Phase = Phase.Input,
        val draft: String = "",
        val isConsentDialogVisible: Boolean = false,
        val errorDetail: String? = null,
        val previousDrafts: List<String> = emptyList(),
        val isLanguagePickerVisible: Boolean = false,
    ) {
        val canRefine: Boolean
            get() = phase == Phase.Done || (phase is Phase.Failed && draft.isNotEmpty())
    }

    sealed interface Phase {
        data object Input : Phase
        data object Running : Phase
        data object Done : Phase
        data class Failed(val error: AiError) : Phase
    }

    enum class QuickReply {
        Positive,
        Negative,
        Delay,
    }

    enum class Refinement {
        Redo,
        Longer,
        Shorter,
        Formal,
        Casual,
    }

    enum class TranslationLanguage(val englishName: String) {
        Portuguese("Brazilian Portuguese"),
        English("English"),
        Spanish("Spanish"),
    }

    /**
     * What the draft is written for.
     */
    data class Target(
        val accountId: String,
        val originalMessage: String?,
    )

    sealed interface Event {
        data class OnInstructionChange(val instruction: String) : Event
        data class OnGenerateClick(val target: Target) : Event
        data class OnQuickReplyClick(val quickReply: QuickReply, val target: Target) : Event
        data object OnEditRequestClick : Event
        data class OnRefineClick(val refinement: Refinement) : Event
        data object OnTranslateClick : Event
        data class OnTranslateLanguageClick(val language: TranslationLanguage) : Event
        data object OnTranslateCancel : Event
        data object OnUndoClick : Event
        data object OnInsertClick : Event
        data object OnConsentAccept : Event
        data object OnConsentDecline : Event
        data object OnDismiss : Event
    }

    sealed interface Effect {
        data class Insert(val text: String) : Effect
        data object Dismiss : Effect
    }
}
