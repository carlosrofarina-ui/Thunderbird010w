package net.thunderbird.feature.ai.internal.telegram

import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import net.thunderbird.feature.ai.telegram.TelegramFailure
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** A message the user sent in the chat, possibly as a reply to a forwarded message. */
internal data class TelegramIncomingMessage(
    val updateId: Long,
    val messageId: Long,
    val replyToMessageId: Long?,
    val text: String?,
)

internal sealed interface TelegramClientResult<out T> {
    data class Success<T>(val value: T) : TelegramClientResult<T>
    data class Failure(val reason: TelegramFailure) : TelegramClientResult<Nothing>
}

/**
 * Talks to the Telegram Bot API. Neither the bot token nor any message text is logged.
 */
internal interface TelegramClient {
    suspend fun sendMessage(botToken: String, chatId: String, text: String): TelegramClientResult<Long>

    suspend fun getUpdates(botToken: String, offset: Long): TelegramClientResult<List<TelegramIncomingMessage>>
}

internal class TelegramBotClient(
    private val okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher,
    private val baseUrl: String = DEFAULT_BASE_URL,
) : TelegramClient {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    override suspend fun sendMessage(
        botToken: String,
        chatId: String,
        text: String,
    ): TelegramClientResult<Long> = withContext(ioDispatcher) {
        val request = try {
            Request.Builder()
                .url(botUrl(botToken, SEND_MESSAGE_PATH))
                .post(
                    FormBody.Builder()
                        .add("chat_id", chatId)
                        .add("text", text)
                        .build(),
                )
                .build()
        } catch (_: IllegalArgumentException) {
            return@withContext TelegramClientResult.Failure(TelegramFailure.InvalidResponse)
        }

        execute(request) { body ->
            val response = json.decodeFromString(SendMessageResponse.serializer(), body)
            val messageId = response.result?.messageId
            if (response.ok && messageId != null) {
                TelegramClientResult.Success(messageId)
            } else {
                TelegramClientResult.Failure(TelegramFailure.InvalidResponse)
            }
        }
    }

    override suspend fun getUpdates(
        botToken: String,
        offset: Long,
    ): TelegramClientResult<List<TelegramIncomingMessage>> = withContext(ioDispatcher) {
        val request = try {
            Request.Builder()
                .url("${botUrl(botToken, GET_UPDATES_PATH)}?offset=$offset&timeout=0")
                .get()
                .build()
        } catch (_: IllegalArgumentException) {
            return@withContext TelegramClientResult.Failure(TelegramFailure.InvalidResponse)
        }

        execute(request) { body ->
            val response = json.decodeFromString(GetUpdatesResponse.serializer(), body)
            if (!response.ok) {
                TelegramClientResult.Failure(TelegramFailure.InvalidResponse)
            } else {
                // Every update is returned, even without a message, so the caller can advance the offset past it.
                TelegramClientResult.Success(response.result.map(UpdateDto::toIncomingMessage))
            }
        }
    }

    private fun botUrl(botToken: String, path: String): String {
        return baseUrl.trimEnd('/') + BOT_PATH_PREFIX + botToken.trim() + path
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private inline fun <T> execute(
        request: Request,
        parse: (String) -> TelegramClientResult<T>,
    ): TelegramClientResult<T> {
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return TelegramClientResult.Failure(response.code.toFailure())
                }
                val body = response.body.string()
                try {
                    parse(body)
                } catch (_: SerializationException) {
                    TelegramClientResult.Failure(TelegramFailure.InvalidResponse)
                } catch (_: IllegalArgumentException) {
                    TelegramClientResult.Failure(TelegramFailure.InvalidResponse)
                }
            }
        } catch (_: IOException) {
            TelegramClientResult.Failure(TelegramFailure.Network)
        }
    }

    private fun Int.toFailure(): TelegramFailure = when (this) {
        HTTP_UNAUTHORIZED, HTTP_FORBIDDEN -> TelegramFailure.Unauthorized
        HTTP_TOO_MANY_REQUESTS -> TelegramFailure.RateLimited
        else -> TelegramFailure.Server
    }

    @Serializable
    private data class SendMessageResponse(
        val ok: Boolean = false,
        val result: SentMessage? = null,
    )

    @Serializable
    private data class SentMessage(
        @SerialName("message_id") val messageId: Long? = null,
    )

    @Serializable
    private data class GetUpdatesResponse(
        val ok: Boolean = false,
        val result: List<UpdateDto> = emptyList(),
    )

    @Serializable
    private data class UpdateDto(
        @SerialName("update_id") val updateId: Long = 0,
        val message: IncomingMessageDto? = null,
    ) {
        fun toIncomingMessage(): TelegramIncomingMessage = TelegramIncomingMessage(
            updateId = updateId,
            messageId = message?.messageId ?: 0L,
            replyToMessageId = message?.replyToMessage?.messageId,
            text = message?.text,
        )
    }

    @Serializable
    private data class IncomingMessageDto(
        @SerialName("message_id") val messageId: Long = 0,
        val text: String? = null,
        @SerialName("reply_to_message") val replyToMessage: ReplyMessageDto? = null,
    )

    @Serializable
    private data class ReplyMessageDto(
        @SerialName("message_id") val messageId: Long = 0,
    )

    private companion object {
        const val DEFAULT_BASE_URL = "https://api.telegram.org"
        const val BOT_PATH_PREFIX = "/bot"
        const val SEND_MESSAGE_PATH = "/sendMessage"
        const val GET_UPDATES_PATH = "/getUpdates"
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_TOO_MANY_REQUESTS = 429
    }
}
