package net.thunderbird.feature.ai.internal.copilot

import androidx.compose.ui.test.performClick
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithText
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.Test
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.voice.VoiceCommand

internal class CopilotVoiceDialogTest : ComposeTest() {

    @Test
    fun `shows what the command will do`() {
        setContentWithTheme {
            VoiceCommandDialog(command = VoiceCommand.CreateTask("comprar pão"), onConfirm = {}, onCancel = {})
        }

        onNodeWithText(getString(R.string.ai_internal_voice_confirm_task).format("comprar pão")).assertExists()
    }

    @Test
    fun `runs only after the confirmation`() {
        var confirmed = false
        var cancelled = false
        setContentWithTheme {
            VoiceCommandDialog(
                command = VoiceCommand.ReadImportant,
                onConfirm = { confirmed = true },
                onCancel = { cancelled = true },
            )
        }

        assertThat(confirmed).isFalse()

        onNodeWithText(getString(R.string.ai_internal_voice_confirm_run)).performClick()

        assertThat(confirmed).isTrue()
        assertThat(cancelled).isFalse()
    }
}
