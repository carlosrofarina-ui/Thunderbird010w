package net.thunderbird.feature.mail.message.rule

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeMailRuleStore(initial: List<MailRule> = emptyList()) : MailRuleStore {
    private val state = MutableStateFlow(initial)

    override val rules: Flow<List<MailRule>> = state

    override suspend fun getAll(): List<MailRule> = state.value

    override suspend fun save(rule: MailRule) {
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

class FakeRuleMailbox(
    private val accounts: List<String> = listOf(ACCOUNT),
    private var messages: List<RuleMessage> = emptyList(),
) : RuleMailbox {
    var newestLimit: Int? = null
    var sinceLimit: Long? = null

    override fun accountUuids(): List<String> = accounts

    override suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<RuleMessage> {
        sinceLimit = sinceMillis
        return messages.filter { it.accountUuid == accountUuid && it.dateMillis >= sinceMillis }.take(limit)
    }

    override suspend fun newestInbox(accountUuid: String, limit: Int): List<RuleMessage> {
        newestLimit = limit
        return messages.filter { it.accountUuid == accountUuid }.sortedByDescending { it.dateMillis }.take(limit)
    }

    fun setMessages(value: List<RuleMessage>) {
        messages = value
    }

    companion object {
        const val ACCOUNT = "account"
    }
}

class FakeRuleScanStore : RuleScanStore {
    val cursors = mutableMapOf<String, Long>()
    val evaluated = mutableListOf<EvaluatedRuleMessage>()
    var cursorWrites = 0

    override suspend fun getCursor(accountUuid: String): Long? = cursors[accountUuid]

    override suspend fun setCursor(accountUuid: String, cursorMillis: Long) {
        cursorWrites += 1
        cursors[accountUuid] = cursorMillis
    }

    override suspend fun getEvaluated(): List<EvaluatedRuleMessage> = evaluated.toList()

    override suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long) {
        messageIds.forEach { messageId ->
            if (evaluated.none { it.accountUuid == accountUuid && it.messageId == messageId }) {
                evaluated += EvaluatedRuleMessage(accountUuid, messageId, atMillis)
            }
        }
    }
}

class FakeRuleHistoryStore : RuleHistoryStore {
    val entries = mutableListOf<RuleHistoryEntry>()

    override suspend fun getAll(): List<RuleHistoryEntry> = entries.sortedByDescending { it.appliedAtMillis }

    override suspend fun add(entry: RuleHistoryEntry) {
        entries += entry
    }

    override suspend fun markUndone(id: String, atMillis: Long) {
        val index = entries.indexOfFirst { it.id == id }
        if (index >= 0) entries[index] = entries[index].copy(undoneAtMillis = atMillis)
    }
}

class FakeRuleActionExecutor(
    private val execution: RuleExecution = RuleExecution.Applied(targetFolderId = TARGET_FOLDER_ID),
    private val undoResult: RuleUndoResult = RuleUndoResult.Undone,
) : RuleActionExecutor {
    val executed = mutableListOf<Pair<RuleMessage, RuleAction>>()
    val undone = mutableListOf<RuleHistoryEntry>()

    override suspend fun execute(message: RuleMessage, action: RuleAction): RuleExecution {
        executed += message to action
        return execution
    }

    override suspend fun undo(entry: RuleHistoryEntry): RuleUndoResult {
        undone += entry
        return undoResult
    }

    companion object {
        const val TARGET_FOLDER_ID = 42L
    }
}

class FakeRuleSemanticClassifier(private val answer: Boolean? = true) : RuleSemanticClassifier {
    val calls = mutableListOf<String>()

    override suspend fun matches(
        accountUuid: String,
        category: String,
        senderName: String,
        senderEmail: String,
        subject: String,
        snippet: String,
    ): Boolean? {
        calls += category
        return answer
    }
}

fun rule(
    id: String = "rule",
    title: String = "Rule",
    conditions: RuleConditions = RuleConditions(subjectWords = listOf("boleto")),
    action: RuleAction = RuleAction.MoveToFolder("Financeiro"),
    isEnabled: Boolean = true,
    createdAtMillis: Long = 1L,
): MailRule = MailRule(
    id = id,
    title = title,
    description = title,
    conditions = conditions,
    action = action,
    isEnabled = isEnabled,
    createdAtMillis = createdAtMillis,
)

fun message(
    messageId: String = "message",
    accountUuid: String = FakeRuleMailbox.ACCOUNT,
    folderId: Long = 1L,
    senderName: String = "Fornecedor",
    senderEmail: String = "billing@fornecedor.com",
    subject: String = "Seu boleto chegou",
    snippet: String = "Segue o boleto",
    dateMillis: Long = 1_000L,
    hasAttachments: Boolean = false,
): RuleMessage = RuleMessage(
    accountUuid = accountUuid,
    messageId = messageId,
    folderId = folderId,
    senderName = senderName,
    senderEmail = senderEmail,
    subject = subject,
    snippet = snippet,
    dateMillis = dateMillis,
    hasAttachments = hasAttachments,
)

fun fakeStore(vararg rules: MailRule): MailRuleStore =
    if (rules.isEmpty()) FakeMailRuleStore() else FakeMailRuleStore(rules.toList())
