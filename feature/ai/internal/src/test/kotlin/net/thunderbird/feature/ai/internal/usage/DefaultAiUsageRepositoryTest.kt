package net.thunderbird.feature.ai.internal.usage

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isCloseTo
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiPurpose
import org.junit.Test

class DefaultAiUsageRepositoryTest {

    private val configStore = FakeAiUsageConfigStore()
    private val testSubject = DefaultAiUsageRepository(configStore)
    private val zone: ZoneId = ZoneOffset.UTC

    @Test
    fun `should sum the cost of the current month only`() = runTest {
        testSubject.record(entry("2026-12-01T10:00:00Z", AiPurpose.Summary, 0.10))
        testSubject.record(entry("2026-12-01T12:00:00Z", AiPurpose.Tasks, 0.20))
        testSubject.record(entry("2026-11-30T23:00:00Z", AiPurpose.Summary, 5.00))

        val totals = testSubject.totals(nowMillis = millis("2026-12-15T00:00:00Z"), zoneId = zone)

        assertThat(totals.totalUsd).isCloseTo(0.30, 0.000001)
        assertThat(totals.byPurpose).containsExactly(
            AiUsagePurposeTotal(AiPurpose.Tasks, 0.20, 1),
            AiUsagePurposeTotal(AiPurpose.Summary, 0.10, 1),
        )
    }

    @Test
    fun `should group the cost by day`() = runTest {
        testSubject.record(entry("2026-12-01T10:00:00Z", AiPurpose.Summary, 0.10))
        testSubject.record(entry("2026-12-01T11:00:00Z", AiPurpose.Tasks, 0.20))
        testSubject.record(entry("2026-12-02T10:00:00Z", AiPurpose.Compose, 0.40))

        val totals = testSubject.totals(nowMillis = millis("2026-12-15T00:00:00Z"), zoneId = zone)

        assertThat(totals.byDay.map { it.epochDay }).containsExactly(20_789L, 20_788L)
        assertThat(totals.byDay[0].costUsd).isCloseTo(0.40, 0.000001)
        assertThat(totals.byDay[1].costUsd).isCloseTo(0.30, 0.000001)
    }

    @Test
    fun `should ignore a corrupted history`() = runTest {
        configStore.update { AiUsageConfig(recordsJson = "not json") }

        val totals = testSubject.totals(nowMillis = millis("2026-12-15T00:00:00Z"), zoneId = zone)

        assertThat(totals.totalUsd).isEqualTo(0.0)
        assertThat(totals.byPurpose).isEmpty()
    }

    @Test
    fun `should clear the history but keep the warning month`() = runTest {
        testSubject.record(entry("2026-12-01T10:00:00Z", AiPurpose.Summary, 0.10))
        testSubject.markWarnedMonth("2026-12")

        testSubject.clear()

        assertThat(testSubject.totals(millis("2026-12-15T00:00:00Z"), zone).totalUsd).isEqualTo(0.0)
        assertThat(testSubject.warnedMonth()).isEqualTo("2026-12")
    }

    @Test
    fun `should keep only the newest entries`() = runTest {
        repeat(2_005) { index ->
            testSubject.record(entry("2026-12-01T10:00:00Z", AiPurpose.Summary, index.toDouble()))
        }

        val totals = testSubject.totals(millis("2026-12-15T00:00:00Z"), zone)

        assertThat(totals.byPurpose.single().calls).isEqualTo(2_000)
    }

    private fun entry(timestamp: String, purpose: AiPurpose, cost: Double) = AiUsageEntry(
        timestampMillis = millis(timestamp),
        purpose = purpose,
        model = "test/model",
        inputTokens = 10,
        outputTokens = 20,
        costUsd = cost,
        estimated = false,
    )

    private fun millis(timestamp: String): Long = java.time.Instant.parse(timestamp).toEpochMilli()
}

internal class FakeAiUsageConfigStore(
    initial: AiUsageConfig = AiUsageConfig(),
) : AiUsageConfigStore {
    private val state = MutableStateFlow(initial)

    override val config: Flow<AiUsageConfig> = state

    override suspend fun update(transform: (AiUsageConfig?) -> AiUsageConfig) {
        state.value = transform(state.value)
    }

    override suspend fun clear() {
        state.value = AiUsageConfig()
    }
}
