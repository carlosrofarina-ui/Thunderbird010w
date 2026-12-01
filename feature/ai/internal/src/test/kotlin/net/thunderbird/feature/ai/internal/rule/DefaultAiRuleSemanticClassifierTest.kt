package net.thunderbird.feature.ai.internal.rule

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings

class DefaultAiRuleSemanticClassifierTest {

    private val configured = AiSettings(
        isEnabled = true,
        baseUrl = "https://openrouter.ai/api/v1",
        model = "openrouter/auto",
        apiKey = "key",
    )

    @Test
    fun `should not call the provider without consent`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Delta("YES"), AiTextResult.Completed))
        val testSubject = createTestSubject(generator = generator, consent = false)

        assertThat(testSubject.matches("acc", "boleto", "Loja", "x@loja.com", "Boleto", "texto")).isNull()
        assertThat(generator.requests).isEmpty()
    }

    @Test
    fun `should not call the provider when the feature is off`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Delta("YES"), AiTextResult.Completed))
        val testSubject = createTestSubject(generator = generator, available = false)

        assertThat(testSubject.matches("acc", "boleto", "Loja", "x@loja.com", "Boleto", "texto")).isNull()
        assertThat(generator.requests).isEmpty()
    }

    @Test
    fun `should read yes and no answers`() = runTest {
        assertThat(classify("YES")).isEqualTo(true)
        assertThat(classify("no")).isEqualTo(false)
        assertThat(classify("Sim")).isNull()
    }

    @Test
    fun `should send only the header data and a short snippet`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Delta("YES"), AiTextResult.Completed))
        val testSubject = createTestSubject(generator = generator)

        testSubject.matches("acc", "nota fiscal", "Loja", "x@loja.com", "Sua nota", "a".repeat(2000))

        val instruction = generator.requests.single().instruction
        assertThat(instruction.contains("x@loja.com")).isTrue()
        assertThat(instruction.contains("Sua nota")).isTrue()
        assertThat(instruction.contains("a".repeat(AiRulePrompt.SNIPPET_LIMIT))).isTrue()
        assertThat(instruction.contains("a".repeat(AiRulePrompt.SNIPPET_LIMIT + 1))).isFalse()
    }

    @Test
    fun `should return null when the provider fails`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Failed(AiError.Network)))
        val testSubject = createTestSubject(generator = generator)

        assertThat(testSubject.matches("acc", "boleto", "Loja", "x@loja.com", "Boleto", "texto")).isNull()
    }

    private suspend fun classify(answer: String): Boolean? {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Delta(answer), AiTextResult.Completed))
        return createTestSubject(generator = generator)
            .matches("acc", "boleto", "Loja", "x@loja.com", "Boleto", "texto")
    }

    private fun createTestSubject(
        generator: FakeRuleAiTextGenerator,
        consent: Boolean = true,
        available: Boolean = true,
    ): DefaultAiRuleSemanticClassifier = DefaultAiRuleSemanticClassifier(
        availability = FakeAiFeatureAvailability(isAvailable = available),
        settingsRepository = FakeAiSettingsRepository(configured),
        consentRepository = FakeRuleConsentRepository(granted = consent),
        textGenerator = generator,
    )
}
