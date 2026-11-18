package net.thunderbird.feature.ai.internal.client

import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Client for providers that implement the OpenAI chat completions API with server-sent events streaming, e.g.
 * OpenRouter.
 *
 * Neither the API key nor any request or response text is logged.
 */
internal class OpenAiCompatibleChatClient(
    private val okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher,
) : AiChatClient {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    override fun streamChat(connection: AiConnection, request: AiTextRequest): Flow<AiTextResult> = flow {
        val httpRequest = try {
            buildRequest(connection, request)
        } catch (_: IllegalArgumentException) {
            emit(AiTextResult.Failed(AiError.NotConfigured))
            return@flow
        }

        val call = okHttpClient.newCall(httpRequest)
        val cancellationHandle = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response -> emitResponse(response) }
        } catch (_: IOException) {
            emit(AiTextResult.Failed(AiError.Network))
        } finally {
            cancellationHandle.dispose()
        }
    }.flowOn(ioDispatcher)

    private fun buildRequest(connection: AiConnection, request: AiTextRequest): Request {
        val messages = buildList {
            add(ChatMessage(role = "system", content = request.instruction))
            request.content?.let { add(ChatMessage(role = "user", content = it)) }
        }
        val body = json.encodeToString(
            ChatRequest.serializer(),
            ChatRequest(model = connection.model, messages = messages, stream = true),
        )

        return Request.Builder()
            .url(connection.baseUrl.trimEnd('/') + CHAT_COMPLETIONS_PATH)
            .header("Authorization", "Bearer ${connection.apiKey}")
            .header("Accept", "text/event-stream")
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private suspend fun FlowCollector<AiTextResult>.emitResponse(response: Response) {
        if (!response.isSuccessful) {
            emit(AiTextResult.Failed(response.code.toAiError()))
            return
        }

        val source = response.body.source()
        // Server-sent events: only "data:" lines carry chunks, and the stream ends at "[DONE]" or EOF.
        val events = generateSequence { source.readUtf8Line() }
            .filter { it.startsWith(DATA_PREFIX) }
            .map { it.removePrefix(DATA_PREFIX).trim() }
            .takeWhile { it != DONE_MARKER }

        var receivedText = false
        for (data in events) {
            val text = try {
                json.decodeFromString(ChatChunk.serializer(), data).choices.firstOrNull()?.delta?.content
            } catch (_: SerializationException) {
                emit(AiTextResult.Failed(AiError.InvalidResponse))
                return
            }
            if (!text.isNullOrEmpty()) {
                receivedText = true
                emit(AiTextResult.Delta(text))
            }
        }

        emit(if (receivedText) AiTextResult.Completed else AiTextResult.Failed(AiError.InvalidResponse))
    }

    private fun Int.toAiError(): AiError = when (this) {
        HTTP_UNAUTHORIZED, HTTP_FORBIDDEN -> AiError.Unauthorized
        HTTP_PAYMENT_REQUIRED, HTTP_TOO_MANY_REQUESTS -> AiError.RateLimited
        else -> AiError.Server
    }

    @Serializable
    private data class ChatRequest(
        val model: String,
        val messages: List<ChatMessage>,
        val stream: Boolean,
    )

    @Serializable
    private data class ChatMessage(
        val role: String,
        val content: String,
    )

    @Serializable
    private data class ChatChunk(
        val choices: List<ChatChoice> = emptyList(),
    )

    @Serializable
    private data class ChatChoice(
        @SerialName("delta") val delta: ChatDelta? = null,
    )

    @Serializable
    private data class ChatDelta(
        val content: String? = null,
    )

    private companion object {
        const val CHAT_COMPLETIONS_PATH = "/chat/completions"
        const val DATA_PREFIX = "data:"
        const val DONE_MARKER = "[DONE]"
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_PAYMENT_REQUIRED = 402
        const val HTTP_FORBIDDEN = 403
        const val HTTP_TOO_MANY_REQUESTS = 429
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
