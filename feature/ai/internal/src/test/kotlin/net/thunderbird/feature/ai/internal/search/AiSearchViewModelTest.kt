package net.thunderbird.feature.ai.internal.search

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import java.time.Instant
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Effect
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Event
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Phase
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Warning
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.usage.AiUsageEntry
import net.thunderbird.feature.ai.internal.usage.AiUsageRepository
import net.thunderbird.feature.ai.internal.usage.AiUsageTotals
import net.thunderbird.feature.ai.search.AiSearchFilters

@OptIn(ExperimentalCoroutinesApi::class)
class AiSearchViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val completeSettings = AiSettings(isEnabled = true, apiKey = "key")
    private val textGenerator = FakeAiTextGenerator()
    private val usageRepository = FakeAiUsageRepository()
    private val now = Instant.parse("2026-12-01T10:00:00Z").toEpochMilli()
    private val answer = """{"senders":["fornecedor.com"],"text":["PDF"],"from":"2026-10-01","to":"2026-10-31"}"""

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should send only the question with the search purpose`() = runTest {
        textGenerator.results = listOf(AiTextResult.Delta(answer), AiTextResult.Completed)
        val testSubject = createTestSubject()
        testSubject.event(Event.OnQuestionChange("boletos não pagos deste mês"))

        testSubject.event(Event.OnAskClick)

        val request = textGenerator.requests.single()
        assertThat(request.purpose).isEqualTo(AiPurpose.Search)
        assertThat(request.content).isNull()
        assertThat(request.instruction).contains("boletos não pagos deste mês")
        assertThat(request.instruction).contains("2026-12-01")
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Review)
        assertThat(testSubject.state.value.chips.toList()).isEqualTo(
            AiSearchFilters(
                senders = listOf("fornecedor.com"),
                text = listOf("PDF"),
                from = java.time.LocalDate.of(2026, 10, 1),
                to = java.time.LocalDate.of(2026, 10, 31),
            ).toChips(),
        )
    }

    @Test
    fun `should do nothing when the question is blank`() = runTest {
        val testSubject = createTestSubject()
        testSubject.event(Event.OnQuestionChange("   "))

        testSubject.event(Event.OnAskClick)

        assertThat(textGenerator.requests).isEmpty()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Input)
    }

    @Test
    fun `should fall back when the answer has no filters`() = runTest {
        textGenerator.results = listOf(AiTextResult.Delta("not JSON"), AiTextResult.Completed)
        val testSubject = createTestSubject()
        testSubject.event(Event.OnQuestionChange("qualquer coisa"))

        testSubject.event(Event.OnAskClick)

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Fallback)
        assertThat(testSubject.state.value.warning).isEqualTo(Warning.NotUnderstood)
    }

    @Test
    fun `should not call the assistant when it is not configured`() = runTest {
        val testSubject = createTestSubject(settings = completeSettings.copy(isEnabled = false))

        assertThat(testSubject.state.value.isAiAvailable).isFalse()
        assertThat(testSubject.state.value.warning).isEqualTo(Warning.NotConfigured)

        testSubject.event(Event.OnQuestionChange("boletos"))
        testSubject.event(Event.OnAskClick)

        assertThat(textGenerator.requests).isEmpty()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Fallback)
    }

    @Test
    fun `should not call the assistant when the monthly limit was reached`() = runTest {
        usageRepository.nextTotals = AiUsageTotals(totalUsd = 1.0, byPurpose = emptyList(), byDay = emptyList())

        val testSubject = createTestSubject(settings = completeSettings.copy(monthlyLimitUsd = 1.0))

        assertThat(testSubject.state.value.isAiAvailable).isFalse()
        assertThat(testSubject.state.value.warning).isEqualTo(Warning.MonthlyLimitReached)

        testSubject.event(Event.OnQuestionChange("boletos"))
        testSubject.event(Event.OnAskClick)

        assertThat(textGenerator.requests).isEmpty()
    }

    @Test
    fun `should search with the filters that remain after removing a chip`() = runTest {
        textGenerator.results = listOf(AiTextResult.Delta(answer), AiTextResult.Completed)
        val testSubject = createTestSubject()
        testSubject.event(Event.OnQuestionChange("boletos"))
        testSubject.event(Event.OnAskClick)
        val senderChip = testSubject.state.value.chips.first { it.kind == AiSearchChipKind.Sender }

        testSubject.effect.test {
            testSubject.event(Event.OnRemoveChip(senderChip))
            testSubject.event(Event.OnSearchClick)

            val effect = awaitItem() as Effect.Search
            assertThat(effect.question).isEqualTo("boletos")
            assertThat(effect.filters?.senders.orEmpty()).isEmpty()
            assertThat(effect.filters?.text).isEqualTo(listOf("PDF"))
        }
    }

    @Test
    fun `should clear every understood filter`() = runTest {
        textGenerator.results = listOf(AiTextResult.Delta(answer), AiTextResult.Completed)
        val testSubject = createTestSubject()
        testSubject.event(Event.OnQuestionChange("boletos"))
        testSubject.event(Event.OnAskClick)

        testSubject.event(Event.OnClearFilters)

        assertThat(testSubject.state.value.chips).isEmpty()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Review)
    }

    @Test
    fun `should search the raw text when the assistant could not be used`() = runTest {
        val testSubject = createTestSubject(settings = completeSettings.copy(isEnabled = false))
        testSubject.event(Event.OnQuestionChange("boletos"))

        testSubject.effect.test {
            testSubject.event(Event.OnSearchClick)

            assertThat(awaitItem()).isEqualTo(Effect.Search(question = "boletos", filters = null))
        }
    }

    @Test
    fun `should dismiss the sheet`() = runTest {
        val testSubject = createTestSubject()

        testSubject.effect.test {
            testSubject.event(Event.OnDismiss)

            assertThat(awaitItem()).isEqualTo(Effect.Dismiss)
        }
    }

    private fun createTestSubject(
        settings: AiSettings = completeSettings,
        availability: FakeAiFeatureAvailability = FakeAiFeatureAvailability(),
    ) = AiSearchViewModel(
        availability = availability,
        settingsRepository = FakeAiSettingsRepository(settings),
        usageRepository = usageRepository,
        textGenerator = textGenerator,
        clock = { now },
        zoneId = { ZoneId.of("UTC") },
    )
}

private class FakeAiTextGenerator : AiTextGenerator {
    var results: List<AiTextResult> = listOf(AiTextResult.Completed)
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        return results.asFlow()
    }
}

private class FakeAiUsageRepository : AiUsageRepository {
    var nextTotals: AiUsageTotals = AiUsageTotals(totalUsd = 0.0, byPurpose = emptyList(), byDay = emptyList())
    var failure: Throwable? = null

    override suspend fun record(entry: AiUsageEntry) = Unit

    override suspend fun totals(nowMillis: Long, zoneId: ZoneId): AiUsageTotals {
        failure?.let { throw it }
        return nextTotals
    }

    override suspend fun clear() = Unit

    override suspend fun warnedMonth(): String? = null

    override suspend fun markWarnedMonth(month: String) = Unit
}
