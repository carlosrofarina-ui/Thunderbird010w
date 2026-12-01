package net.thunderbird.feature.ai.internal.quickreply

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import kotlin.test.Test
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.Event
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.Phase
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.State

internal class AiQuickReplyContentTest : ComposeTest() {

    @Test
    fun `offer state shows the button and asks for suggestions`() {
        val events = mutableListOf<Event>()
        setContentWithTheme {
            AiQuickReplyContent(
                state = State(isAvailable = true, phase = Phase.Offer),
                onEvent = { events.add(it) },
            )
        }

        onNodeWithTag(AiQuickReplyTestTags.TITLE).assertIsDisplayed()
        onNodeWithTag(AiQuickReplyTestTags.OFFER).assertIsDisplayed().performClick()

        assertThat(events).containsExactly(Event.OnSuggestClick)
    }

    @Test
    fun `ready state shows at most three suggestions and sends the clicked one`() {
        val events = mutableListOf<Event>()
        setContentWithTheme {
            AiQuickReplyContent(
                state = State(
                    isAvailable = true,
                    phase = Phase.Ready,
                    suggestions = listOf("Sim, confirmo.", "Vou verificar.", "Obrigado.", "Quarta sugestão"),
                ),
                onEvent = { events.add(it) },
            )
        }

        onNodeWithTag(AiQuickReplyTestTags.CHIP_PREFIX + 0).assertIsDisplayed().performClick()
        onNodeWithTag(AiQuickReplyTestTags.CHIP_PREFIX + 2).assertIsDisplayed()
        onNodeWithTag(AiQuickReplyTestTags.CHIP_PREFIX + 3).assertDoesNotExist()

        assertThat(events).containsExactly(Event.OnSuggestionClick("Sim, confirmo."))
    }

    @Test
    fun `hidden state renders nothing`() {
        setContentWithTheme {
            AiQuickReplyContent(
                state = State(isAvailable = true, phase = Phase.Hidden),
                onEvent = {},
            )
        }

        onNodeWithTag(AiQuickReplyTestTags.TITLE).assertDoesNotExist()
        onNodeWithTag(AiQuickReplyTestTags.OFFER).assertDoesNotExist()
    }

    @Test
    fun `unavailable state renders nothing`() {
        setContentWithTheme {
            AiQuickReplyContent(
                state = State(isAvailable = false, phase = Phase.Offer),
                onEvent = {},
            )
        }

        onNodeWithTag(AiQuickReplyTestTags.TITLE).assertDoesNotExist()
        onNodeWithTag(AiQuickReplyTestTags.OFFER).assertDoesNotExist()
    }
}
