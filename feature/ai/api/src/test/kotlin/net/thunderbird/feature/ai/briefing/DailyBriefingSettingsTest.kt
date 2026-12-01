package net.thunderbird.feature.ai.briefing

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class DailyBriefingSettingsTest {

    @Test
    fun `should be valid with the default time`() {
        assertThat(DailyBriefingSettings().isValid).isTrue()
    }

    @Test
    fun `should reject an hour or a minute out of range`() {
        assertThat(DailyBriefingSettings(hour = 24).isValid).isFalse()
        assertThat(DailyBriefingSettings(hour = -1).isValid).isFalse()
        assertThat(DailyBriefingSettings(minute = 60).isValid).isFalse()
        assertThat(DailyBriefingSettings(minute = -1).isValid).isFalse()
    }
}
