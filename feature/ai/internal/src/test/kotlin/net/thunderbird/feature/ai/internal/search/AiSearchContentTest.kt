package net.thunderbird.feature.ai.internal.search

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import java.time.LocalDate
import kotlin.test.Test
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Event
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Phase
import net.thunderbird.feature.ai.internal.search.AiSearchContract.State
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Warning
import net.thunderbird.feature.ai.search.AiSearchFilters

internal class AiSearchContentTest : ComposeTest() {

    private val filters = AiSearchFilters(
        senders = listOf("fornecedor.com"),
        text = listOf("PDF"),
        from = LocalDate.of(2026, 10, 1),
        to = LocalDate.of(2026, 10, 31),
        attachmentType = "pdf",
    )

    @Test
    fun `should show the understood filters as chips`() {
        setContentWithTheme {
            AiSearchContent(
                state = State(question = "boletos", phase = Phase.Review, filters = filters),
                onEvent = {},
            )
        }

        onNodeWithTag(AiSearchTestTags.QUESTION).assertIsDisplayed()
        filters.toChips().forEach { chip ->
            onNodeWithTag(AiSearchTestTags.chip(chip)).assertIsDisplayed()
        }
    }

    @Test
    fun `should dispatch chip removal and clear clicks`() {
        val events = mutableListOf<Event>()
        val senderChip = filters.toChips().first { it.kind == AiSearchChipKind.Sender }
        setContentWithTheme {
            AiSearchContent(
                state = State(question = "boletos", phase = Phase.Review, filters = filters),
                onEvent = { events.add(it) },
            )
        }

        onNodeWithTag(AiSearchTestTags.remove(senderChip)).performClick()
        onNodeWithTag(AiSearchTestTags.CLEAR).performClick()

        assertThat(events).containsExactly(Event.OnRemoveChip(senderChip), Event.OnClearFilters)
    }

    @Test
    fun `should show a warning and offer the ordinary search in the fallback`() {
        val events = mutableListOf<Event>()
        setContentWithTheme {
            AiSearchContent(
                state = State(
                    question = "boletos",
                    phase = Phase.Fallback,
                    warning = Warning.NotConfigured,
                    isAiAvailable = false,
                ),
                onEvent = { events.add(it) },
            )
        }

        onNodeWithTag(AiSearchTestTags.WARNING).assertIsDisplayed()
        onNodeWithTag(AiSearchTestTags.SEARCH).performClick()

        assertThat(events).containsExactly(Event.OnSearchClick)
    }

    @Test
    fun `should dispatch the search of the reviewed filters`() {
        val events = mutableListOf<Event>()
        setContentWithTheme {
            AiSearchContent(
                state = State(question = "boletos", phase = Phase.Review, filters = filters),
                onEvent = { events.add(it) },
            )
        }

        onNodeWithTag(AiSearchTestTags.SEARCH).performClick()

        assertThat(events).containsExactly(Event.OnSearchClick)
    }
}
