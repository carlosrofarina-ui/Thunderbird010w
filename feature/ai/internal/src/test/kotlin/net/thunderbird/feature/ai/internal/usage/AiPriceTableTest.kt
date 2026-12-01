package net.thunderbird.feature.ai.internal.usage

import assertk.assertThat
import assertk.assertions.isCloseTo
import assertk.assertions.isEqualTo
import org.junit.Test

class AiPriceTableTest {

    private val testSubject = AiPriceTable()

    @Test
    fun `should match the most specific known model`() {
        assertThat(testSubject.priceFor("openai/gpt-4o-mini")).isEqualTo(
            AiPrice("openai/gpt-4o-mini", inputPerMillion = 0.15, outputPerMillion = 0.60),
        )
        assertThat(testSubject.priceFor("openai/gpt-4o-2024-08-06")).isEqualTo(
            AiPrice("openai/gpt-4o", inputPerMillion = 2.50, outputPerMillion = 10.00),
        )
    }

    @Test
    fun `should use the fallback for an unknown model`() {
        assertThat(testSubject.priceFor("some/unknown-model")).isEqualTo(AiPriceTable.FALLBACK)
    }

    @Test
    fun `should estimate the cost from the tokens`() {
        val cost = testSubject.estimateCostUsd(
            model = "openai/gpt-4o-mini",
            inputTokens = 1_000_000,
            outputTokens = 1_000_000,
        )

        assertThat(cost).isCloseTo(0.75, 0.000001)
    }

    @Test
    fun `should cost nothing when there are no tokens`() {
        assertThat(testSubject.estimateCostUsd("openai/gpt-4o", 0, 0)).isCloseTo(0.0, 0.000001)
    }
}
