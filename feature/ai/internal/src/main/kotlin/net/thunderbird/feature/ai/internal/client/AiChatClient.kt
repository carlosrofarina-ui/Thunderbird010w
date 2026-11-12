package net.thunderbird.feature.ai.internal.client

import kotlinx.coroutines.flow.Flow
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult

internal data class AiConnection(
    val baseUrl: String,
    val model: String,
    val apiKey: String,
)

/**
 * Talks to a chat completion endpoint using the given [AiConnection].
 */
internal interface AiChatClient {
    fun streamChat(connection: AiConnection, request: AiTextRequest): Flow<AiTextResult>
}
