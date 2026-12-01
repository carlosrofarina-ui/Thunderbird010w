package net.thunderbird.feature.ai.internal.voice

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.onNodeWithText
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import kotlin.test.Test
import net.thunderbird.feature.ai.internal.R

internal class VoiceInputButtonTest : ComposeTest() {

    @Test
    fun `shows the microphone`() {
        setContentWithTheme {
            VoiceInputButton(enabled = true, onText = {})
        }

        onNodeWithTag(VoiceTestTags.MIC).assertExists()
    }

    @Test
    fun `is disabled when the assistant is not available`() {
        setContentWithTheme {
            VoiceInputButton(enabled = false, onText = {})
        }

        onNodeWithTag(VoiceTestTags.MIC).assertIsNotEnabled()
    }

    @Test
    fun `explains the microphone before asking for the permission`() {
        setContentWithTheme {
            VoiceInputButton(enabled = true, onText = {})
        }

        onNodeWithTag(VoiceTestTags.MIC).performClick()

        onNodeWithTag(VoiceTestTags.PERMISSION_DIALOG).assertExists()
        onNodeWithText(getString(R.string.ai_internal_voice_permission_text)).assertExists()
    }
}
