package net.thunderbird.feature.ai.internal.briefing

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings
import org.junit.Test

class DefaultDailyBriefingSettingsRepositoryTest {

    private val configStore = FakeDailyBriefingConfigStore()
    private val testSubject = DefaultDailyBriefingSettingsRepository(configStore)

    @Test
    fun `should be on by default at seven thirty`() = runTest {
        val settings = testSubject.settings.first()

        assertThat(settings).isEqualTo(DailyBriefingSettings(enabled = true, hour = 7, minute = 30))
    }

    @Test
    fun `should return what was saved`() = runTest {
        testSubject.save(DailyBriefingSettings(enabled = false, hour = 18, minute = 5))

        val settings = testSubject.settings.first()

        assertThat(settings.enabled).isFalse()
        assertThat(settings.hour).isEqualTo(18)
        assertThat(settings.minute).isEqualTo(5)
    }

    @Test
    fun `should bring out-of-range values back into range when saving`() = runTest {
        testSubject.save(DailyBriefingSettings(hour = 30, minute = 99))

        assertThat(configStore.current.hour).isEqualTo(23)
        assertThat(configStore.current.minute).isEqualTo(59)
    }
}

private class FakeDailyBriefingConfigStore(
    initial: DailyBriefingConfig = DailyBriefingConfig(),
) : DailyBriefingConfigStore {
    private val state = MutableStateFlow(initial)

    val current: DailyBriefingConfig
        get() = state.value

    override val config: Flow<DailyBriefingConfig> = state

    override suspend fun update(transform: (DailyBriefingConfig?) -> DailyBriefingConfig) {
        state.value = transform(state.value)
    }

    override suspend fun clear() {
        state.value = DailyBriefingConfig()
    }
}
