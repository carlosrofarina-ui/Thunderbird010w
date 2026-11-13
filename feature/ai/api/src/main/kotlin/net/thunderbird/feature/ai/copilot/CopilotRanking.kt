package net.thunderbird.feature.ai.copilot

/**
 * What the ranking needs to know about a received message.
 *
 * @param isAddressedToMe One of the user's addresses is in `To`, not only in `Cc` or a list.
 * @param isFromMe The sender is one of the user's own addresses.
 * @param isAutomated The sender looks like an automatic mailbox, e.g. `no-reply@`.
 */
data class CopilotCandidate(
    val message: CopilotMessage,
    val isRead: Boolean,
    val isStarred: Boolean,
    val isAnswered: Boolean,
    val isAddressedToMe: Boolean,
    val isFromMe: Boolean,
    val isAutomated: Boolean,
    val senderEmail: String = "",
)

/**
 * Local rules that pick messages for the Copilot shortcuts. No message content leaves the device.
 */
object CopilotRanking {
    private const val STARRED_WEIGHT = 3
    private const val ADDRESSED_TO_ME_WEIGHT = 2
    private const val PENDING_REPLY_DAYS = 14L
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    /**
     * Unread messages from people, starred and directly addressed ones first.
     */
    fun importantUnread(candidates: List<CopilotCandidate>, limit: Int): List<CopilotMessage> {
        return candidates
            .filter { !it.isRead && !it.isFromMe && !it.isAutomated }
            .sortedWith(
                compareByDescending<CopilotCandidate> { it.importance() }
                    .thenByDescending { it.message.dateMillis },
            )
            .take(limit)
            .map { it.message }
    }

    /**
     * Messages from people, addressed directly to the user, already read and not answered in the last two weeks.
     */
    fun pendingReplies(candidates: List<CopilotCandidate>, nowMillis: Long, limit: Int): List<CopilotMessage> {
        val since = nowMillis - PENDING_REPLY_DAYS * DAY_MILLIS
        return candidates
            .filter {
                it.isRead && !it.isAnswered && it.isAddressedToMe && !it.isFromMe && !it.isAutomated &&
                    it.message.dateMillis >= since
            }
            .sortedByDescending { it.message.dateMillis }
            .take(limit)
            .map { it.message }
    }

    /**
     * Read receipts arrive as ordinary messages; only their subject tells them apart in the message list.
     */
    fun isReadReceiptSubject(subject: String): Boolean {
        val normalized = subject.trim().lowercase()
        return READ_RECEIPT_PREFIXES.any { normalized.startsWith(it) }
    }

    /**
     * Senders with several messages, most frequent first. Only these are checked for an unsubscribe link, which
     * needs the full message.
     */
    fun frequentSenders(candidates: List<CopilotCandidate>, minMessages: Int, limit: Int): List<FrequentSender> {
        return candidates
            .filter { !it.isFromMe && it.senderEmail.isNotEmpty() }
            .groupBy { it.senderEmail }
            .filterValues { it.size >= minMessages }
            .map { (_, messages) ->
                val latest = messages.maxBy { it.message.dateMillis }
                FrequentSender(latest = latest.message, messageCount = messages.size)
            }
            .sortedWith(
                compareByDescending<FrequentSender> { it.messageCount }.thenByDescending { it.latest.dateMillis },
            )
            .take(limit)
    }

    data class FrequentSender(
        val latest: CopilotMessage,
        val messageCount: Int,
    )

    private val READ_RECEIPT_PREFIXES = listOf(
        "read:",
        "lida:",
        "lido:",
        "leído:",
        "leido:",
        "confirmação de leitura",
        "confirmacao de leitura",
        "notificação de leitura",
        "read receipt",
        "return receipt",
        "disposition notification",
    )

    private fun CopilotCandidate.importance(): Int {
        var score = 0
        if (isStarred) score += STARRED_WEIGHT
        if (isAddressedToMe) score += ADDRESSED_TO_ME_WEIGHT
        return score
    }
}
