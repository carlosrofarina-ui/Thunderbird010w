package net.thunderbird.feature.ai.internal.usage

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.Effect
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.Event

@OptIn(ExperimentalCoroutinesApi::class)
class AiUsageViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val repository = FakeAiUsageRepository()
    private val settingsRepository = FakeAiSettingsRepository(
        AiSettings(isEnabled = true, baseUrl = "https://example.com/v1", model = "m", apiKey = "k"),
    )

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should load the totals and the saved limit`() = runTest {
        repository.totalsOverride = AiUsageTotals(
            totalUsd = 0.5,
            byPurpose = listOf(AiUsagePurposeTotal(AiPurpose.Summary, 0.5, 2)),
            byDay = listOf(AiUsageDayTotal(20_788, 0.5)),
        )

        val testSubject = createTestSubject(limit = 2.0)

        assertThat(testSubject.state.value.isLoading).isFalse()
        assertThat(testSubject.state.value.totalUsd).isEqualTo(0.5)
        assertThat(testSubject.state.value.limitUsd).isEqualTo(2.0)
        assertThat(testSubject.state.value.limitInput).isEqualTo("2.00")
        assertThat(testSubject.state.value.byPurpose.single().purpose).isEqualTo(AiPurpose.Summary)
    }

    @Test
    fun `should clear the history`() = runTest {
        repository.totalsOverride = AiUsageTotals(totalUsd = 0.5)
        val testSubject = createTestSubject()

        testSubject.event(Event.OnClearClick)

        assertThat(testSubject.state.value.totalUsd).isEqualTo(0.0)
        assertThat(testSubject.state.value.byPurpose).isEmpty()
    }

    @Test
    fun `should accept a comma as the decimal separator and save the limit`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(Event.OnLimitChange("2,50"))
        testSubject.event(Event.OnSaveLimitClick)

        assertThat(testSubject.state.value.limitUsd).isEqualTo(2.5)
        assertThat(settingsRepository.saved.single().monthlyLimitUsd).isEqualTo(2.5)
        assertThat(settingsRepository.saved.single().apiKey).isEqualTo("k")
    }

    @Test
    fun `should reject a limit that is not a number`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(Event.OnLimitChange("abc"))
        testSubject.event(Event.OnSaveLimitClick)

        assertThat(testSubject.state.value.isLimitInvalid).isTrue()
        assertThat(settingsRepository.saved).isEmpty()
    }

    @Test
    fun `should flag the warning at 80 percent and the limit at 100 percent`() = runTest {
        repository.totalsOverride = AiUsageTotals(totalUsd = 0.85)
        val warning = createTestSubject(limit = 1.0)

        assertThat(warning.state.value.isWarning).isTrue()
        assertThat(warning.state.value.isLimitReached).isFalse()

        repository.totalsOverride = AiUsageTotals(totalUsd = 1.0)
        val reached = createTestSubject(limit = 1.0)

        assertThat(reached.state.value.isLimitReached).isTrue()
    }

    @Test
    fun `should navigate back`() = runTest {
        val testSubject = createTestSubject()

        testSubject.effect.test {
            testSubject.event(Event.OnBackClick)

            assertThat(awaitItem()).isEqualTo(Effect.NavigateBack)
        }
    }

    @Test
    fun `should stop loading when the repository fails`() = runTest {
        repository.failure = IllegalStateException("boom")

        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.isLoading).isFalse()
    }

    private suspend fun createTestSubject(limit: Double = 0.0): AiUsageViewModel {
        settingsRepository.save(
            AiSettings(
                isEnabled = true,
                baseUrl = "https://example.com/v1",
                model = "m",
                apiKey = "k",
                monthlyLimitUsd = limit,
            ),
        )
        return AiUsageViewModel(
            usageRepository = repository,
            settingsRepository = settingsRepository,
            clock = { 1_796_000_000_000L },
        )
    }
}
