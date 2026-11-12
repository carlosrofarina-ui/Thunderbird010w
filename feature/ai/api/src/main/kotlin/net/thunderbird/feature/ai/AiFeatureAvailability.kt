package net.thunderbird.feature.ai

/**
 * Tells whether the AI assistant and the features built on top of it are available in this build.
 *
 * Callers must check this before showing any AI entry point.
 */
interface AiFeatureAvailability {
    /**
     * Whether the AI assistant as a whole is available.
     */
    fun isAssistantAvailable(): Boolean

    /**
     * Whether [feature] is available. Always `false` when the assistant itself is not available.
     */
    fun isAvailable(feature: AiFeature): Boolean
}
