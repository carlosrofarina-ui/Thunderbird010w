package net.thunderbird.feature.ai.copilot

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class CopilotRankingTest {

    private val now = 1_000_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `important should keep unread mail from people, starred and direct first`() {
        val candidates = listOf(
            candidate("cc", date = now - 1),
            candidate("direct", date = now - 2, isAddressedToMe = true),
            candidate("starred", date = now - 3, isStarred = true),
            candidate("read", date = now, isRead = true),
            candidate("robot", date = now, isAutomated = true),
            candidate("mine", date = now, isFromMe = true),
        )

        val result = CopilotRanking.importantUnread(candidates, limit = 10).map { it.key }

        assertThat(result).containsExactly("starred", "direct", "cc")
    }

    @Test
    fun `important should respect the limit`() {
        val candidates = (1..5).map { candidate("m$it", date = now - it) }

        val result = CopilotRanking.importantUnread(candidates, limit = 2).map { it.key }

        assertThat(result).containsExactly("m1", "m2")
    }

    @Test
    fun `pending should keep read, unanswered, direct mail from people of the last two weeks`() {
        val candidates = listOf(
            candidate("pending", date = now - day, isRead = true, isAddressedToMe = true),
            candidate("newer", date = now - 1, isRead = true, isAddressedToMe = true),
            candidate("answered", date = now, isRead = true, isAddressedToMe = true, isAnswered = true),
            candidate("unread", date = now, isAddressedToMe = true),
            candidate("cc", date = now, isRead = true),
            candidate("old", date = now - 15 * day, isRead = true, isAddressedToMe = true),
            candidate("robot", date = now, isRead = true, isAddressedToMe = true, isAutomated = true),
        )

        val result = CopilotRanking.pendingReplies(candidates, nowMillis = now, limit = 10).map { it.key }

        assertThat(result).containsExactly("newer", "pending")
    }

    @Test
    fun `pending should be empty without candidates`() {
        assertThat(CopilotRanking.pendingReplies(emptyList(), nowMillis = now, limit = 10)).isEmpty()
    }

    @Test
    fun `should recognize read receipt subjects`() {
        listOf("Read: Budget", "Lida: Reunião", "  lido: x", "Confirmação de leitura - Proposta", "Return Receipt")
            .forEach { assertThat(CopilotRanking.isReadReceiptSubject(it), name = it).isTrue() }
        listOf("Re: Budget", "Reading list", "Lidar com o cliente")
            .forEach { assertThat(CopilotRanking.isReadReceiptSubject(it), name = it).isFalse() }
    }

    @Test
    fun `frequent senders should group by sender and keep the latest message`() {
        val candidates = listOf(
            candidate("a1", date = now - 3, senderEmail = "news@a.com"),
            candidate("a2", date = now - 1, senderEmail = "news@a.com"),
            candidate("a3", date = now - 2, senderEmail = "news@a.com"),
            candidate("b1", date = now, senderEmail = "info@b.com"),
            candidate("b2", date = now - 5, senderEmail = "info@b.com"),
            candidate("c1", date = now, senderEmail = "once@c.com"),
            candidate("me", date = now, senderEmail = "me@x.com", isFromMe = true),
            candidate("me2", date = now, senderEmail = "me@x.com", isFromMe = true),
        )

        val result = CopilotRanking.frequentSenders(candidates, minMessages = 2, limit = 10)

        assertThat(result.map { it.latest.key to it.messageCount }).containsExactly("a2" to 3, "b1" to 2)
    }

    @Suppress("LongParameterList")
    private fun candidate(
        key: String,
        date: Long,
        isRead: Boolean = false,
        isStarred: Boolean = false,
        isAnswered: Boolean = false,
        isAddressedToMe: Boolean = false,
        isFromMe: Boolean = false,
        isAutomated: Boolean = false,
        senderEmail: String = "",
    ) = CopilotCandidate(
        message = CopilotMessage(
            key = key,
            accountName = "Work",
            sender = "Ana",
            subject = "Subject",
            preview = "Preview",
            dateMillis = date,
        ),
        isRead = isRead,
        isStarred = isStarred,
        isAnswered = isAnswered,
        isAddressedToMe = isAddressedToMe,
        isFromMe = isFromMe,
        isAutomated = isAutomated,
        senderEmail = senderEmail,
    )
}
