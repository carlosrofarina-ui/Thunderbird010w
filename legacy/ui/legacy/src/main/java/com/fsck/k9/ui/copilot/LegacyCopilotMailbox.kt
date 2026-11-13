package com.fsck.k9.ui.copilot

import android.content.Context
import app.k9mail.legacy.mailstore.MessageListRepository
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.activity.compose.MessageActions
import com.fsck.k9.mailstore.MessageColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.ai.copilot.CopilotCandidate
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.copilot.CopilotRanking
import net.thunderbird.feature.mail.message.composer.recipient.NoReplyAddress

/**
 * Reads recent Inbox messages of every account for the Copilot hub. Only local data is read.
 */
class LegacyCopilotMailbox(
    private val accountManager: LegacyAccountManager,
    private val messageListRepository: MessageListRepository,
) : CopilotMailbox {

    override suspend fun findImportantUnread(limit: Int): List<CopilotMessage> = withContext(Dispatchers.IO) {
        CopilotRanking.importantUnread(loadCandidates(), limit)
    }

    override suspend fun findPendingReplies(limit: Int): List<CopilotMessage> = withContext(Dispatchers.IO) {
        CopilotRanking.pendingReplies(loadCandidates(), System.currentTimeMillis(), limit)
    }

    override fun openMessage(context: Context, key: String) {
        val reference = MessageReference.parse(key) ?: return
        context.startActivity(MessageHomeActivity.actionDisplayMessageIntent(context, reference))
    }

    override fun reply(context: Context, key: String) {
        val reference = MessageReference.parse(key) ?: return
        MessageActions.actionReply(context, reference, false, null)
    }

    private fun loadCandidates(): List<CopilotCandidate> {
        val since = System.currentTimeMillis() - LOOK_BACK_MILLIS
        return accountManager.findAll().flatMap { account -> loadCandidates(account, since) }
    }

    private fun loadCandidates(account: LegacyAccount, since: Long): List<CopilotCandidate> {
        val inboxFolderId = account.inboxFolderId ?: return emptyList()
        val ownAddresses = (account.identities.mapNotNull { it.email } + account.email)
            .map { it.lowercase() }
            .toSet()
        val accountName = account.name ?: account.email

        return messageListRepository.getMessages(
            accountId = account.id,
            selection = "${MessageColumns.FOLDER_ID} = ? AND ${MessageColumns.DATE} >= ?",
            selectionArgs = arrayOf(inboxFolderId.toString(), since.toString()),
            sortOrder = "${MessageColumns.DATE} DESC, ${MessageColumns.ID} DESC LIMIT $MAX_MESSAGES_PER_ACCOUNT",
        ) { message ->
            val sender = message.fromAddresses.firstOrNull()
            val senderEmail = sender?.address?.lowercase()
            CopilotCandidate(
                message = CopilotMessage(
                    key = MessageReference(account.id, message.folderId, message.messageServerId).toIdentityString(),
                    accountName = accountName,
                    sender = sender?.personal?.takeIf { it.isNotBlank() } ?: senderEmail.orEmpty(),
                    subject = message.subject.orEmpty(),
                    preview = message.preview.takeIf { it.isPreviewTextAvailable }?.previewText.orEmpty(),
                    dateMillis = message.messageDate,
                ),
                isRead = message.isRead,
                isStarred = message.isStarred,
                isAnswered = message.isAnswered,
                isAddressedToMe = message.toAddresses.any { it.address.lowercase() in ownAddresses },
                isFromMe = senderEmail != null && senderEmail in ownAddresses,
                isAutomated = NoReplyAddress.isNoReply(senderEmail),
            )
        }
    }

    private companion object {
        const val LOOK_BACK_MILLIS = 30L * 24 * 60 * 60 * 1000
        const val MAX_MESSAGES_PER_ACCOUNT = 300
    }
}
