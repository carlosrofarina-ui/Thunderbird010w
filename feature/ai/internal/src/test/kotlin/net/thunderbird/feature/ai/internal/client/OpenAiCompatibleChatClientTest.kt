package net.thunderbird.feature.ai.internal.client

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.usage.AiProviderUsage
import net.thunderbird.feature.ai.internal.usage.AiUsageRecorder
import net.thunderbird.feature.ai.internal.usage.FakeAiUsageRecorder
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

    @Test
    fun `should ask the provider to include the usage in the stream`() = runTest {
        server.enqueue(MockResponse().setBody("data: {\"choices\":[{\"delta\":{\"content\":\"x\"}}]}\n\n"))

        testSubject.streamChat(connection(), request).toList()
        val body = server.takeRequest().body.readUtf8()

        assertThat(body).contains("\"usage\":{\"include\":true}")
        assertThat(body).contains("\"stream_options\":{\"include_usage\":true}")
    }

    @Test
    fun `should record the usage the provider sent`() = runTest {
        val recorder = FakeAiUsageRecorder()
        val testSubject = clientWith(recorder)
        server.enqueue(
            MockResponse().setBody(
                """
                data: {"choices":[{"delta":{"content":"Hi"}}]}

                data: {"choices":[],"usage":{"prompt_tokens":11,"completion_tokens":7,"cost":0.00042}}

                data: [DONE]

                """.trimIndent(),
            ),
        )
        val request = request.copy(purpose = AiPurpose.Summary)

        testSubject.streamChat(connection(), request).toList()

        val call = recorder.calls.single()
        assertThat(call.purpose).isEqualTo(AiPurpose.Summary)
        assertThat(call.model).isEqualTo("test/model")
        assertThat(call.completionText).isEqualTo("Hi")
        assertThat(call.usage).isEqualTo(AiProviderUsage(promptTokens = 11, completionTokens = 7, costUsd = 0.00042))
    }

    @Test
    fun `should record an empty provider usage when the stream has none`() = runTest {
        val recorder = FakeAiUsageRecorder()
        val testSubject = clientWith(recorder)
        server.enqueue(MockResponse().setBody("data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}\n\n"))

        testSubject.streamChat(connection(), request).toList()

        assertThat(recorder.calls.single().usage).isEqualTo(AiProviderUsage())
    }

    @Test
    fun `should record nothing when the call fails`() = runTest {
        val recorder = FakeAiUsageRecorder()
        val testSubject = clientWith(recorder)
        server.enqueue(MockResponse().setResponseCode(401))

        testSubject.streamChat(connection(), request).toList()

        assertThat(recorder.calls).isEmpty()
    }

    private fun clientWith(recorder: AiUsageRecorder) = OpenAiCompatibleChatClient(
        okHttpClient = OkHttpClient(),
        ioDispatcher = Dispatchers.Unconfined,
        usageRecorder = recorder,
    )

    private fun connection() = AiConnection(
        baseUrl = server.url("/v1/").toString(),
        model = "test/model",
        apiKey = "test-key",
    )
}
