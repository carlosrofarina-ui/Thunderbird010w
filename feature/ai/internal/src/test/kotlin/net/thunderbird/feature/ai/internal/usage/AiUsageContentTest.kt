package net.thunderbird.feature.ai.internal.usage

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import kotlin.test.Test
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.Event
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.State

internal class AiUsageContentTest : ComposeTest() {

    @Test
    fun `should show the total, the functions and the days`() {
        setContentWithTheme {
            AiUsageContent(
                state = State(
                    isLoading = false,
                    totalUsd = 0.75,
                    byPurpose = listOf(
                        AiUsagePurposeTotal(AiPurpose.Summary, 0.50, 2),
                        AiUsagePurposeTotal(AiPurpose.Tasks, 0.25, 1),
                    ),
                    byDay = listOf(AiUsageDayTotal(20_788, 0.75)),
                ),
                onEvent = {},
            )
        }

        onNodeWithTag(AiUsageTestTags.TOTAL).assertIsDisplayed()
        onNodeWithTag(AiUsageTestTags.CLEAR).performScrollTo().assertIsDisplayed()
        onNodeWithTag(AiUsageTestTags.LIMIT_INPUT).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `should dispatch clear and save limit clicks`() {
        val events = mutableListOf<Event>()
        setContentWithTheme {
            AiUsageContent(
                state = State(isLoading = false, totalUsd = 1.0, limitUsd = 1.0, limitInput = "1.00"),
                onEvent = { events.add(it) },
            )
        }

        onNodeWithTag(AiUsageTestTags.CLEAR).performScrollTo().performClick()
        onNodeWithTag(AiUsageTestTags.SAVE_LIMIT).performScrollTo().performClick()

        assertThat(events).containsExactly(Event.OnClearClick, Event.OnSaveLimitClick)
    }

    @Test
    fun `should warn when the limit is reached`() {
        setContentWithTheme {
            AiUsageContent(
                state = State(isLoading = false, totalUsd = 1.0, limitUsd = 1.0),
                onEvent = {},
            )
        }

        onNodeWithTag(AiUsageTestTags.LIMIT_REACHED).assertIsDisplayed()
    }

    @Test
    fun `should warn at 80 percent`() {
        setContentWithTheme {
            AiUsageContent(
                state = State(isLoading = false, totalUsd = 0.8, limitUsd = 1.0),
                onEvent = {},
            )
        }

        onNodeWithTag(AiUsageTestTags.WARNING).assertIsDisplayed()
    }
}
