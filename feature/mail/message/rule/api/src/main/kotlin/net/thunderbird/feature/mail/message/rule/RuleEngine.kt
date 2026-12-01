package net.thunderbird.feature.mail.message.rule

/**
 * Applies the enabled rules to new Inbox messages and previews what they would do to the newest ones.
 *
 * The deterministic conditions are checked locally; the semantic category is the only part that calls [classifier].
 * At most one rule applies to a message, in the order the user created them.
 */
class RuleEngine(
    private val mailbox: RuleMailbox,
    private val ruleStore: MailRuleStore,
    private val scanStore: RuleScanStore,
    private val historyStore: RuleHistoryStore,
    private val executor: RuleActionExecutor,
    private val classifier: RuleSemanticClassifier? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    suspend fun applyNew(maxMessages: Int = RuleScanPlan.MAX_MESSAGES_PER_RUN): RuleScanSummary {
        val rules = activeRules()
        val accounts = mailbox.accountUuids()
        val budget = RuleScanPlan.budgetPerAccount(maxMessages, accounts.size)
        val now = clock()
        var scanned = 0
        var applied = 0
        for (accountUuid in accounts) {
            val accountResult = applyAccount(accountUuid, rules, budget, now)
            scanned += accountResult.scanned
            applied += accountResult.applied
        }
        return RuleScanSummary(scanned = scanned, applied = applied)
    }

    suspend fun preview(limit: Int = RuleScanPlan.PREVIEW_LIMIT): List<RulePreviewItem> {
        val rules = activeRules()
        val accounts = mailbox.accountUuids()
        val perAccount = maxOf(1, limit / maxOf(1, accounts.size))
        val messages = accounts
            .flatMap { mailbox.newestInbox(it, perAccount) }
            .sortedByDescending { it.dateMillis }
            .take(limit)
        return messages.map { message ->
            val rule = firstMatching(rules, message)
            RulePreviewItem(message = message, rule = rule, action = rule?.action)
        }
    }

    suspend fun undo(entry: RuleHistoryEntry): RuleUndoResult {
        if (entry.undoneAtMillis != null) return RuleUndoResult.NotFound
        val result = executor.undo(entry)
        if (result == RuleUndoResult.Undone) {
            historyStore.markUndone(entry.id, clock())
        }
        return result
    }

    private suspend fun applyAccount(
        accountUuid: String,
        rules: List<MailRule>,
        budget: Int,
        now: Long,
    ): RuleScanSummary {
        val known = scanStore.getEvaluated()
            .filter { it.accountUuid == accountUuid }
            .mapTo(mutableSetOf()) { it.messageId }
        val since = RuleScanPlan.sinceMillis(scanStore.getCursor(accountUuid), now)
        val fetched = mailbox.findInboxSince(accountUuid, since, budget + known.size)
        val unknown = fetched.filterNot { it.messageId in known }
        val taken = unknown.take(budget)
        var applied = 0
        for (message in taken) {
            val rule = firstMatching(rules, message) ?: continue
            val execution = executor.execute(message, rule.action)
            if (execution is RuleExecution.Applied) {
                historyStore.add(historyEntry(rule, message, execution, now))
                applied += 1
            }
        }
        if (taken.isNotEmpty()) {
            scanStore.markEvaluated(accountUuid, taken.map { it.messageId }, now)
        }
        val overBudget = unknown.size > budget
        val processed = if (overBudget && taken.isNotEmpty()) {
            fetched.take(fetched.indexOf(taken.last()) + 1)
        } else {
            fetched
        }
        val hitLimit = overBudget || fetched.size >= budget + known.size
        val cursor = RuleScanPlan.nextCursor(since, now, processed.lastOrNull()?.dateMillis, hitLimit)
        scanStore.setCursor(accountUuid, cursor)
        return RuleScanSummary(scanned = taken.size, applied = applied)
    }

    private suspend fun firstMatching(rules: List<MailRule>, message: RuleMessage): MailRule? {
        for (rule in rules) {
            if (rule.conditions.matches(message)) {
                val category = rule.conditions.semanticCategory
                if (category == null || matchesCategory(message, category)) return rule
            }
        }
        return null
    }

    private suspend fun matchesCategory(message: RuleMessage, category: String): Boolean {
        val match = classifier?.matches(
            accountUuid = message.accountUuid,
            category = category,
            senderName = message.senderName,
            senderEmail = message.senderEmail,
            subject = message.subject,
            snippet = message.snippet,
        )
        return match == true
    }

    private suspend fun activeRules(): List<MailRule> =
        ruleStore.getAll().filter { it.isEnabled && it.conditions.isUsable }

    private fun historyEntry(
        rule: MailRule,
        message: RuleMessage,
        execution: RuleExecution.Applied,
        now: Long,
    ): RuleHistoryEntry = RuleHistoryEntry(
        id = "${rule.id}:${message.messageId}:$now",
        ruleId = rule.id,
        ruleTitle = rule.title,
        accountUuid = message.accountUuid,
        messageId = message.messageId,
        messageSubject = message.subject,
        sender = message.senderName.ifBlank { message.senderEmail },
        action = rule.action,
        sourceFolderId = message.folderId,
        targetFolderId = execution.targetFolderId,
        rfcMessageId = execution.rfcMessageId,
        appliedAtMillis = now,
    )
}
