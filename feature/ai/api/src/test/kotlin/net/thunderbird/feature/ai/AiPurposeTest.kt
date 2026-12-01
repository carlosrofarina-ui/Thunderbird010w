package net.thunderbird.feature.ai

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isFalse
import org.junit.Test

class AiPurposeTest {

    @Test
    fun `automatic purposes are the ones that run without the user asking`() {
        assertThat(AiPurpose.entries.filter { it.isAutomatic })
            .containsExactly(AiPurpose.AutoCalendar, AiPurpose.Tasks, AiPurpose.Briefing, AiPurpose.Phishing)
    }

    @Test
    fun `summary and translation are manual`() {
        assertThat(AiPurpose.Summary.isAutomatic).isFalse()
        assertThat(AiPurpose.Translate.isAutomatic).isFalse()
        assertThat(AiPurpose.Search.isAutomatic).isFalse()
    }
}
