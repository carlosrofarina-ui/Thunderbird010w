package net.thunderbird.feature.ai.internal.report

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.briefing.BriefingClock
import net.thunderbird.feature.ai.internal.report.WeeklyReportContract.Event
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.ai.report.TopSender
import net.thunderbird.feature.ai.report.WeeklyAccountMetrics
import net.thunderbird.feature.ai.report.WeeklyReport
import net.thunderbird.feature.ai.report.WeeklyReportSettings
import net.thunderbird.feature.ai.report.WeeklyReportSettingsRepository
import net.thunderbird.feature.ai.report.WeeklyWindows

@OptIn(ExperimentalCoroutinesApi::class)
class WeeklyReportViewModelTest {
    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val zone = ZoneId.of("UTC")
    private val now = LocalDateTime.of(2026, 12, 4, 12, 0).atZone(zone).toInstant().toEpochMilli()
    private val generator = FakeGenerator()
    private val consent = FakeConsent()
    private var loaded: LoadedWeeklyReport = LoadedWeeklyReport(report(), mapOf("a" to "Trabalho"))
    private var loadFails = false
    private val settings = FakeSettings()

    @BeforeTest
    fun setUp() = mainDispatcher.setUp()

    @AfterTest
    fun tearDown() = mainDispatcher.tearDown()

    private fun report(): WeeklyReport {
        val window = WeeklyWindows.current(now, zone)
        val metrics = WeeklyAccountMetrics(received = 5, sent = 2, topSenders = listOf(TopSender("ana@x.com", 3)))
        return WeeklyReport(
            window, metrics, mapOf("a" to metrics, "b" to metrics.copy(received = 1)), WeeklyAccountMetrics(),
            0, 0, 0, 0, 0, 0, 0, 0, 0.0, 0.0,
        )
    }

    private fun subject(assistant: Boolean = true) = WeeklyReportViewModel(
        loader = { _, _ -> if (loadFails) error("boom") else loaded },
        textGenerator = generator,
        availability = FakeAiFeatureAvailability(assistant),
        consentRepository = consent,
        clock = object : BriefingClock {
            override fun nowMillis() = now
            override fun zoneId() = zone
        },
        settingsRepository = settings,
    )

    @Test
    fun `loads the report and starts on the total`() = runTest {
        val state = subject().state.value

        assertThat(state.isLoading).isFalse()
        assertThat(state.report!!.total.received).isEqualTo(5)
        assertThat(state.selectedAccountId).isNull()
    }

    @Test
    fun `a failure while loading ends the loading without crashing`() = runTest {
        loadFails = true

        val state = subject().state.value

        assertThat(state.isLoading).isFalse()
        assertThat(state.report).isNull()
        assertThat(state.loadFailed).isTrue()
    }

    @Test
    fun `selecting an account shows only its numbers and null goes back to the total`() = runTest {
        val vm = subject()

        vm.event(Event.OnSelectAccount("b"))
        assertThat(vm.state.value.visibleMetrics!!.received).isEqualTo(1)

        vm.event(Event.OnSelectAccount(null))
        assertThat(vm.state.value.visibleMetrics!!.received).isEqualTo(5)
    }

    @Test
    fun `the highlights are only generated when the user asks`() = runTest {
        val vm = subject()
        assertThat(generator.requests).hasSize(0)

        vm.event(Event.OnGenerateInsight)

        assertThat(generator.requests).hasSize(1)
        assertThat(vm.state.value.insight).isEqualTo("Boa semana")
    }

    @Test
    fun `only accounts with consent reach the provider`() = runTest {
        consent.allowed = setOf("a")
        val vm = subject()

        vm.event(Event.OnGenerateInsight)

        val sent = generator.requests.single().content.orEmpty()
        assertThat(sent.contains("recebidos: 1")).isFalse()
        assertThat(sent.contains("recebidos: 5")).isTrue()
    }

    @Test
    fun `without any consent nothing is sent and the screen says why`() = runTest {
        consent.allowed = emptySet()
        val vm = subject()

        vm.event(Event.OnGenerateInsight)

        assertThat(generator.requests).hasSize(0)
        assertThat(vm.state.value.needsConsent).isTrue()
    }

    @Test
    fun `the monthly limit becomes a message and not a crash`() = runTest {
        generator.results = listOf(AiTextResult.Failed(AiError.MonthlyLimitReached))
        val vm = subject()

        vm.event(Event.OnGenerateInsight)

        assertThat(vm.state.value.insightError).isEqualTo(AiError.MonthlyLimitReached)
        assertThat(vm.state.value.isInsightLoading).isFalse()
    }

    @Test
    fun `highlights are not offered when the assistant is off`() = runTest {
        assertThat(subject(assistant = false).state.value.canGenerateInsight).isFalse()
    }

    @Test
    fun `notification settings start on monday at 8 and can be changed`() = runTest {
        val vm = subject()
        assertThat(vm.state.value.settings).isEqualTo(WeeklyReportSettings())

        vm.event(Event.OnSelectDay(5))
        vm.event(Event.OnToggleNotification(false))

        assertThat(settings.current.dayOfWeek).isEqualTo(5)
        assertThat(settings.current.enabled).isFalse()
        assertThat(vm.state.value.settings.dayOfWeek).isEqualTo(5)
    }

    @Test
    fun `shifting the hour wraps around midnight`() = runTest {
        val vm = subject()

        vm.event(Event.OnShiftHour(-9))

        assertThat(settings.current.hour).isEqualTo(23)
    }

    private class FakeSettings : WeeklyReportSettingsRepository {
        private val flow = MutableStateFlow(WeeklyReportSettings())
        val current get() = flow.value
        override val settings: Flow<WeeklyReportSettings> = flow
        override suspend fun save(settings: WeeklyReportSettings) {
            flow.value = settings.sanitized()
        }
    }

    private class FakeGenerator : AiTextGenerator {
        val requests = mutableListOf<AiTextRequest>()
        var results: List<AiTextResult> = listOf(AiTextResult.Delta("Boa semana"), AiTextResult.Completed)

        override fun generate(request: AiTextRequest): Flow<AiTextResult> {
            requests += request
            return results.asFlow()
        }
    }

    private class FakeConsent : AiConsentRepository {
        var allowed: Set<String> = setOf("a", "b")
        override suspend fun hasConsent(accountId: String) = accountId in allowed
        override suspend fun grantConsent(accountId: String) = Unit
    }
}
