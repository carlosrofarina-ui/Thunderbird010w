package net.thunderbird.feature.ai.internal.focus

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.rule.FakeRuleAiTextGenerator
import net.thunderbird.feature.ai.internal.rule.FakeRuleConsentRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings

class DefaultFocusUrgencyClassifierTest {

    private val configured = AiSettings(
        isEnabled = true,
        baseUrl = "https://openrouter.ai/api/v1",
        model = "openrouter/auto",
        apiKey = "key",
    )

    @Test
    fun `should read yes as urgent and anything else as not urgent`() = runTest {
        assertThat(classify("YES")).isTrue()
        assertThat(classify(" yes, now")).isTrue()
        assertThat(classify("NO")).isFalse()
        assertThat(classify("talvez")).isFalse()
    }

    @Test
    fun `should not call the provider without consent`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Delta("YES"), AiTextResult.Completed))

        assertThat(subject(generator, consent = false).isUrgent("acc", "A", "a@b.com", "Oi", "x")).isFalse()
        assertThat(generator.requests).isEmpty()
    }

    @Test
    fun `should not call the provider when the feature is off or the key is missing`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Delta("YES"), AiTextResult.Completed))

        assertThat(subject(generator, available = false).isUrgent("acc", "A", "a@b.com", "Oi", "x")).isFalse()
        val noKey = subject(generator, settings = configured.copy(apiKey = ""))
        assertThat(noKey.isUrgent("acc", "A", "a@b.com", "Oi", "x")).isFalse()
        assertThat(generator.requests).isEmpty()
    }

    @Test
    fun `should be not urgent when the provider fails or the cap is reached`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Failed(AiError.MonthlyLimitReached)))

        assertThat(subject(generator).isUrgent("acc", "A", "a@b.com", "Oi", "x")).isFalse()
    }

    @Test
    fun `should send only sender subject and a short snippet with the focus purpose`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Delta("NO"), AiTextResult.Completed))

        subject(generator).isUrgent("acc", "Ana", "ana@x.com", "Prazo hoje", "b".repeat(2000))

        val request = generator.requests.single()
        assertThat(request.purpose).isEqualTo(AiPurpose.Focus)
        assertThat(request.instruction.contains("ana@x.com")).isTrue()
        assertThat(request.instruction.contains("Prazo hoje")).isTrue()
        assertThat(request.instruction.contains("b".repeat(FocusUrgencyPrompt.SNIPPET_LIMIT))).isTrue()
        assertThat(request.instruction.contains("b".repeat(FocusUrgencyPrompt.SNIPPET_LIMIT + 1))).isFalse()
    }

    private suspend fun classify(answer: String): Boolean = subject(
        FakeRuleAiTextGenerator(listOf(AiTextResult.Delta(answer), AiTextResult.Completed)),
    ).isUrgent("acc", "A", "a@b.com", "Oi", "x")

    private fun subject(
        generator: FakeRuleAiTextGenerator,
        consent: Boolean = true,
        available: Boolean = true,
        settings: AiSettings = configured,
    ) = DefaultFocusUrgencyClassifier(
        availability = FakeAiFeatureAvailability(isAvailable = available),
        settingsRepository = FakeAiSettingsRepository(settings),
        consentRepository = FakeRuleConsentRepository(granted = consent),
        textGenerator = generator,
    )
}
