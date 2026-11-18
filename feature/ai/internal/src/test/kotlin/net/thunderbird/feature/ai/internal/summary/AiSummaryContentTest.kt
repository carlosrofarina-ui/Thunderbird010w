package net.thunderbird.feature.ai.internal.summary

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.onNodeWithText
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.test.Test
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.Phase
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.State

internal class AiSummaryContentTest : ComposeTest() {

    @Test
    fun `idle state shows the summarize button and clicking it requests a summary`() {
        var clicks = 0
        setContentWithTheme {
            AiSummaryContent(
                state = State(isAvailable = true),
                onSummarizeClick = { clicks++ },
                onEvent = {},
            )
        }

        onNodeWithTag(AiSummaryTestTags.SUMMARIZE).assertIsDisplayed().performClick()

        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun `done state shows the summary text`() {
        setContentWithTheme {
            AiSummaryContent(
                state = State(isAvailable = true, phase = Phase.Done, summary = "• Aprovar o orçamento"),
                onSummarizeClick = {},
                onEvent = {},
            )
        }

        onNodeWithTag(AiSummaryTestTags.SUMMARY).assertIsDisplayed()
        onNodeWithText("• Aprovar o orçamento").assertIsDisplayed()
        onNodeWithTag(AiSummaryTestTags.SUMMARIZE).assertDoesNotExist()
    }

    @Test
    fun `failed state shows the error`() {
        setContentWithTheme {
            AiSummaryContent(
                state = State(isAvailable = true, phase = Phase.Failed(AiError.Network)),
                onSummarizeClick = {},
                onEvent = {},
            )
        }

        onNodeWithTag(AiSummaryTestTags.ERROR).assertIsDisplayed()
    }

    @Test
    fun `unavailable state renders nothing`() {
        setContentWithTheme {
            AiSummaryContent(
                state = State(isAvailable = false),
                onSummarizeClick = {},
                onEvent = {},
            )
        }

        onNodeWithTag(AiSummaryTestTags.SUMMARIZE).assertDoesNotExist()
        onNodeWithTag(AiSummaryTestTags.SUMMARY).assertDoesNotExist()
    }
}
