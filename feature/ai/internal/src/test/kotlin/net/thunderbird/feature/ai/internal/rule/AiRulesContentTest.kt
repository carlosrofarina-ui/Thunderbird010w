package net.thunderbird.feature.ai.internal.rule

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.onNodeWithText
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import kotlin.test.Test
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.EditorPhase
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.EditorState
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Event
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Screen
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.State
import net.thunderbird.feature.ai.internal.rule.AiRulesContract.Warning
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions
import net.thunderbird.feature.mail.message.rule.RulePreviewItem

internal class AiRulesContentTest : ComposeTest() {

    @Test
    fun `should list the rules and dispatch edit and delete`() {
        val rule = testRule(id = "a", title = "Boletos")
        val events = mutableListOf<Event>()
        setContentWithTheme {
            AiRulesContent(state = State(isLoading = false, rules = listOf(rule)), onEvent = { events.add(it) })
        }

        onNodeWithTag(AiRulesTestTags.rule("a")).performScrollTo().assertIsDisplayed()
        onNodeWithTag(AiRulesTestTags.ruleSwitch("a")).performScrollTo().assertIsDisplayed()
        onNodeWithTag(AiRulesTestTags.edit("a")).performScrollTo().performClick()
        onNodeWithTag(AiRulesTestTags.delete("a")).performScrollTo().performClick()

        assertThat(events).containsExactly(Event.OnEditRule(rule), Event.OnDeleteRule(rule))
    }

    @Test
    fun `should open the editor for a new rule`() {
        val events = mutableListOf<Event>()
        setContentWithTheme {
            AiRulesContent(state = State(isLoading = false), onEvent = { events.add(it) })
        }

        onNodeWithTag(AiRulesTestTags.NEW).performScrollTo().performClick()

        assertThat(events).containsExactly(Event.OnNewRuleClick)
    }

    @Test
    fun `should show the interpretation and save it`() {
        val events = mutableListOf<Event>()
        setContentWithTheme {
            AiRulesContent(
                state = State(
                    isLoading = false,
                    screen = Screen.Editor,
                    editor = EditorState(
                        text = "boletos para Financeiro",
                        phase = EditorPhase.Review,
                        conditions = RuleConditions(subjectWords = listOf("boleto")),
                        action = RuleAction.MoveToFolder("Financeiro"),
                    ),
                ),
                onEvent = { events.add(it) },
            )
        }

        onNodeWithTag(AiRulesTestTags.SAVE).performScrollTo().assertIsDisplayed()
        onNodeWithText("Move to folder: Financeiro").assertIsDisplayed()
        onNodeWithText("Subject contains: boleto").assertIsDisplayed()
        onNodeWithTag(AiRulesTestTags.SAVE).performScrollTo().performClick()

        assertThat(events).containsExactly(Event.OnSaveClick)
    }

    @Test
    fun `should show the warning of an interpretation that failed`() {
        setContentWithTheme {
            AiRulesContent(
                state = State(
                    isLoading = false,
                    screen = Screen.Editor,
                    editor = EditorState(text = "confuso", warning = Warning.NotUnderstood),
                ),
                onEvent = {},
            )
        }

        onNodeWithTag(AiRulesTestTags.WARNING).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `should show what would happen in the preview`() {
        val applying = RulePreviewItem(
            message = testMessage(subject = "Boleto chegou"),
            rule = testRule(title = "Boletos"),
            action = RuleAction.Star,
        )
        val ignored = RulePreviewItem(
            testMessage(messageId = "m2", subject = "Outro assunto"),
            rule = null,
            action = null,
        )
        setContentWithTheme {
            AiRulesContent(
                state = State(isLoading = false, screen = Screen.Preview, preview = listOf(applying, ignored)),
                onEvent = {},
            )
        }

        onNodeWithText("Boleto chegou").assertIsDisplayed()
        onNodeWithText("Rule: Boletos").assertIsDisplayed()
        onNodeWithText("No rule applies").assertIsDisplayed()
    }

    @Test
    fun `should offer undo only for an entry that was not undone`() {
        val events = mutableListOf<Event>()
        setContentWithTheme {
            AiRulesContent(
                state = State(
                    isLoading = false,
                    screen = Screen.History,
                    history = listOf(
                        testHistoryEntry(id = "open"),
                        testHistoryEntry(id = "done", undoneAtMillis = 5L),
                    ),
                ),
                onEvent = { events.add(it) },
            )
        }

        onNodeWithTag(AiRulesTestTags.undo("open")).performScrollTo().performClick()
        onNodeWithTag(AiRulesTestTags.undo("done")).assertDoesNotExist()

        assertThat(events).containsExactly(Event.OnUndoClick(testHistoryEntry(id = "open")))
    }

    @Test
    fun `should explain that rules never delete or send mail`() {
        setContentWithTheme {
            AiRulesContent(state = State(isLoading = false), onEvent = {})
        }

        onNodeWithText("never delete or send", substring = true).assertIsDisplayed()
    }
}
