package net.thunderbird.feature.ai.internal.voice

import assertk.assertThat
import assertk.assertions.contains
import java.io.File
import kotlin.test.Test

class VoiceManifestTest {

    @Test
    fun `should declare the speech recognizer in queries so it is visible on Android 11 and later`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()

        assertThat(manifest).contains("<queries>")
        assertThat(manifest).contains("android.speech.action.RECOGNIZE_SPEECH")
    }
}
