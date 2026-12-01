package net.thunderbird.feature.ai.internal.rule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import kotlinx.collections.immutable.toImmutableList
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.molecule.input.SwitchInput
import net.thunderbird.components.ui.bolt.molecule.input.TextInput
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.EditorPhase
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.EditorState
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Effect
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Event
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Message
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Screen
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.State
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Warning
import net.thunderbird.feature.mail.message.rule.MailRule
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun AiRulesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiRulesContract.ViewModel = koinViewModel<AiRulesViewModel>(),
) {
    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            Effect.NavigateBack -> onBack()
        }
    }
    val current = state.value

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(current.screen.titleResource),
                onBackClick = { dispatch(Event.OnBackClick) },
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        AiRulesContent(
            state = current,
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun AiRulesContent(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = BoltTheme.spacings.double),
    ) {
        messageText(state.message)?.let { text ->
            TextBodyMedium(
                text = text,
                modifier = Modifier
                    .padding(horizontal = BoltTheme.spacings.double)
                    .testTag(AiRulesTestTags.MESSAGE),
            )
        }
        when (state.screen) {
            Screen.List -> RulesList(state, onEvent)
            Screen.Editor -> RulesEditor(state, onEvent)
            Screen.Preview -> RulesPreview(state.preview.toImmutableList())
            Screen.History -> RulesHistory(state.history.toImmutableList(), onEvent)
        }
    }
}

@Composable
private fun RulesList(state: State, onEvent: (Event) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        SectionText(stringResource(R.string.ai_internal_rules_intro))
        SectionText(stringResource(R.string.ai_internal_rules_privacy))
        Row(
            horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        ) {
            ButtonFilled(
                text = stringResource(R.string.ai_internal_rules_new),
                onClick = { onEvent(Event.OnNewRuleClick) },
                modifier = Modifier.testTag(AiRulesTestTags.NEW),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_rules_test),
                onClick = { onEvent(Event.OnTestClick) },
                modifier = Modifier.testTag(AiRulesTestTags.TEST),
            )
        }
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_rules_history),
            onClick = { onEvent(Event.OnHistoryClick) },
            modifier = Modifier
                .padding(horizontal = BoltTheme.spacings.double)
                .testTag(AiRulesTestTags.HISTORY),
        )
        if (!state.isLoading && state.rules.isEmpty()) {
            SectionText(stringResource(R.string.ai_internal_rules_empty))
        }
        state.rules.forEach { rule -> RuleCard(rule, onEvent) }
    }
}

@Composable
private fun RuleCard(rule: MailRule, onEvent: (Event) -> Unit) {
    CardOutlined(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double)
            .testTag(AiRulesTestTags.rule(rule.id)),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            TextTitleMedium(text = rule.title)
            TextBodyMedium(text = rule.description)
            TextBodyMedium(text = ruleSummary(rule.conditions, rule.action))
            SwitchInput(
                text = stringResource(R.string.ai_internal_rules_enabled),
                checked = rule.isEnabled,
                onCheckedChange = { onEvent(Event.OnRuleEnabledChange(rule, it)) },
                modifier = Modifier.testTag(AiRulesTestTags.ruleSwitch(rule.id)),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_rules_edit),
                    onClick = { onEvent(Event.OnEditRule(rule)) },
                    modifier = Modifier.testTag(AiRulesTestTags.edit(rule.id)),
                )
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_rules_delete),
                    onClick = { onEvent(Event.OnDeleteRule(rule)) },
                    modifier = Modifier.testTag(AiRulesTestTags.delete(rule.id)),
                )
            }
        }
    }
}

@Composable
private fun RulesEditor(state: State, onEvent: (Event) -> Unit) {
    val editor = state.editor ?: return
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
    ) {
        TextInput(
            onTextChange = { onEvent(Event.OnRuleTextChange(it)) },
            text = editor.text,
            label = stringResource(R.string.ai_internal_rules_description_label),
            isSingleLine = false,
            modifier = Modifier.testTag(AiRulesTestTags.TEXT),
        )
        TextBodyMedium(text = stringResource(R.string.ai_internal_rules_example))
        Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
            ButtonFilled(
                text = stringResource(
                    if (editor.phase == EditorPhase.Interpreting) {
                        R.string.ai_internal_rules_interpreting
                    } else {
                        R.string.ai_internal_rules_interpret
                    },
                ),
                onClick = { onEvent(Event.OnInterpretClick) },
                enabled = state.canInterpret,
                modifier = Modifier.testTag(AiRulesTestTags.INTERPRET),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_rules_cancel),
                onClick = { onEvent(Event.OnEditorBackClick) },
            )
        }
        warningText(editor.warning)?.let { text ->
            TextBodyMedium(text = text, modifier = Modifier.testTag(AiRulesTestTags.WARNING))
        }
        if (editor.phase == EditorPhase.Review) {
            Interpretation(editor = editor, canSave = state.canSave, onEvent = onEvent)
        }
    }
}

@Composable
private fun Interpretation(editor: EditorState, canSave: Boolean, onEvent: (Event) -> Unit) {
    val conditions: RuleConditions = editor.conditions ?: return
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half)) {
        TextTitleMedium(text = stringResource(R.string.ai_internal_rules_interpreted_title))
        conditionLines(conditions).forEach { line -> TextBodyMedium(text = line) }
        TextBodyMedium(text = actionText(editor.action))
        ButtonFilled(
            text = stringResource(R.string.ai_internal_rules_save),
            onClick = { onEvent(Event.OnSaveClick) },
            enabled = canSave,
            modifier = Modifier.testTag(AiRulesTestTags.SAVE),
        )
    }
}

@Composable
internal fun SectionText(text: String) {
    TextBodyMedium(
        text = text,
        modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
    )
}

@Composable
private fun messageText(message: Message?): String? = when (message) {
    Message.Saved -> stringResource(R.string.ai_internal_rules_saved)
    Message.Deleted -> stringResource(R.string.ai_internal_rules_deleted)
    Message.Undone -> stringResource(R.string.ai_internal_rules_undone)
    Message.UndoFailed -> stringResource(R.string.ai_internal_rules_undo_failed)
    null -> null
}

@Composable
private fun warningText(warning: Warning?): String? = when (warning) {
    Warning.NotUnderstood -> stringResource(R.string.ai_internal_rules_warning_not_understood)
    Warning.NotConfigured -> stringResource(R.string.ai_internal_rules_warning_not_configured)
    Warning.MonthlyLimitReached -> stringResource(R.string.ai_internal_rules_warning_limit)
    Warning.RequestFailed -> stringResource(R.string.ai_internal_rules_warning_failed)
    null -> null
}

private val Screen.titleResource: Int
    get() = when (this) {
        Screen.List -> R.string.ai_internal_rules_title
        Screen.Editor -> R.string.ai_internal_rules_title
        Screen.Preview -> R.string.ai_internal_rules_preview_title
        Screen.History -> R.string.ai_internal_rules_history
    }

@PreviewLightDark
@Composable
private fun AiRulesContentPreview() {
    PreviewWithThemes {
        AiRulesContent(
            state = State(
                isLoading = false,
                rules = listOf(
                    MailRule(
                        id = "1",
                        title = "Boletos para Financeiro",
                        description = "o que for boleto vai para Financeiro",
                        conditions = RuleConditions(semanticCategory = "boleto"),
                        action = RuleAction.MoveToFolder("Financeiro"),
                        createdAtMillis = 1L,
                    ),
                ),
            ),
            onEvent = {},
        )
    }
}
