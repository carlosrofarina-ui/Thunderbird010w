package net.thunderbird.feature.mail.message.autocalendar.internal

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import org.junit.Test

class DefaultTaskSettingsRepositoryTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultTaskSettingsRepository(
        configStore = DefaultTaskSettingsConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    @Test
    fun `should be enabled by default`() = runTest {
        assertThat(testSubject.settings.first().enabled).isTrue()
    }

    @Test
    fun `should save the switch`() = runTest {
        testSubject.update { it.copy(enabled = false) }

        assertThat(testSubject.settings.first().enabled).isFalse()
    }
}
