package net.thunderbird.feature.ai.internal.rule

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.EditorPhase
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Effect
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Event
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Message
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Screen
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Warning
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions
import net.thunderbird.feature.mail.message.rule.RuleEngine
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore
import net.thunderbird.feature.mail.message.rule.RuleUndoResult

@OptIn(ExperimentalCoroutinesApi::class)
class AiRulesViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should load the saved rules`() = runTest {
        val testSubject = createTestSubject(rules = listOf(testRule(id = "a"), testRule(id = "b")))

        assertThat(testSubject.state.value.isLoading).isFalse()
        assertThat(testSubject.state.value.rules.map { it.id }).containsExactly("a", "b")
    }

    @Test
    fun `should interpret and save a new rule`() = runTest {
        val interpreter = FakeAiRuleInterpreter(success())
        val store = TestMailRuleStore()
        val testSubject = createTestSubject(interpreter = interpreter, ruleStore = store)

        testSubject.event(Event.OnNewRuleClick)
        testSubject.event(Event.OnRuleTextChange("boletos vão para Financeiro"))
        testSubject.event(Event.OnInterpretClick)

        assertThat(testSubject.state.value.editor?.phase).isEqualTo(EditorPhase.Review)
        assertThat(testSubject.state.value.editor?.action).isEqualTo(RuleAction.MoveToFolder("Financeiro"))

        testSubject.event(Event.OnSaveClick)

        assertThat(interpreter.calls).containsExactly("boletos vão para Financeiro")
        assertThat(store.saved).hasSize(1)
        assertThat(store.saved.single().description).isEqualTo("boletos vão para Financeiro")
        assertThat(store.saved.single().isEnabled).isTrue()
        assertThat(testSubject.state.value.screen).isEqualTo(Screen.List)
        assertThat(testSubject.state.value.message).isEqualTo(Message.Saved)
    }

    @Test
    fun `should keep the id and the created date when editing`() = runTest {
        val original = testRule(id = "r1").copy(createdAtMillis = 5L)
        val store = TestMailRuleStore(listOf(original))
        val testSubject = createTestSubject(
            interpreter = FakeAiRuleInterpreter(success()),
            ruleStore = store,
        )

        testSubject.event(Event.OnEditRule(original))
        testSubject.event(Event.OnRuleTextChange("boletos para Financeiro"))
        testSubject.event(Event.OnInterpretClick)
        testSubject.event(Event.OnSaveClick)

        val saved = store.saved.single()
        assertThat(saved.id).isEqualTo("r1")
        assertThat(saved.createdAtMillis).isEqualTo(5L)
    }

    @Test
    fun `should not interpret a blank rule`() = runTest {
        val interpreter = FakeAiRuleInterpreter(success())
        val testSubject = createTestSubject(interpreter = interpreter)

        testSubject.event(Event.OnNewRuleClick)
        testSubject.event(Event.OnInterpretClick)

        assertThat(interpreter.calls).isEmpty()
        assertThat(testSubject.state.value.editor?.phase).isEqualTo(EditorPhase.Writing)
    }

    @Test
    fun `should show a warning when the rule is not understood`() = runTest {
        val store = TestMailRuleStore()
        val testSubject = createTestSubject(
            interpreter = FakeAiRuleInterpreter(RuleInterpretation.NotUnderstood),
            ruleStore = store,
        )

        testSubject.event(Event.OnNewRuleClick)
        testSubject.event(Event.OnRuleTextChange("algo confuso"))
        testSubject.event(Event.OnInterpretClick)

        assertThat(testSubject.state.value.editor?.warning).isEqualTo(Warning.NotUnderstood)
        assertThat(testSubject.state.value.canSave).isFalse()
        assertThat(store.saved).isEmpty()
    }

    @Test
    fun `should map a provider failure to a warning`() = runTest {
        val testSubject = createTestSubject(
            interpreter = FakeAiRuleInterpreter(
                RuleInterpretation.Failure(net.thunderbird.feature.ai.AiError.MonthlyLimitReached),
            ),
        )

        testSubject.event(Event.OnNewRuleClick)
        testSubject.event(Event.OnRuleTextChange("regra"))
        testSubject.event(Event.OnInterpretClick)

        assertThat(testSubject.state.value.editor?.warning).isEqualTo(Warning.MonthlyLimitReached)
    }

    @Test
    fun `should delete and toggle a rule`() = runTest {
        val store = TestMailRuleStore(listOf(testRule(id = "a"), testRule(id = "b")))
        val testSubject = createTestSubject(ruleStore = store)

        testSubject.event(Event.OnRuleEnabledChange(testRule(id = "a"), false))
        assertThat(testSubject.state.value.rules.first { it.id == "a" }.isEnabled).isFalse()

        testSubject.event(Event.OnDeleteRule(testRule(id = "b")))
        assertThat(testSubject.state.value.rules.map { it.id }).containsExactly("a")
        assertThat(testSubject.state.value.message).isEqualTo(Message.Deleted)
    }

    @Test
    fun `should preview the last messages without applying`() = runTest {
        val ruleStore = TestMailRuleStore(listOf(testRule()))
        val mailbox = TestRuleMailbox(listOf(testMessage(dateMillis = 2_000L), testMessage(messageId = "m2")))
        val testSubject = createTestSubject(ruleStore = ruleStore, mailbox = mailbox)

        testSubject.event(Event.OnTestClick)

        assertThat(testSubject.state.value.screen).isEqualTo(Screen.Preview)
        assertThat(testSubject.state.value.preview).hasSize(2)
        assertThat(testSubject.state.value.preview.first().rule).isNotNull()
    }

    @Test
    fun `should open the history and undo an entry`() = runTest {
        val entry = testHistoryEntry(id = "h1")
        val historyStore = TestRuleHistoryStore(listOf(entry))
        val testSubject = createTestSubject(
            historyStore = historyStore,
            executor = TestRuleActionExecutor(undoResult = RuleUndoResult.Undone),
        )

        testSubject.event(Event.OnHistoryClick)
        assertThat(testSubject.state.value.screen).isEqualTo(Screen.History)
        assertThat(testSubject.state.value.history).hasSize(1)

        testSubject.event(Event.OnUndoClick(entry))

        assertThat(testSubject.state.value.message).isEqualTo(Message.Undone)
        assertThat(testSubject.state.value.history.single().undoneAtMillis).isNotNull()
    }

    @Test
    fun `should report a failed undo`() = runTest {
        val entry = testHistoryEntry(id = "h1")
        val testSubject = createTestSubject(
            historyStore = TestRuleHistoryStore(listOf(entry)),
            executor = TestRuleActionExecutor(undoResult = RuleUndoResult.Failed),
        )

        testSubject.event(Event.OnUndoClick(entry))

        assertThat(testSubject.state.value.message).isEqualTo(Message.UndoFailed)
        assertThat(testSubject.state.value.history.single().undoneAtMillis).isNull()
    }

    @Test
    fun `should go back to the list before leaving the screen`() = runTest {
        val testSubject = createTestSubject()
        testSubject.event(Event.OnNewRuleClick)

        testSubject.event(Event.OnBackClick)

        assertThat(testSubject.state.value.screen).isEqualTo(Screen.List)
        assertThat(testSubject.state.value.editor).isNull()
    }

    @Test
    fun `should leave the screen from the list`() = runTest {
        val testSubject = createTestSubject()

        testSubject.effect.test {
            testSubject.event(Event.OnBackClick)
            assertThat(awaitItem()).isEqualTo(Effect.NavigateBack)
        }
    }

    private fun success(): RuleInterpretation.Success = RuleInterpretation.Success(
        conditions = RuleConditions(subjectWords = listOf("boleto")),
        action = RuleAction.MoveToFolder("Financeiro"),
    )

    private fun createTestSubject(
        interpreter: FakeAiRuleInterpreter = FakeAiRuleInterpreter(),
        ruleStore: MailRuleStore = TestMailRuleStore(),
        historyStore: RuleHistoryStore = TestRuleHistoryStore(),
        mailbox: TestRuleMailbox = TestRuleMailbox(),
        executor: TestRuleActionExecutor = TestRuleActionExecutor(),
        rules: List<net.thunderbird.feature.mail.message.rule.MailRule> = emptyList(),
    ): AiRulesViewModel {
        val resolvedStore = if (rules.isNotEmpty()) TestMailRuleStore(rules) else ruleStore
        val engine = RuleEngine(
            mailbox = mailbox,
            ruleStore = resolvedStore,
            scanStore = TestRuleScanStore(),
            historyStore = historyStore,
            executor = executor,
            classifier = null,
            clock = { 10_000L },
        )
        return AiRulesViewModel(
            interpreter = interpreter,
            ruleStore = resolvedStore,
            historyStore = historyStore,
            engine = engine,
            clock = { 10_000L },
            idGenerator = { "new-id" },
        )
    }
}
