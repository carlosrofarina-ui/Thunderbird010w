package net.thunderbird.feature.ai.internal.settings

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class AiSettingsTest {

    @Test
    fun `https address should be valid`() {
        assertThat(AiSettings.isBaseUrlValid("https://openrouter.ai/api/v1")).isTrue()
    }

    @Test
    fun `http address on the device should be valid`() {
        assertThat(AiSettings.isBaseUrlValid("http://localhost:11434/v1")).isTrue()
    }

    @Test
    fun `http address on another host should be invalid`() {
        assertThat(AiSettings.isBaseUrlValid("http://example.com/v1")).isFalse()
    }

    @Test
    fun `address without scheme should be invalid`() {
        assertThat(AiSettings.isBaseUrlValid("openrouter.ai/api/v1")).isFalse()
    }

    @Test
    fun `blank address should be invalid`() {
        assertThat(AiSettings.isBaseUrlValid("  ")).isFalse()
    }

    @Test
    fun `settings should be complete when address, model and key are set`() {
        val testSubject = AiSettings(apiKey = "key")

        assertThat(testSubject.isComplete).isTrue()
    }

    @Test
    fun `settings should be incomplete without key`() {
        val testSubject = AiSettings(apiKey = "")

        assertThat(testSubject.isComplete).isFalse()
    }

    @Test
    fun `there is no monthly limit by default`() {
        assertThat(AiSettings().hasMonthlyLimit).isFalse()
    }

    @Test
    fun `a negative limit means no limit`() {
        assertThat(AiSettings(monthlyLimitUsd = -1.0).hasMonthlyLimit).isFalse()
    }

    @Test
    fun `a positive limit is enabled`() {
        assertThat(AiSettings(monthlyLimitUsd = 5.0).hasMonthlyLimit).isTrue()
    }
}
