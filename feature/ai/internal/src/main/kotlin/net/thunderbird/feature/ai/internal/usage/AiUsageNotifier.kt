package net.thunderbird.feature.ai.internal.usage

/**
 * Tells the user once a month that the AI spending reached 80% of the cap.
 */
internal fun interface AiUsageNotifier {
    fun notifyWarning(totalUsd: Double, limitUsd: Double)
}

internal object NoOpAiUsageNotifier : AiUsageNotifier {
    override fun notifyWarning(totalUsd: Double, limitUsd: Double) = Unit
}
