package net.thunderbird.feature.ai.internal.thread

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isLessThanOrEqualTo
import assertk.assertions.isTrue
import net.thunderbird.feature.ai.AiThreadMessage
import org.junit.Test

class ThreadSummaryPromptTest {

    private val oldest = AiThreadMessage(
        sender = "Ana",
        date = 1_000L,
        subject = "Projeto",
        text = "Segue o orçamento para revisão.",
    )
    private val newest = AiThreadMessage(
        sender = "Bruno",
        date = 2_000L,
        subject = "Re: Projeto",
        text = "Precisamos aprovar o orçamento até sexta.",
    )

    @Test
    fun `should include sender subject and text of every message`() {
        val content = ThreadSummaryPrompt.buildContent(listOf(oldest, newest), budgetChars = 100_000)

        assertThat(content).contains("Ana")
        assertThat(content).contains("Projeto")
        assertThat(content).contains("Segue o orçamento para revisão.")
        assertThat(content).contains("Bruno")
        assertThat(content).contains("Precisamos aprovar o orçamento até sexta.")
    }

    @Test
    fun `should order messages chronologically even when the list comes newest first`() {
        val content = ThreadSummaryPrompt.buildContent(listOf(newest, oldest), budgetChars = 100_000)

        assertThat(content.indexOf("Segue o orçamento") < content.indexOf("Precisamos aprovar")).isTrue()
    }

    @Test
    fun `should drop the oldest messages when the budget is not enough`() {
        val newestBlockLength = ThreadSummaryPrompt.buildContent(listOf(newest), budgetChars = 100_000).length

        val content = ThreadSummaryPrompt.buildContent(
            messages = listOf(oldest, newest),
            budgetChars = newestBlockLength + 5,
        )

        assertThat(content).contains("Precisamos aprovar o orçamento até sexta.")
        assertThat(content).doesNotContain("Segue o orçamento para revisão.")
    }

    @Test
    fun `should truncate the newest message when it alone exceeds the budget`() {
        val huge = AiThreadMessage(sender = "Ana", date = 1_000L, subject = "Longo", text = "x".repeat(5_000))

        val content = ThreadSummaryPrompt.buildContent(listOf(huge), budgetChars = 200)

        assertThat(content.length).isLessThanOrEqualTo(200)
        assertThat(content).contains("From: Ana")
    }

    @Test
    fun `should ignore messages without text`() {
        val empty = AiThreadMessage(sender = "Zé", date = 3_000L, subject = "Vazio", text = "   ")

        val content = ThreadSummaryPrompt.buildContent(listOf(oldest, empty), budgetChars = 100_000)

        assertThat(content).contains("Segue o orçamento")
        assertThat(content).doesNotContain("Vazio")
    }

    @Test
    fun `instruction should ask for the four sections and warn about untrusted content`() {
        assertThat(ThreadSummaryPrompt.INSTRUCTION).contains("[SUMMARY]")
        assertThat(ThreadSummaryPrompt.INSTRUCTION).contains("[DECISIONS]")
        assertThat(ThreadSummaryPrompt.INSTRUCTION).contains("[PENDING]")
        assertThat(ThreadSummaryPrompt.INSTRUCTION).contains("[OWNERS]")
        assertThat(ThreadSummaryPrompt.INSTRUCTION).contains("untrusted")
    }
}
