package net.thunderbird.feature.ai.internal.usage

import assertk.assertThat
import assertk.assertions.isCloseTo
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiPurpose
import org.junit.Test

class DefaultAiUsageRecorderTest {

    private val repository = FakeAiUsageRepository()
    private val clock = 1_700_000_000_000L

    @Test
    fun `should record nothing when the feature is off`() = runTest {
        val testSubject = createTestSubject(isEnabled = false)

        testSubject.record(AiPurpose.Summary, "test/model", "prompt", "answer", null)

        assertThat(repository.entries).isEmpty()
    }

    @Test
    fun `should use the provider cost when it is present`() = runTest {
        val testSubject = createTestSubject()

        testSubject.record(
            purpose = AiPurpose.Tasks,
            model = "openai/gpt-4o",
            promptText = "prompt",
            completionText = "answer",
            usage = AiProviderUsage(promptTokens = 100, completionTokens = 50, costUsd = 0.00042),
        )

        val entry = repository.entries.single()
        assertThat(entry.purpose).isEqualTo(AiPurpose.Tasks)
        assertThat(entry.model).isEqualTo("openai/gpt-4o")
        assertThat(entry.inputTokens).isEqualTo(100)
        assertThat(entry.outputTokens).isEqualTo(50)
        assertThat(entry.costUsd).isCloseTo(0.00042, 0.0000001)
        assertThat(entry.estimated).isFalse()
        assertThat(entry.timestampMillis).isEqualTo(clock)
    }

    @Test
    fun `should estimate the tokens and the cost when the provider says nothing`() = runTest {
        val testSubject = createTestSubject()

        testSubject.record(
            purpose = AiPurpose.Summary,
            model = "some/unknown-model",
            promptText = "12345678",
            completionText = "1234",
            usage = null,
        )

        val entry = repository.entries.single()
        assertThat(entry.inputTokens).isEqualTo(2)
        assertThat(entry.outputTokens).isEqualTo(1)
        assertThat(entry.costUsd).isCloseTo(0.000005, 0.0000001)
        assertThat(entry.estimated).isTrue()
    }

    private fun createTestSubject(isEnabled: Boolean = true) = DefaultAiUsageRecorder(
        repository = repository,
        priceTable = AiPriceTable(),
        isEnabled = { isEnabled },
        clock = { clock },
    )
}

internal class FakeAiUsageRepository : AiUsageRepository {
    val entries = mutableListOf<AiUsageEntry>()
    var totalsOverride: AiUsageTotals? = null
    var failure: Throwable? = null
    private var warnedMonth: String? = null

    override suspend fun record(entry: AiUsageEntry) {
        entries.add(entry)
    }

    override suspend fun totals(nowMillis: Long, zoneId: java.time.ZoneId): AiUsageTotals {
        failure?.let { throw it }
        return totalsOverride ?: AiUsageTotals(totalUsd = entries.sumOf { it.costUsd })
    }

    override suspend fun clear() {
        entries.clear()
    }

    override suspend fun warnedMonth(): String? = warnedMonth

    override suspend fun markWarnedMonth(month: String) {
        warnedMonth = month
    }
}
