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
)

/**
 * Gives the Copilot hub access to the mailbox. Implemented by the mail app, which owns the message storage.
 *
 * Lookups read local data only and never contact a server or an AI provider.
 */
interface CopilotMailbox {
    suspend fun findImportantUnread(limit: Int): List<CopilotMessage>

    suspend fun findPendingReplies(limit: Int): List<CopilotMessage>

    fun openMessage(context: Context, key: String)

    fun reply(context: Context, key: String)
}
