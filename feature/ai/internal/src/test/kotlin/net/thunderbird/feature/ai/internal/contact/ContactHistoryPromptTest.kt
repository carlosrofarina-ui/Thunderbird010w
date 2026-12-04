package net.thunderbird.feature.ai.internal.contact

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isLessThanOrEqualTo
import assertk.assertions.isNull
import java.time.ZoneId
import kotlin.test.Test
import net.thunderbird.feature.ai.contact.ContactMessageRow

class ContactHistoryPromptTest {
    private val zone = ZoneId.of("UTC")

    private fun row(
        thread: String,
        date: Long,
        subject: String = "Assunto $thread",
        snippet: String = "trecho $thread",
        account: String = "a",
        sent: Boolean = false,
    ) = ContactMessageRow(account, sent, date, thread, null, null, subject, snippet)

    private fun content(rows: List<ContactMessageRow>, consented: Set<String> = setOf("a")) =
        ContactHistoryPrompt.content(rows, consented, zone)

    @Test
    fun `no rows or no consented account gives nothing to send`() {
        assertThat(content(emptyList())).isNull()
        assertThat(content(listOf(row("t1", 1)), consented = emptySet())).isNull()
    }

    @Test
    fun `rows of accounts without consent are left out`() {
        val text = content(listOf(row("t1", 1, account = "a"), row("t2", 2, subject = "Segredo", account = "b")))!!

        assertThat(text).contains("Assunto t1")
        assertThat(text).doesNotContain("Segredo")
    }

    @Test
    fun `only the 8 most recent conversations go, newest first`() {
        val rows = (1..12).map { row("t$it", it * 1_000_000_000L) }

        val text = content(rows)!!

        assertThat(text).contains("Assunto t12")
        assertThat(text).contains("Assunto t5")
        assertThat(text).doesNotContain("Assunto t4\n")
        assertThat(text.indexOf("Assunto t12") < text.indexOf("Assunto t5")).isEqualTo(true)
    }

    @Test
    fun `snippets are cut at 160 characters and the whole text at 12000`() {
        val rows = (1..8).map { row("t$it", it.toLong(), subject = "s".repeat(3_000), snippet = "x".repeat(500)) }

        val text = content(rows)!!

        assertThat(text.length).isLessThanOrEqualTo(ContactHistoryPrompt.MAX_CHARS)
        assertThat(text).doesNotContain("x".repeat(161))
    }

    @Test
    fun `direction of each message is marked`() {
        val text = content(listOf(row("t1", 1, sent = true), row("t2", 2, sent = false)))!!

        assertThat(text).contains("Eu enviei")
        assertThat(text).contains("Ele enviou")
    }
}
