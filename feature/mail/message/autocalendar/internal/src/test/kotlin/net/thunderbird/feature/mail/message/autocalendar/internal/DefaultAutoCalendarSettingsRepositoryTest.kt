package net.thunderbird.feature.mail.message.autocalendar.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarMode
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import org.junit.Test

class DefaultAutoCalendarSettingsRepositoryTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultAutoCalendarSettingsRepository(
        configStore = DefaultAutoCalendarSettingsConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    @Test
    fun `should start with the defaults`() = runTest {
        assertThat(testSubject.settings.first()).isEqualTo(AutoCalendarSettings())
    }

    @Test
    fun `should return what was saved`() = runTest {
        val saved = AutoCalendarSettings(
            mode = AutoCalendarMode.Auto,
            calendarId = 12,
            reminderMinutes = listOf(2880, 60, 0),
            reminderHour = 8,
            categories = setOf(AutoCalendarCategory.BillsAndInvoices),
            intervalMinutes = 120,
            includePaymentCode = true,
            enabled = true,
            allowedSenders = setOf("enel.com.br", "boleto@banco.com"),
            ignoredSenders = setOf("promo.loja.com"),
        )

        testSubject.update { saved }

        assertThat(testSubject.settings.first()).isEqualTo(saved)
    }

    @Test
    fun `should keep a changed field and leave the others`() = runTest {
        testSubject.update { it.copy(mode = AutoCalendarMode.SuggestOnly) }
        testSubject.update { it.copy(calendarId = 3) }

        val result = testSubject.settings.first()

        assertThat(result.mode).isEqualTo(AutoCalendarMode.SuggestOnly)
        assertThat(result.calendarId).isEqualTo(3L)
        assertThat(result.reminderMinutes).containsExactly(1440, 0)
    }

    @Test
    fun `should keep an empty reminder list instead of bringing the defaults back`() = runTest {
        testSubject.update { it.copy(reminderMinutes = emptyList()) }

        assertThat(testSubject.settings.first().reminderMinutes).isEmpty()
    }

    @Test
    fun `should keep no categories instead of bringing the defaults back`() = runTest {
        testSubject.update { it.copy(categories = emptySet()) }

        assertThat(testSubject.settings.first().categories).isEmpty()
    }

    @Test
    fun `should clear the calendar`() = runTest {
        testSubject.update { it.copy(calendarId = 3) }
        testSubject.update { it.copy(calendarId = null) }

        assertThat(testSubject.settings.first().calendarId).isEqualTo(null)
    }

    @Test
    fun `should sanitize on save`() = runTest {
        testSubject.update { it.copy(intervalMinutes = 1, reminderMinutes = listOf(0, 0, -3)) }

        val result = testSubject.settings.first()

        assertThat(result.intervalMinutes).isEqualTo(AutoCalendarSettings.MIN_INTERVAL_MINUTES)
        assertThat(result.reminderMinutes).containsExactly(0)
    }
}
