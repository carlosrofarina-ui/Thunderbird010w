package net.thunderbird.feature.diagnostics.internal.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import kotlin.test.Test
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsEntry
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.Event
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.State

internal class DiagnosticsContentTest : ComposeTest() {

    @Test
    fun `empty state shows the message and disables the actions`() {
        setContentWithTheme {
            DiagnosticsContent(
                state = State(isLoading = false, entries = emptyList()),
                onEvent = {},
            )
        }

        onNodeWithTag(DiagnosticsTestTags.EMPTY).assertIsDisplayed()
        onNodeWithTag(DiagnosticsTestTags.SHARE).assertIsNotEnabled()
        onNodeWithTag(DiagnosticsTestTags.CLEAR).assertIsNotEnabled()
    }

    @Test
    fun `loading state shows the loading message`() {
        setContentWithTheme {
            DiagnosticsContent(
                state = State(isLoading = true, entries = emptyList()),
                onEvent = {},
            )
        }

        onNodeWithTag(DiagnosticsTestTags.LOADING).assertIsDisplayed()
        onNodeWithTag(DiagnosticsTestTags.EMPTY).assertDoesNotExist()
    }

    @Test
    fun `entry shows the error and the actions dispatch their events`() {
        val events = mutableListOf<Event>()
        setContentWithTheme {
            DiagnosticsContent(
                state = State(
                    isLoading = false,
                    entries = listOf(
                        DiagnosticsEntry(
                            timestampMillis = 1_000L,
                            kind = DiagnosticsErrorKind.Crash,
                            exceptionType = "java.lang.IllegalStateException",
                            message = "first line\nsecond line",
                            stackTrace = "stack",
                        ),
                    ),
                ),
                onEvent = { events.add(it) },
            )
        }

        onNodeWithTag(DiagnosticsTestTags.ENTRY_PREFIX + 0).assertIsDisplayed()
        onNodeWithTag(DiagnosticsTestTags.SHARE).performClick()
        onNodeWithTag(DiagnosticsTestTags.CLEAR).performClick()

        assertThat(events).containsExactly(Event.OnShareClick, Event.OnClearClick)
    }
}
