package net.thunderbird.feature.ai.internal.telegram

import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class TelegramBotClientTest {

    private val server = MockWebServer()

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `send message should return the telegram message id`() = runTest {
        // Arrange
        server.enqueue(json("""{"ok":true,"result":{"message_id":42}}"""))
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.sendMessage("test-token", "test-chat", "hello")

        // Assert
        assertThat(result).isEqualTo(TelegramClientResult.Success(42L))
        val request = server.takeRequest()
        assertThat(request.path).isEqualTo("/bottest-token/sendMessage")
        assertThat(request.body.readUtf8()).contains("chat_id=test-chat")
    }

    @Test
    fun `get updates should parse a reply to a forwarded message`() = runTest {
        // Arrange
        server.enqueue(
            json(
                """{"ok":true,"result":[{"update_id":10,"message":{"message_id":5,"text":"my answer",""" +
                    """"reply_to_message":{"message_id":42}}}]}""",
            ),
        )
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.getUpdates("test-token", offset = 10)

        // Assert
        assertThat(result).isEqualTo(
            TelegramClientResult.Success(
                listOf(
                    TelegramIncomingMessage(
                        updateId = 10,
                        messageId = 5,
                        replyToMessageId = 42,
                        text = "my answer",
                    ),
                ),
            ),
        )
        assertThat(server.takeRequest().path).isEqualTo("/bottest-token/getUpdates?offset=10&timeout=0")
    }

    @Test
    fun `unauthorized answer should map to unauthorized`() = runTest {
        // Arrange
        server.enqueue(MockResponse().setResponseCode(401))
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.sendMessage("test-token", "test-chat", "hello")

        // Assert
        assertThat(result).isEqualTo(TelegramClientResult.Failure(net.thunderbird.feature.ai.telegram.TelegramFailure.Unauthorized))
    }

    @Test
    fun `too many requests should map to rate limited`() = runTest {
        // Arrange
        server.enqueue(MockResponse().setResponseCode(429))
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.sendMessage("test-token", "test-chat", "hello")

        // Assert
        assertThat(result).isEqualTo(TelegramClientResult.Failure(net.thunderbird.feature.ai.telegram.TelegramFailure.RateLimited))
    }

    @Test
    fun `unreachable server should map to network`() = runTest {
        // Arrange
        server.shutdown()
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.sendMessage("test-token", "test-chat", "hello")

        // Assert
        assertThat(result).isEqualTo(TelegramClientResult.Failure(net.thunderbird.feature.ai.telegram.TelegramFailure.Network))
    }

    @Test
    fun `invalid json should map to invalid response`() = runTest {
        // Arrange
        server.enqueue(json("""not json"""))
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.sendMessage("test-token", "test-chat", "hello")

        // Assert
        assertThat(result).isEqualTo(TelegramClientResult.Failure(net.thunderbird.feature.ai.telegram.TelegramFailure.InvalidResponse))
    }

    @Test
    fun `get updates should keep only messages with a derived reply`() = runTest {
        // Arrange
        server.enqueue(
            json(
                """{"ok":true,"result":[{"update_id":1,"message":{"message_id":5,"text":"no reply"}},""" +
                    """{"update_id":2,"edited_message":{"message_id":6,"text":"ignored"}}]}""",
            ),
        )
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.getUpdates("test-token", offset = 0)

        // Assert
        assertThat(result).isEqualTo(TelegramClientResult.Success(emptyList<TelegramIncomingMessage>()))
        assertThat(server.takeRequest().path).isEqualTo("/bottest-token/getUpdates?offset=0&timeout=0")
    }

    private fun createTestSubject() = TelegramBotClient(
        okHttpClient = okhttp3.OkHttpClient(),
        ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
        baseUrl = server.url("/").toString(),
    )

    private fun json(body: String) = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)
}
