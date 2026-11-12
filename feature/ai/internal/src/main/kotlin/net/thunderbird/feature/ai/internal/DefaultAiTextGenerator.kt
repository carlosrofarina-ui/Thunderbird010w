package net.thunderbird.feature.ai.internal

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.client.AiChatClient
import net.thunderbird.feature.ai.internal.client.AiConnection
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository

/**
 * Only sends a request when the assistant is available in this build, the user enabled it and the settings are
 * complete.
 */
internal class DefaultAiTextGenerator(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val chatClient: AiChatClient,
) : AiTextGenerator {

    override fun generate(request: AiTextRequest): Flow<AiTextResult> = flow {
        val settings = settingsRepository.settings.first()
        if (!availability.isAssistantAvailable() || !settings.isEnabled || !settings.isComplete) {
            emit(AiTextResult.Failed(AiError.NotConfigured))
            return@flow
        }

        emitAll(
            chatClient.streamChat(
                connection = AiConnection(
                    baseUrl = settings.baseUrl,
                    model = settings.model,
                    apiKey = settings.apiKey,
                ),
                request = request,
            ),
        )
    }
}
