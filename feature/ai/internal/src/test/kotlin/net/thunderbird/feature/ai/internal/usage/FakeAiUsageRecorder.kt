package net.thunderbird.feature.ai.internal.usage

import net.thunderbird.feature.ai.AiPurpose

internal class FakeAiUsageRecorder : AiUsageRecorder {
    val calls = mutableListOf<RecordedCall>()

    override suspend fun record(
        purpose: AiPurpose,
        model: String,
        promptText: String,
        completionText: String,
        usage: AiProviderUsage?,
    ) {
        calls.add(RecordedCall(purpose, model, promptText, completionText, usage))
    }

    internal data class RecordedCall(
        val purpose: AiPurpose,
        val model: String,
        val promptText: String,
        val completionText: String,
        val usage: AiProviderUsage?,
    )
}
