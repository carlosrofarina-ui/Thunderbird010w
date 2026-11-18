package net.thunderbird.feature.ai.internal.copilot

import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.onNodeWithText
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import kotlin.test.Test

internal class CopilotContentTest : ComposeTest() {

    @Test
    fun `shows every shortcut`() {
        setCopilotContent(CopilotAskContract.State())

        CopilotShortcut.entries.forEach { shortcut ->
            onNodeWithTag(CopilotTestTags.shortcut(shortcut)).performScrollTo().assertExists()
        }
    }

    @Test
    fun `clicking a shortcut opens it`() {
        val clicked = mutableListOf<CopilotShortcut>()
        setCopilotContent(CopilotAskContract.State(), onShortcutClick = { clicked += it })

        onNodeWithTag(CopilotTestTags.shortcut(CopilotShortcut.ImportantMail)).performScrollTo().performClick()

        assertThat(clicked).containsExactly(CopilotShortcut.ImportantMail)
    }

    @Test
    fun `shows the question and the answer as bubbles`() {
        setCopilotContent(
            CopilotAskContract.State(
                isAvailable = true,
                question = "Quem me escreveu hoje?",
                answer = "A Ana e o Bruno.",
            ),
        )

        onNodeWithText("Quem me escreveu hoje?").performScrollTo().assertExists()
        onNodeWithText("A Ana e o Bruno.").performScrollTo().assertExists()
    }

    private fun setCopilotContent(
        askState: CopilotAskContract.State,
        onShortcutClick: (CopilotShortcut) -> Unit = {},
    ) {
        setContentWithTheme {
            CopilotContent(
                askState = askState,
                onShortcutClick = onShortcutClick,
                onOpenMessage = {},
            )
        }
    }
}
