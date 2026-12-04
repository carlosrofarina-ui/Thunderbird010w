package net.thunderbird.feature.ai.internal

import net.thunderbird.core.featureflag.FeatureFlagKey
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability

internal class DefaultAiFeatureAvailability(
    private val featureFlagProvider: FeatureFlagProvider,
) : AiFeatureAvailability {

    override fun isAssistantAvailable(): Boolean {
        return featureFlagProvider.provide(GeneratedFeatureFlagKey.AI_ASSISTANT).isEnabled()
    }

    override fun isAvailable(feature: AiFeature): Boolean {
        return isAssistantAvailable() && featureFlagProvider.provide(feature.flagKey).isEnabled()
    }

    private val AiFeature.flagKey: FeatureFlagKey
        get() = when (this) {
            AiFeature.Summarize -> GeneratedFeatureFlagKey.AI_SUMMARIZE
            AiFeature.ThreadSummary -> GeneratedFeatureFlagKey.AI_THREAD_SUMMARY
            AiFeature.Compose -> GeneratedFeatureFlagKey.AI_COMPOSE
            AiFeature.CalendarEvent -> GeneratedFeatureFlagKey.AI_CALENDAR_EVENT
            AiFeature.AutoCalendar -> GeneratedFeatureFlagKey.AI_CALENDAR_AUTO
            AiFeature.Translate -> GeneratedFeatureFlagKey.AI_TRANSLATE
            AiFeature.Messaging -> GeneratedFeatureFlagKey.AI_MESSAGING
            AiFeature.QuickReply -> GeneratedFeatureFlagKey.AI_QUICK_REPLY
            AiFeature.Tasks -> GeneratedFeatureFlagKey.AI_TASKS
            AiFeature.Briefing -> GeneratedFeatureFlagKey.AI_DAILY_BRIEFING
            AiFeature.Usage -> GeneratedFeatureFlagKey.AI_USAGE
            AiFeature.Search -> GeneratedFeatureFlagKey.AI_SEARCH
            AiFeature.Rules -> GeneratedFeatureFlagKey.AI_RULES
            AiFeature.Attachment -> GeneratedFeatureFlagKey.AI_ATTACHMENTS
            AiFeature.Voice -> GeneratedFeatureFlagKey.AI_VOICE
            AiFeature.Focus -> GeneratedFeatureFlagKey.FOCUS_MODE
        }
}
