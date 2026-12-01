package net.thunderbird.feature.ai.internal.thread

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import net.thunderbird.feature.ai.AiThreadMessage
import org.junit.Test

class AiThreadSummaryCacheTest {

    private val summary = ParsedThreadSummary(summary = "Tudo certo.", decisions = "", pending = "", owners = "")
    private val messages = listOf(
        AiThreadMessage(sender = "Ana", date = 1_000L, subject = "Projeto", text = "Primeira"),
        AiThreadMessage(sender = "Bruno", date = 2_000L, subject = "Re: Projeto", text = "Segunda"),
    )

    @Test
    fun `should miss when nothing was stored for the conversation`() {
        val testSubject = InMemoryAiThreadSummaryCache()

        val result = testSubject.get("thread-1", fingerprintOf(messages))

        assertThat(result).isNull()
    }

    @Test
    fun `should return the stored summary when the conversation is unchanged`() {
        val testSubject = InMemoryAiThreadSummaryCache()
        val fingerprint = fingerprintOf(messages)
        testSubject.put("thread-1", fingerprint, summary)

        val result = testSubject.get("thread-1", fingerprint)

        assertThat(result).isNotNull().isEqualTo(summary)
    }

    @Test
    fun `should invalidate the summary when a new message arrives`() {
        val testSubject = InMemoryAiThreadSummaryCache()
        testSubject.put("thread-1", fingerprintOf(messages), summary)
        val withNewMessage = messages + AiThreadMessage(
            sender = "Carla",
            date = 3_000L,
            subject = "Re: Projeto",
            text = "Terceira",
        )

        val result = testSubject.get("thread-1", fingerprintOf(withNewMessage))

        assertThat(result).isNull()
    }

    @Test
    fun `should keep a summary per conversation`() {
        val testSubject = InMemoryAiThreadSummaryCache()
        val fingerprint = fingerprintOf(messages)
        testSubject.put("thread-1", fingerprint, summary)
        val other = summary.copy(summary = "Outra conversa")
        testSubject.put("thread-2", fingerprint, other)

        assertThat(testSubject.get("thread-1", fingerprint)).isEqualTo(summary)
        assertThat(testSubject.get("thread-2", fingerprint)).isEqualTo(other)
    }

    @Test
    fun `fingerprint should change when a message text changes`() {
        val changed = messages.toMutableList().apply {
            this[1] = this[1].copy(text = "Segunda, corrigida")
        }

        assertThat(fingerprintOf(messages) == fingerprintOf(changed)).isEqualTo(false)
    }
}
