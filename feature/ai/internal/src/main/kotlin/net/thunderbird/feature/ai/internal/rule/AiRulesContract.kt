package net.thunderbird.feature.ai.internal.rule

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.mail.message.rule.MailRule
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions
import net.thunderbird.feature.mail.message.rule.RuleHistoryEntry
import net.thunderbird.feature.mail.message.rule.RulePreviewItem

internal interface AiRulesContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    enum class Screen {
        List,
        Editor,
        Preview,
        History,
    }

    enum class EditorPhase {
        Writing,
        Interpreting,
        Review,
    }

    enum class Warning {
        NotUnderstood,
        NotConfigured,
        MonthlyLimitReached,
        RequestFailed,
    }

    enum class Message {
        Saved,
        Deleted,
        Undone,
        UndoFailed,
    }

    data class EditorState(
        val id: String? = null,
        val text: String = "",
        val phase: EditorPhase = EditorPhase.Writing,
        val conditions: RuleConditions? = null,
        val action: RuleAction? = null,
        val warning: Warning? = null,
    )

    data class State(
        val isLoading: Boolean = true,
        val screen: Screen = Screen.List,
        val rules: List<MailRule> = emptyList(),
        val editor: EditorState? = null,
        val preview: List<RulePreviewItem> = emptyList(),
        val history: List<RuleHistoryEntry> = emptyList(),
        val message: Message? = null,
    ) {
        val canInterpret: Boolean
            get() = editor?.let { it.text.isNotBlank() && it.phase != EditorPhase.Interpreting } == true

        val canSave: Boolean
            get() = editor?.let {
                it.phase == EditorPhase.Review && it.conditions != null && it.action != null
            } == true
    }

    sealed interface Event {
        data object OnNewRuleClick : Event
        data class OnEditRule(val rule: MailRule) : Event
        data class OnDeleteRule(val rule: MailRule) : Event
        data class OnRuleEnabledChange(val rule: MailRule, val enabled: Boolean) : Event
        data class OnRuleTextChange(val text: String) : Event
        data object OnInterpretClick : Event
        data object OnSaveClick : Event
        data object OnEditorBackClick : Event
        data object OnTestClick : Event
        data object OnHistoryClick : Event
        data class OnUndoClick(val entry: RuleHistoryEntry) : Event
        data object OnBackClick : Event
        data object OnMessageShown : Event
    }

    sealed interface Effect {
        data object NavigateBack : Effect
    }
}
