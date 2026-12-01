package net.thunderbird.feature.ai.internal.rule

import androidx.lifecycle.viewModelScope
import java.util.UUID
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.EditorPhase
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.EditorState
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Effect
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Event
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Message
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Screen
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.State
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Warning
import net.thunderbird.feature.mail.message.rule.MailRule
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions
import net.thunderbird.feature.mail.message.rule.RuleEngine
import net.thunderbird.feature.mail.message.rule.RuleHistoryEntry
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore
import net.thunderbird.feature.mail.message.rule.RuleScanPlan
import net.thunderbird.feature.mail.message.rule.RuleUndoResult

@Suppress("TooManyFunctions")
internal class AiRulesViewModel(
    private val interpreter: AiRuleInterpreter,
    private val ruleStore: MailRuleStore,
    private val historyStore: RuleHistoryStore,
    private val engine: RuleEngine,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : AiRulesContract.ViewModel(initialState = State()) {

    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState {
            it.copy(
                isLoading = false,
                editor = it.editor?.copy(phase = EditorPhase.Writing, warning = Warning.RequestFailed),
            )
        }
    }

    init {
        viewModelScope.launch(failureHandler) {
            val rules = ruleStore.getAll()
            updateState { it.copy(isLoading = false, rules = rules) }
        }
    }

    override fun event(event: Event) {
        when (event) {
            Event.OnNewRuleClick -> openNewRule()
            is Event.OnEditRule -> openRule(event.rule)
            is Event.OnDeleteRule -> delete(event.rule)
            is Event.OnRuleEnabledChange -> setEnabled(event.rule, event.enabled)
            is Event.OnRuleTextChange -> editText(event.text)
            Event.OnInterpretClick -> interpret()
            Event.OnSaveClick -> save()
            Event.OnEditorBackClick -> backToList()
            Event.OnTestClick -> test()
            Event.OnHistoryClick -> openHistory()
            is Event.OnUndoClick -> undo(event.entry)
            Event.OnBackClick -> back()
            Event.OnMessageShown -> updateState { it.copy(message = null) }
        }
    }

    private fun openNewRule() {
        updateState { it.copy(screen = Screen.Editor, editor = EditorState(), message = null) }
    }

    private fun openRule(rule: MailRule) {
        updateState {
            it.copy(
                screen = Screen.Editor,
                message = null,
                editor = EditorState(
                    id = rule.id,
                    text = rule.description,
                    phase = EditorPhase.Writing,
                    conditions = rule.conditions,
                    action = rule.action,
                ),
            )
        }
    }

    private fun editText(text: String) {
        updateState {
            it.copy(
                editor = it.editor?.copy(
                    text = text,
                    phase = EditorPhase.Writing,
                    conditions = null,
                    action = null,
                    warning = null,
                ),
                message = null,
            )
        }
    }

    private fun interpret() {
        val current = state.value
        val editor = current.editor ?: return
        if (!current.canInterpret) return
        val text = editor.text.trim()
        updateState {
            it.copy(
                editor = it.editor?.copy(phase = EditorPhase.Interpreting, warning = null),
                message = null,
            )
        }

        viewModelScope.launch(failureHandler) {
            when (val result = interpreter.interpret(text)) {
                is RuleInterpretation.Success -> updateState {
                    it.copy(
                        editor = it.editor?.copy(
                            phase = EditorPhase.Review,
                            conditions = result.conditions,
                            action = result.action,
                            warning = null,
                        ),
                    )
                }

                is RuleInterpretation.Failure -> updateState {
                    it.copy(editor = it.editor?.copy(phase = EditorPhase.Writing, warning = result.error.toWarning()))
                }

                RuleInterpretation.NotUnderstood -> updateState {
                    it.copy(editor = it.editor?.copy(phase = EditorPhase.Writing, warning = Warning.NotUnderstood))
                }
            }
        }
    }

    @Suppress("ReturnCount")
    private fun save() {
        val current = state.value
        val editor = current.editor ?: return
        if (!current.canSave) return
        val conditions = editor.conditions ?: return
        val action = editor.action ?: return
        val existing = editor.id?.let { id -> current.rules.firstOrNull { it.id == id } }
        val now = clock()
        val rule = MailRule(
            id = editor.id ?: idGenerator(),
            title = titleFor(editor.text),
            description = editor.text.trim(),
            conditions = conditions,
            action = action,
            isEnabled = existing?.isEnabled ?: true,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )

        viewModelScope.launch(failureHandler) {
            ruleStore.save(rule)
            val rules = ruleStore.getAll()
            updateState {
                it.copy(screen = Screen.List, editor = null, rules = rules, message = Message.Saved)
            }
        }
    }

    private fun delete(rule: MailRule) {
        viewModelScope.launch(failureHandler) {
            ruleStore.delete(rule.id)
            val rules = ruleStore.getAll()
            updateState { it.copy(rules = rules, message = Message.Deleted) }
        }
    }

    private fun setEnabled(rule: MailRule, enabled: Boolean) {
        viewModelScope.launch(failureHandler) {
            ruleStore.setEnabled(rule.id, enabled)
            val rules = ruleStore.getAll()
            updateState { it.copy(rules = rules) }
        }
    }

    private fun test() {
        viewModelScope.launch(failureHandler) {
            val preview = engine.preview(RuleScanPlan.PREVIEW_LIMIT)
            updateState { it.copy(screen = Screen.Preview, preview = preview, message = null) }
        }
    }

    private fun openHistory() {
        viewModelScope.launch(failureHandler) {
            val history = historyStore.getAll()
            updateState { it.copy(screen = Screen.History, history = history, message = null) }
        }
    }

    private fun undo(entry: RuleHistoryEntry) {
        viewModelScope.launch(failureHandler) {
            val result = engine.undo(entry)
            val history = historyStore.getAll()
            updateState {
                it.copy(
                    history = history,
                    message = if (result == RuleUndoResult.Undone) Message.Undone else Message.UndoFailed,
                )
            }
        }
    }

    private fun back() {
        if (state.value.screen == Screen.List) {
            emitEffect(Effect.NavigateBack)
        } else {
            backToList()
        }
    }

    private fun backToList() {
        updateState { it.copy(screen = Screen.List, editor = null, message = null) }
        viewModelScope.launch(failureHandler) {
            val rules = ruleStore.getAll()
            updateState { it.copy(rules = rules) }
        }
    }

    private fun titleFor(text: String): String {
        val compact = text.trim().replace(WHITESPACE, " ")
        return compact.take(TITLE_LIMIT).ifBlank { "Rule" }
    }

    private fun AiError.toWarning(): Warning = when (this) {
        AiError.NotConfigured -> Warning.NotConfigured
        AiError.MonthlyLimitReached -> Warning.MonthlyLimitReached
        else -> Warning.RequestFailed
    }

    private companion object {
        const val TITLE_LIMIT = 40
        val WHITESPACE = Regex("\\s+")
    }
}
