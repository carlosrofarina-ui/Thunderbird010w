package net.thunderbird.feature.ai.copilot

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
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
    )
}
