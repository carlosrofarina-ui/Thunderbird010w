package net.thunderbird.feature.ai.internal.copilot

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.doesNotContain
import java.time.ZoneOffset
import net.thunderbird.feature.ai.copilot.CopilotMessage
import org.junit.Test

class CopilotAskPromptTest {

    private val messages = listOf(
        message("a", sender = "Claudia", subject = "Reunião técnica", preview = "Dia 24/11 às 8h"),
        message("b", sender = "Patricia", subject = "Ok", preview = ""),
        message("c", sender = "Approvo", subject = "Novo movimento", preview = "x".repeat(500)),
    )

    @Test
    fun `content should number messages and keep previews short`() {
        val result = CopilotAskPrompt.buildContent(" Quando é a reunião? ", messages, ZoneOffset.UTC)

        assertThat(result).contains("Question: Quando é a reunião?")
        assertThat(result).contains("[1] From: Claudia | Subject: Reunião técnica | Date: 1970-01-01 00:00")
        assertThat(result).contains("| Preview: Dia 24/11 às 8h")
        assertThat(result).doesNotContain("x".repeat(201))
    }

    @Test
    fun `references should follow the citations in the answer`() {
        val result = CopilotAskPrompt.referencedMessages("Dia 24 [1], confirmado em [2] e [1]. Fora [9].", messages)

        assertThat(result.map { it.key }).containsExactly("a", "b")
    }

    private fun message(key: String, sender: String, subject: String, preview: String) = CopilotMessage(
        key = key,
        accountName = "Work",
        sender = sender,
        subject = subject,
        preview = preview,
        dateMillis = 0,
        accountId = "account-1",
    )
}
