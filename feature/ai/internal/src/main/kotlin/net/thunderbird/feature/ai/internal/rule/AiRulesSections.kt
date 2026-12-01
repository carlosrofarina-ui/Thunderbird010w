package net.thunderbird.feature.ai.internal.rule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import kotlinx.collections.immutable.ImmutableList
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Event
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions
import net.thunderbird.feature.mail.message.rule.RuleHistoryEntry
import net.thunderbird.feature.mail.message.rule.RuleMessage
import net.thunderbird.feature.mail.message.rule.RulePreviewItem

@Composable
internal fun RulesPreview(preview: ImmutableList<RulePreviewItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        if (preview.isEmpty()) {
            SectionText(stringResource(R.string.ai_internal_rules_preview_empty))
        }
        preview.forEach { item -> PreviewCard(item) }
    }
}

@Composable
private fun PreviewCard(item: RulePreviewItem) {
    val rule = item.rule
    CardOutlined(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            TextTitleMedium(text = item.message.title())
            TextBodyMedium(text = item.message.senderLine())
            TextBodyMedium(
                text = if (rule == null) {
                    stringResource(R.string.ai_internal_rules_preview_no_rule)
                } else {
                    stringResource(R.string.ai_internal_rules_rule_line, rule.title)
                },
            )
            if (item.action != null) {
                TextBodyMedium(text = actionText(item.action))
            }
        }
    }
}

@Composable
internal fun RulesHistory(history: ImmutableList<RuleHistoryEntry>, onEvent: (Event) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        if (history.isEmpty()) {
            SectionText(stringResource(R.string.ai_internal_rules_history_empty))
        }
        history.forEach { entry -> HistoryCard(entry, onEvent) }
    }
}

@Composable
private fun HistoryCard(entry: RuleHistoryEntry, onEvent: (Event) -> Unit) {
    CardOutlined(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double)
            .testTag(AiRulesTestTags.history(entry.id)),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            TextTitleMedium(text = actionText(entry.action))
            TextBodyMedium(text = entry.messageSubject.ifBlank { entry.sender })
            TextBodyMedium(text = stringResource(R.string.ai_internal_rules_rule_line, entry.ruleTitle))
            if (entry.undoneAtMillis == null) {
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_rules_history_undo),
                    onClick = { onEvent(Event.OnUndoClick(entry)) },
                    modifier = Modifier.testTag(AiRulesTestTags.undo(entry.id)),
                )
            } else {
                TextBodyMedium(text = stringResource(R.string.ai_internal_rules_history_done))
            }
        }
    }
}

@Composable
internal fun ruleSummary(conditions: RuleConditions, action: RuleAction): String =
    (conditionLines(conditions) + actionText(action)).joinToString(" · ")

@Composable
internal fun conditionLines(conditions: RuleConditions): List<String> {
    val lines = mutableListOf<String>()
    if (conditions.senders.isNotEmpty()) {
        lines += stringResource(R.string.ai_internal_rules_condition_senders, conditions.senders.joinToString(", "))
    }
    if (conditions.subjectWords.isNotEmpty()) {
        lines += stringResource(
            R.string.ai_internal_rules_condition_subject,
            conditions.subjectWords.joinToString(", "),
        )
    }
    when (conditions.hasAttachment) {
        true -> lines += stringResource(R.string.ai_internal_rules_condition_attachment)
        false -> lines += stringResource(R.string.ai_internal_rules_condition_no_attachment)
        null -> Unit
    }
    conditions.semanticCategory?.let { category ->
        lines += stringResource(R.string.ai_internal_rules_condition_semantic, category)
    }
    return lines
}

@Composable
internal fun actionText(action: RuleAction?): String = when (action) {
    is RuleAction.MoveToFolder -> stringResource(R.string.ai_internal_rules_action_move, action.folder)
    RuleAction.MarkAsRead -> stringResource(R.string.ai_internal_rules_action_read)
    RuleAction.Star -> stringResource(R.string.ai_internal_rules_action_star)
    RuleAction.Archive -> stringResource(R.string.ai_internal_rules_action_archive)
    null -> stringResource(R.string.ai_internal_rules_action_none)
}

private fun RuleMessage.title(): String = subject.ifBlank { senderName }.ifBlank { senderEmail }

private fun RuleMessage.senderLine(): String =
    listOf(senderName, senderEmail).filter { it.isNotBlank() }.joinToString(" · ")
