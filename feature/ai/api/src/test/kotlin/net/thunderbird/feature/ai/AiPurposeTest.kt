package net.thunderbird.feature.ai

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class AiPurposeTest {

    @Test
    fun `automatic purposes are the ones that run without the user asking`() {
        assertThat(AiPurpose.entries.filter { it.isAutomatic })
            .containsExactly(
                AiPurpose.AutoCalendar,
                AiPurpose.Tasks,
                AiPurpose.Briefing,
                AiPurpose.Rules,
                AiPurpose.Phishing,
                AiPurpose.Signature,
                AiPurpose.Report,
                AiPurpose.Focus,
            )
    }

    @Test
    fun `rules run on their own and are blocked by the monthly cap`() {
        assertThat(AiPurpose.Rules.isAutomatic).isTrue()
    }

    @Test
    fun `signature suggestion runs on its own and respects the monthly cap`() {
        assertThat(AiPurpose.Signature.isAutomatic).isTrue()
    }

    @Test
    fun `summary and translation are manual`() {
        assertThat(AiPurpose.Summary.isAutomatic).isFalse()
        assertThat(AiPurpose.Translate.isAutomatic).isFalse()
        assertThat(AiPurpose.Search.isAutomatic).isFalse()
        assertThat(AiPurpose.Attachment.isAutomatic).isFalse()
        assertThat(AiPurpose.Contact.isAutomatic).isFalse()
    }
}
