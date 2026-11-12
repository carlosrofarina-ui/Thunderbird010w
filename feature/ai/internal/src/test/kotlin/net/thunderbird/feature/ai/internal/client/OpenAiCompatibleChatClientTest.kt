package net.thunderbird.feature.ai.internal.client

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class OpenAiCompatibleChatClientTest {

    private val server = MockWebServer()
    private val testSubject = OpenAiCompatibleChatClient(
        okHttpClient = OkHttpClient(),
        ioDispatcher = Dispatchers.Unconfined,
    )
    private val request = AiTextRequest(instruction = "Summarize", content = "Hello")

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `should emit text pieces and complete on a streamed answer`() = runTest {
        // Arrange
        server.enqueue(
            MockResponse().setBody(
                """
                data: {"choices":[{"delta":{"role":"assistant"}}]}

                : keep-alive comment

                data: {"choices":[{"delta":{"content":"Hel"}}]}

                data: {"choices":[{"delta":{"content":"lo"}}]}

                data: [DONE]

                """.trimIndent(),
            ),
        )

        // Act
        val result = testSubject.streamChat(connection(), request).toList()

        // Assert
        assertThat(result).containsExactly(
            AiTextResult.Delta("Hel"),
            AiTextResult.Delta("lo"),
            AiTextResult.Completed,
        )
    }

    @Test
    fun `should send key, model and texts to the chat completions endpoint`() = runTest {
        // Arrange
        server.enqueue(MockResponse().setBody("data: {\"choices\":[{\"delta\":{\"content\":\"x\"}}]}\n\n"))

        // Act
        testSubject.streamChat(connection(), request).toList()
        val recorded = server.takeRequest()
        val body = recorded.body.readUtf8()

        // Assert
        assertThat(recorded.path).isEqualTo("/v1/chat/completions")
        assertThat(recorded.getHeader("Authorization")).isEqualTo("Bearer test-key")
        assertThat(body).contains("\"model\":\"test/model\"")
        assertThat(body).contains("\"stream\":true")
        assertThat(body).contains("Summarize")
        assertThat(body).contains("Hello")
    }

    @Test
    fun `should fail with Unauthorized when the key is rejected`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))

        val result = testSubject.streamChat(connection(), request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.Unauthorized))
    }

    @Test
    fun `should fail with RateLimited when the provider limits usage`() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))

        val result = testSubject.streamChat(connection(), request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.RateLimited))
    }

    @Test
    fun `should fail with Server on other error answers`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))

        val result = testSubject.streamChat(connection(), request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.Server))
    }

    @Test
    fun `should fail with InvalidResponse when the answer is not understood`() = runTest {
        server.enqueue(MockResponse().setBody("data: not json\n\n"))

        val result = testSubject.streamChat(connection(), request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.InvalidResponse))
    }

    @Test
    fun `should fail with InvalidResponse when the answer has no text`() = runTest {
        server.enqueue(MockResponse().setBody("data: [DONE]\n\n"))

        val result = testSubject.streamChat(connection(), request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.InvalidResponse))
    }

    @Test
    fun `should fail with Network when the provider cannot be reached`() = runTest {
        val connection = connection()
        server.shutdown()

        val result = testSubject.streamChat(connection, request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.Network))
    }

    @Test
    fun `should fail with NotConfigured when the address is not a url`() = runTest {
        val connection = AiConnection(baseUrl = "not a url", model = "test/model", apiKey = "test-key")

        val result = testSubject.streamChat(connection, request).toList()

        assertThat(result).containsExactly(AiTextResult.Failed(AiError.NotConfigured))
    }

    private fun connection() = AiConnection(
        baseUrl = server.url("/v1/").toString(),
        model = "test/model",
        apiKey = "test-key",
    )
}
