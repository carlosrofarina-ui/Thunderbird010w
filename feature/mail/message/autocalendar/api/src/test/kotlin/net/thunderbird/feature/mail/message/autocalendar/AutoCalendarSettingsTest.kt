package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test

class AutoCalendarSettingsTest {

    @Test
    fun `defaults should ask, check every hour and remind a day before and on the day`() {
        val settings = AutoCalendarSettings()

        assertThat(settings.mode).isEqualTo(AutoCalendarMode.Ask)
        assertThat(settings.intervalMinutes).isEqualTo(60)
        assertThat(settings.reminderMinutes).containsExactly(1440, 0)
        assertThat(settings.reminderHour).isEqualTo(9)
        assertThat(settings.includePaymentCode).isFalse()
        assertThat(settings.calendarId).isNull()
    }

    @Test
    fun `sanitized should raise a too short interval`() {
        assertThat(AutoCalendarSettings(intervalMinutes = 5).sanitized().intervalMinutes).isEqualTo(15)
    }

    @Test
    fun `sanitized should drop invalid reminders, repeated values and sort`() {
        val result = AutoCalendarSettings(reminderMinutes = listOf(0, -5, 60, 60, 1440, 999_999)).sanitized()

        assertThat(result.reminderMinutes).containsExactly(1440, 60, 0)
    }

    @Test
    fun `sanitized should keep the hour inside the day`() {
        assertThat(AutoCalendarSettings(reminderHour = 30).sanitized().reminderHour).isEqualTo(23)
        assertThat(AutoCalendarSettings(reminderHour = -1).sanitized().reminderHour).isEqualTo(0)
    }

    @Test
    fun `mode should fall back to ask for an unknown key`() {
        assertThat(AutoCalendarMode.fromKey("nonsense")).isEqualTo(AutoCalendarMode.Ask)
        assertThat(AutoCalendarMode.fromKey("auto")).isEqualTo(AutoCalendarMode.Auto)
        assertThat(AutoCalendarMode.fromKey(null)).isEqualTo(AutoCalendarMode.Ask)
    }

    @Test
    fun `defaults should be disabled and without sender rules`() {
        val settings = AutoCalendarSettings()

        assertThat(settings.enabled).isFalse()
        assertThat(settings.allowedSenders.isEmpty()).isTrue()
        assertThat(settings.ignoredSenders.isEmpty()).isTrue()
    }

    @Test
    fun `sanitized should trim, lowercase and drop blank sender rules`() {
        val result = AutoCalendarSettings(
            allowedSenders = setOf("  Enel.com.BR ", "", "   "),
            ignoredSenders = setOf("Promo@Loja.com"),
        ).sanitized()

        assertThat(result.allowedSenders).isEqualTo(setOf("enel.com.br"))
        assertThat(result.ignoredSenders).isEqualTo(setOf("promo@loja.com"))
    }
}
