package net.thunderbird.feature.ai.internal.rule

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import net.thunderbird.feature.mail.message.rule.EvaluatedRuleMessage
import net.thunderbird.feature.mail.message.rule.MailRule
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleActionExecutor
import net.thunderbird.feature.mail.message.rule.RuleExecution
import net.thunderbird.feature.mail.message.rule.RuleHistoryEntry
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore
import net.thunderbird.feature.mail.message.rule.RuleMailbox
import net.thunderbird.feature.mail.message.rule.RuleMessage
import net.thunderbird.feature.mail.message.rule.RuleScanStore
import net.thunderbird.feature.mail.message.rule.RuleUndoResult

internal class FakeAiRuleInterpreter(
    var result: RuleInterpretation = RuleInterpretation.NotUnderstood,
) : AiRuleInterpreter {
    val calls = mutableListOf<String>()

    override suspend fun interpret(text: String): RuleInterpretation {
        calls += text
        return result
    }
}

internal class TestMailRuleStore(initial: List<MailRule> = emptyList()) : MailRuleStore {
    private val state = MutableStateFlow(initial)
    val saved = mutableListOf<MailRule>()

    override val rules: Flow<List<MailRule>> = state

    override suspend fun getAll(): List<MailRule> = state.value

    override suspend fun save(rule: MailRule) {
        saved += rule
        val current = state.value
        state.value = if (current.any { it.id == rule.id }) {
            current.map { if (it.id == rule.id) rule else it }
        } else {
            current + rule
        }
    }

    override suspend fun setEnabled(id: String, enabled: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(isEnabled = enabled) else it }
    }

    override suspend fun delete(id: String) {
        state.value = state.value.filterNot { it.id == id }
    }
}

internal class TestRuleHistoryStore(initial: List<RuleHistoryEntry> = emptyList()) : RuleHistoryStore {
    private val entries = initial.toMutableList()

    override suspend fun getAll(): List<RuleHistoryEntry> = entries.sortedByDescending { it.appliedAtMillis }

    override suspend fun add(entry: RuleHistoryEntry) {
        entries += entry
    }

    override suspend fun markUndone(id: String, atMillis: Long) {
        val index = entries.indexOfFirst { it.id == id }
        if (index >= 0) entries[index] = entries[index].copy(undoneAtMillis = atMillis)
    }
}

internal class TestRuleMailbox(private var messages: List<RuleMessage> = emptyList()) : RuleMailbox {
    override fun accountUuids(): List<String> = listOf(ACCOUNT)

    override suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<RuleMessage> =
        messages.filter { it.dateMillis >= sinceMillis }.take(limit)

    override suspend fun newestInbox(accountUuid: String, limit: Int): List<RuleMessage> =
        messages.sortedByDescending { it.dateMillis }.take(limit)

    fun setMessages(value: List<RuleMessage>) {
        messages = value
    }

    companion object {
        const val ACCOUNT = "acc"
    }
}

internal class TestRuleScanStore : RuleScanStore {
    private val cursors = mutableMapOf<String, Long>()
    private val evaluated = mutableListOf<EvaluatedRuleMessage>()

    override suspend fun getCursor(accountUuid: String): Long? = cursors[accountUuid]

    override suspend fun setCursor(accountUuid: String, cursorMillis: Long) {
        cursors[accountUuid] = cursorMillis
    }

    override suspend fun getEvaluated(): List<EvaluatedRuleMessage> = evaluated.toList()

    override suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long) {
        messageIds.forEach { evaluated += EvaluatedRuleMessage(accountUuid, it, atMillis) }
    }
}

internal class TestRuleActionExecutor(
    private val undoResult: RuleUndoResult = RuleUndoResult.Undone,
) : RuleActionExecutor {
    override suspend fun execute(message: RuleMessage, action: RuleAction): RuleExecution =
        RuleExecution.Applied(targetFolderId = 2L)

    override suspend fun undo(entry: RuleHistoryEntry): RuleUndoResult = undoResult
}

fun testRule(
    id: String = "rule",
    title: String = "Boletos",
    isEnabled: Boolean = true,
): MailRule = MailRule(
    id = id,
    title = title,
    description = "o que for boleto vai para Financeiro",
    conditions = net.thunderbird.feature.mail.message.rule.RuleConditions(subjectWords = listOf("boleto")),
    action = RuleAction.MoveToFolder("Financeiro"),
    isEnabled = isEnabled,
    createdAtMillis = 1L,
)

fun testMessage(
    messageId: String = "message",
    subject: String = "Seu boleto",
    dateMillis: Long = 1_000L,
): RuleMessage = RuleMessage(
    accountUuid = TestRuleMailbox.ACCOUNT,
    messageId = messageId,
    folderId = 1L,
    senderName = "Fornecedor",
    senderEmail = "billing@fornecedor.com",
    subject = subject,
    snippet = "Segue o boleto",
    dateMillis = dateMillis,
)

fun testHistoryEntry(
    id: String = "entry",
    undoneAtMillis: Long? = null,
): RuleHistoryEntry = RuleHistoryEntry(
    id = id,
    ruleId = "rule",
    ruleTitle = "Boletos",
    accountUuid = TestRuleMailbox.ACCOUNT,
    messageId = "message",
    messageSubject = "Seu boleto",
    sender = "Fornecedor",
    action = RuleAction.MoveToFolder("Financeiro"),
    sourceFolderId = 1L,
    targetFolderId = 2L,
    appliedAtMillis = 1L,
    undoneAtMillis = undoneAtMillis,
)
