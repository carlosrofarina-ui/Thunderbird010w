package net.thunderbird.feature.ai.internal

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import net.thunderbird.core.featureflag.FeatureFlagKey
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.FeatureFlagResult
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.ai.AiFeature
import org.junit.Test

class DefaultAiFeatureAvailabilityTest {

    @Test
    fun `assistant should be unavailable when no flag is enabled`() {
        // Arrange
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.isAssistantAvailable()

        // Assert
        assertThat(result).isFalse()
    }

    @Test
    fun `assistant should be available when assistant flag is enabled`() {
        // Arrange
        val testSubject = createTestSubject(GeneratedFeatureFlagKey.AI_ASSISTANT)

        // Act
        val result = testSubject.isAssistantAvailable()

        // Assert
        assertThat(result).isTrue()
    }

    @Test
    fun `feature should be available when assistant and feature flags are enabled`() {
        // Arrange
        val testSubject = createTestSubject(
            GeneratedFeatureFlagKey.AI_ASSISTANT,
            GeneratedFeatureFlagKey.AI_SUMMARIZE,
        )

        // Act
        val result = testSubject.isAvailable(AiFeature.Summarize)

        // Assert
        assertThat(result).isTrue()
    }

    @Test
    fun `auto calendar should be available only with its own flag and the assistant flag`() {
        val withBoth = createTestSubject(
            GeneratedFeatureFlagKey.AI_ASSISTANT,
            GeneratedFeatureFlagKey.AI_CALENDAR_AUTO,
        )
        val onlyAssistant = createTestSubject(GeneratedFeatureFlagKey.AI_ASSISTANT)

        assertThat(withBoth.isAvailable(AiFeature.AutoCalendar)).isTrue()
        assertThat(onlyAssistant.isAvailable(AiFeature.AutoCalendar)).isFalse()
    }

    @Test
    fun `thread summary should be available only with its own flag and the assistant flag`() {
        val withBoth = createTestSubject(
            GeneratedFeatureFlagKey.AI_ASSISTANT,
            GeneratedFeatureFlagKey.AI_THREAD_SUMMARY,
        )
        val onlyAssistant = createTestSubject(GeneratedFeatureFlagKey.AI_ASSISTANT)

        assertThat(withBoth.isAvailable(AiFeature.ThreadSummary)).isTrue()
        assertThat(onlyAssistant.isAvailable(AiFeature.ThreadSummary)).isFalse()
    }

    @Test
    fun `translate should be available only with its own flag and the assistant flag`() {
        val withBoth = createTestSubject(
            GeneratedFeatureFlagKey.AI_ASSISTANT,
            GeneratedFeatureFlagKey.AI_TRANSLATE,
        )
        val onlyAssistant = createTestSubject(GeneratedFeatureFlagKey.AI_ASSISTANT)

        assertThat(withBoth.isAvailable(AiFeature.Translate)).isTrue()
        assertThat(onlyAssistant.isAvailable(AiFeature.Translate)).isFalse()
    }

    @Test
    fun `daily briefing should be available only with its own flag and the assistant flag`() {
        val withBoth = createTestSubject(
            GeneratedFeatureFlagKey.AI_ASSISTANT,
            GeneratedFeatureFlagKey.AI_DAILY_BRIEFING,
        )
        val onlyAssistant = createTestSubject(GeneratedFeatureFlagKey.AI_ASSISTANT)

        assertThat(withBoth.isAvailable(AiFeature.Briefing)).isTrue()
        assertThat(onlyAssistant.isAvailable(AiFeature.Briefing)).isFalse()
    }

    @Test
    fun `quick reply should be available only with its own flag and the assistant flag`() {
        val withBoth = createTestSubject(
            GeneratedFeatureFlagKey.AI_ASSISTANT,
            GeneratedFeatureFlagKey.AI_QUICK_REPLY,
        )
        val onlyAssistant = createTestSubject(GeneratedFeatureFlagKey.AI_ASSISTANT)

        assertThat(withBoth.isAvailable(AiFeature.QuickReply)).isTrue()
        assertThat(onlyAssistant.isAvailable(AiFeature.QuickReply)).isFalse()
    }

    @Test
    fun `feature should be unavailable when assistant flag is disabled`() {
        // Arrange
        val testSubject = createTestSubject(GeneratedFeatureFlagKey.AI_COMPOSE)

        // Act
        val result = testSubject.isAvailable(AiFeature.Compose)

        // Assert
        assertThat(result).isFalse()
    }

    @Test
    fun `feature should be unavailable when only another feature flag is enabled`() {
        // Arrange
        val testSubject = createTestSubject(
            GeneratedFeatureFlagKey.AI_ASSISTANT,
            GeneratedFeatureFlagKey.AI_SUMMARIZE,
        )

        // Act
        val result = testSubject.isAvailable(AiFeature.Compose)

        // Assert
        assertThat(result).isFalse()
    }

    @Test
    fun `messaging should be available only with its own flag and the assistant flag`() {
        val withBoth = createTestSubject(
            GeneratedFeatureFlagKey.AI_ASSISTANT,
            GeneratedFeatureFlagKey.AI_MESSAGING,
        )
        val onlyAssistant = createTestSubject(GeneratedFeatureFlagKey.AI_ASSISTANT)

        assertThat(withBoth.isAvailable(AiFeature.Messaging)).isTrue()
        assertThat(onlyAssistant.isAvailable(AiFeature.Messaging)).isFalse()
    }

    private fun createTestSubject(vararg enabledFlags: FeatureFlagKey): DefaultAiFeatureAvailability {
        return DefaultAiFeatureAvailability(
            featureFlagProvider = FakeFeatureFlagProvider(enabledFlags.toSet()),
        )
    }
}

private class FakeFeatureFlagProvider(
    private val enabledFlags: Set<FeatureFlagKey>,
) : FeatureFlagProvider {
    override fun provide(key: FeatureFlagKey): FeatureFlagResult {
        return if (key in enabledFlags) FeatureFlagResult.Enabled else FeatureFlagResult.Disabled
    }
}
