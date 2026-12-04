package net.thunderbird.feature.ai.copilot

import android.content.Context

/**
 * A message shown in a Copilot list.
 *
 * @param key Identifies the message, e.g. `MessageReference.toIdentityString()`.
 */
data class CopilotMessage(
    val key: String,
    val accountName: String,
    val sender: String,
    val subject: String,
    val preview: String,
    val dateMillis: Long,
    val accountId: String = "",
)

/**
 * A sender of bulk mail that offers a way to unsubscribe.
 *
 * @param key Identifies the sender's latest message, which holds the unsubscribe link.
 */
data class CopilotNewsletterSender(
    val key: String,
    val accountName: String,
    val sender: String,
    val messageCount: Int,
)

/**
 * A person the user exchanges e-mail with: how many received messages came from them plus how many sent messages
 * went to them, in the last 30 days.
 */
data class FrequentCorrespondent(
    val email: String,
    val name: String,
    val count: Int,
)

/**
 * Gives the Copilot hub access to the mailbox. Implemented by the mail app, which owns the message storage.
 *
 * Lookups read local data only and never contact a server or an AI provider.
 */
@Suppress("TooManyFunctions")
interface CopilotMailbox {
    suspend fun findImportantUnread(limit: Int): List<CopilotMessage>

    /**
     * The newest unread messages received in the Inbox of every account, newest first.
     */
    suspend fun findLatestUnread(limit: Int): List<CopilotMessage>

    /**
     * The plain text of a message body, or `null` if the body isn't available on the device.
     */
    suspend fun loadMessageText(key: String): String?

    suspend fun findPendingReplies(limit: Int): List<CopilotMessage>

    suspend fun findNewsletterSenders(limit: Int): List<CopilotNewsletterSender>

    suspend fun findReadReceipts(limit: Int): List<CopilotMessage>

    /**
     * The most recent Inbox messages of every account, newest first, for answering questions about the mailbox.
     */
    suspend fun findRecentMessages(limit: Int): List<CopilotMessage>

    /**
     * Opens the unsubscribe link of the message: a prepared email for `mailto:` links, the browser for web links.
     *
     * @return `false` if the message has no unsubscribe link.
     */
    suspend fun unsubscribe(context: Context, key: String): Boolean

    /**
     * The people the user exchanges the most e-mail with (received from, plus sent to), most frequent first,
     * leaving out the user's own addresses and automated senders. Empty when the mailbox can't tell.
     */
    suspend fun findFrequentCorrespondents(limit: Int): List<FrequentCorrespondent> = emptyList()

    fun openMessage(context: Context, key: String)

    fun reply(context: Context, key: String)

    /** Opens a new message with [text] already in the body. Nothing is sent. */
    fun compose(context: Context, text: String)
}
