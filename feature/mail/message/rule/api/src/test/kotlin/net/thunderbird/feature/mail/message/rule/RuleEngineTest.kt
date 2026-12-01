package net.thunderbird.feature.mail.message.rule

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class RuleEngineTest {

    private val now = 10_000_000_000L

    @Test
    fun `should apply the first matching rule and record the history`() = runTest {
        val rule = rule(conditions = RuleConditions(subjectWords = listOf("boleto")))
        val scanStore = FakeRuleScanStore()
        val historyStore = FakeRuleHistoryStore()
        val executor = FakeRuleActionExecutor()

        val testSubject = createTestSubject(
            rules = listOf(rule),
            scanStore = scanStore,
            historyStore = historyStore,
            executor = executor,
        )

        val summary = testSubject.applyNew()

        assertThat(summary).isEqualTo(RuleScanSummary(scanned = 1, applied = 1))
        assertThat(executor.executed).hasSize(1)
        assertThat(historyStore.entries).hasSize(1)
        assertThat(historyStore.entries.single().targetFolderId)
            .isEqualTo(FakeRuleActionExecutor.TARGET_FOLDER_ID)
        assertThat(scanStore.evaluated.map { it.messageId }).containsExactly("message")
    }

    @Test
    fun `should not evaluate the same message twice`() = runTest {
        val scanStore = FakeRuleScanStore()
        val executor = FakeRuleActionExecutor()
        val testSubject = createTestSubject(
            rules = listOf(rule()),
            scanStore = scanStore,
            executor = executor,
        )

        testSubject.applyNew()
        val second = testSubject.applyNew()

        assertThat(second.applied).isEqualTo(0)
        assertThat(executor.executed).hasSize(1)
        assertThat(scanStore.evaluated).hasSize(1)
    }

    @Test
    fun `should apply a semantic rule only when the classifier confirms it`() = runTest {
        val sender = "beneficios@empresa.com"
        val semanticRule = rule(
            conditions = RuleConditions(senders = listOf(sender), semanticCategory = "newsletter"),
        )
        val message = message(senderEmail = sender, dateMillis = now - 1000)

        val denied = createTestSubject(
            rules = listOf(semanticRule),
            messages = listOf(message),
            classifier = FakeRuleSemanticClassifier(answer = false),
        )
        assertThat(denied.applyNew().applied).isEqualTo(0)

        val allowedClassifier = FakeRuleSemanticClassifier(answer = true)
        val allowed = createTestSubject(
            rules = listOf(semanticRule),
            messages = listOf(message),
            classifier = allowedClassifier,
        )
        assertThat(allowed.applyNew().applied).isEqualTo(1)
        assertThat(allowedClassifier.calls).containsExactly("newsletter")
    }

    @Test
    fun `should not apply a semantic rule when the classifier cannot answer`() = runTest {
        val semanticRule = rule(
            conditions = RuleConditions(senders = listOf("empresa.com"), semanticCategory = "newsletter"),
        )
        val executor = FakeRuleActionExecutor()
        val testSubject = createTestSubject(
            rules = listOf(semanticRule),
            executor = executor,
            classifier = FakeRuleSemanticClassifier(answer = null),
        )

        assertThat(testSubject.applyNew().applied).isEqualTo(0)
        assertThat(executor.executed).isEmpty()
    }

    @Test
    fun `should ignore a disabled rule`() = runTest {
        val executor = FakeRuleActionExecutor()
        val testSubject = createTestSubject(rules = listOf(rule(isEnabled = false)), executor = executor)

        assertThat(testSubject.applyNew().applied).isEqualTo(0)
        assertThat(executor.executed).isEmpty()
    }

    @Test
    fun `should preview without applying or recording anything`() = runTest {
        val scanStore = FakeRuleScanStore()
        val historyStore = FakeRuleHistoryStore()
        val executor = FakeRuleActionExecutor()
        val testSubject = createTestSubject(
            rules = listOf(rule(title = "Boletos")),
            scanStore = scanStore,
            historyStore = historyStore,
            executor = executor,
        )

        val preview = testSubject.preview(limit = 50)

        assertThat(preview).hasSize(1)
        assertThat(preview.single().rule).isNotNull()
        assertThat(preview.single().rule?.title).isEqualTo("Boletos")
        assertThat(executor.executed).isEmpty()
        assertThat(historyStore.entries).isEmpty()
        assertThat(scanStore.cursorWrites).isEqualTo(0)
    }

    @Test
    fun `should undo an applied entry and mark it`() = runTest {
        val historyStore = FakeRuleHistoryStore()
        val executor = FakeRuleActionExecutor()
        val testSubject = createTestSubject(historyStore = historyStore, executor = executor)
        val entry = entry()
        historyStore.add(entry)

        val result = testSubject.undo(entry)

        assertThat(result).isEqualTo(RuleUndoResult.Undone)
        assertThat(executor.undone).hasSize(1)
        assertThat(historyStore.entries.single().undoneAtMillis).isNotNull()
    }

    @Test
    fun `should not undo an entry twice`() = runTest {
        val executor = FakeRuleActionExecutor()
        val testSubject = createTestSubject(executor = executor)
        val entry = entry().copy(undoneAtMillis = now)

        assertThat(testSubject.undo(entry)).isEqualTo(RuleUndoResult.NotFound)
        assertThat(executor.undone).isEmpty()
    }

    @Test
    fun `should not report a rule when nothing matches`() = runTest {
        val testSubject = createTestSubject(
            rules = listOf(rule(conditions = RuleConditions(subjectWords = listOf("inexistente")))),
        )

        val preview = testSubject.preview(limit = 50)

        assertThat(preview.single().rule).isNull()
        assertThat(preview.single().action).isNull()
    }

    private fun createTestSubject(
        rules: List<MailRule> = emptyList(),
        messages: List<RuleMessage> = listOf(message(dateMillis = now - 1000)),
        scanStore: FakeRuleScanStore = FakeRuleScanStore(),
        historyStore: FakeRuleHistoryStore = FakeRuleHistoryStore(),
        executor: FakeRuleActionExecutor = FakeRuleActionExecutor(),
        classifier: FakeRuleSemanticClassifier? = null,
    ): RuleEngine = RuleEngine(
        mailbox = FakeRuleMailbox(messages = messages),
        ruleStore = FakeMailRuleStore(rules),
        scanStore = scanStore,
        historyStore = historyStore,
        executor = executor,
        classifier = classifier,
        clock = { now },
    )

    private fun entry(): RuleHistoryEntry = RuleHistoryEntry(
        id = "entry",
        ruleId = "rule",
        ruleTitle = "Boletos",
        accountUuid = FakeRuleMailbox.ACCOUNT,
        messageId = "message",
        messageSubject = "Seu boleto",
        sender = "Fornecedor",
        action = RuleAction.MoveToFolder("Financeiro"),
        sourceFolderId = 1L,
        targetFolderId = 2L,
        appliedAtMillis = now,
    )
}
