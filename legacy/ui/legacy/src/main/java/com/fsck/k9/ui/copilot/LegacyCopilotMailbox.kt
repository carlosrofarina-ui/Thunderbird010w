package com.fsck.k9.ui.copilot

import android.content.Context
import android.content.Intent
import app.k9mail.legacy.mailstore.MessageDetailsAccessor
import app.k9mail.legacy.mailstore.MessageListRepository
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.activity.compose.MessageActions
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.helper.HttpsUnsubscribeUri
import com.fsck.k9.helper.ListUnsubscribeHelper
import com.fsck.k9.helper.MailtoUnsubscribeUri
import com.fsck.k9.helper.UnsubscribeUri
import com.fsck.k9.mailstore.MessageColumns
import com.fsck.k9.message.extractors.MessageFulltextCreator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.ai.copilot.CopilotCandidate
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.copilot.CopilotNewsletterSender
import net.thunderbird.feature.ai.copilot.CopilotRanking
import net.thunderbird.feature.ai.copilot.FrequentCorrespondent
import net.thunderbird.feature.mail.message.composer.recipient.NoReplyAddress

/**
 * Reads recent Inbox messages of every account for the Copilot hub. Only local data is read.
 */
@Suppress("TooManyFunctions")
class LegacyCopilotMailbox(
    private val accountManager: LegacyAccountManager,
    private val messageListRepository: MessageListRepository,
    private val messagingController: MessagingController,
) : CopilotMailbox {

    override suspend fun findImportantUnread(limit: Int): List<CopilotMessage> = withContext(Dispatchers.IO) {
        CopilotRanking.importantUnread(loadCandidates(), limit)
    }

    override suspend fun findLatestUnread(limit: Int): List<CopilotMessage> = withContext(Dispatchers.IO) {
        loadCandidates()
            .filter { !it.isRead && !it.isFromMe }
            .map { it.message }
            .sortedByDescending { it.dateMillis }
            .take(limit)
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    override suspend fun loadMessageText(key: String): String? = withContext(Dispatchers.IO) {
        val reference = MessageReference.parse(key) ?: return@withContext null
        try {
            val message = messagingController.loadMessage(reference.accountId, reference.folderId, reference.uid)
            MessageFulltextCreator.newInstance().createFulltext(message)?.trim()?.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun findPendingReplies(limit: Int): List<CopilotMessage> = withContext(Dispatchers.IO) {
        CopilotRanking.pendingReplies(loadCandidates(), System.currentTimeMillis(), limit)
    }

    override suspend fun findNewsletterSenders(limit: Int): List<CopilotNewsletterSender> =
        withContext(Dispatchers.IO) {
            CopilotRanking.frequentSenders(loadCandidates(), MIN_NEWSLETTER_MESSAGES, MAX_SENDERS_CHECKED)
                .filter { loadUnsubscribeUri(it.latest.key) != null }
                .take(limit)
                .map { sender ->
                    CopilotNewsletterSender(
                        key = sender.latest.key,
                        accountName = sender.latest.accountName,
                        sender = sender.latest.sender,
                        messageCount = sender.messageCount,
                    )
                }
        }

    override suspend fun findReadReceipts(limit: Int): List<CopilotMessage> = withContext(Dispatchers.IO) {
        loadCandidates()
            .map { it.message }
            .filter { CopilotRanking.isReadReceiptSubject(it.subject) }
            .sortedByDescending { it.dateMillis }
            .take(limit)
    }

    override suspend fun findRecentMessages(limit: Int): List<CopilotMessage> = withContext(Dispatchers.IO) {
        loadCandidates()
            .map { it.message }
            .sortedByDescending { it.dateMillis }
            .take(limit)
    }

    @Suppress("ReturnCount")
    override suspend fun unsubscribe(context: Context, key: String): Boolean {
        val reference = MessageReference.parse(key) ?: return false
        val unsubscribeUri = withContext(Dispatchers.IO) { loadUnsubscribeUri(key) } ?: return false
        val intent = when (unsubscribeUri) {
            is MailtoUnsubscribeUri -> Intent(context, MessageCompose::class.java).apply {
                action = Intent.ACTION_VIEW
                data = unsubscribeUri.uri
                putExtra(MessageCompose.EXTRA_ACCOUNT, reference.accountId.toString())
            }
            is HttpsUnsubscribeUri -> Intent(Intent.ACTION_VIEW, unsubscribeUri.uri)
        }
        context.startActivity(intent)
        return true
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private fun loadUnsubscribeUri(key: String): UnsubscribeUri? {
        val reference = MessageReference.parse(key) ?: return null
        return try {
            val message = messagingController.loadMessage(reference.accountId, reference.folderId, reference.uid)
            ListUnsubscribeHelper.getPreferredListUnsubscribeUri(message)
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun findFrequentCorrespondents(limit: Int): List<FrequentCorrespondent> =
        withContext(Dispatchers.IO) {
            val since = System.currentTimeMillis() - LOOK_BACK_MILLIS
            val counts = mutableMapOf<String, Pair<String, Int>>()
            accountManager.findAll().forEach { account -> countCorrespondents(account, since, counts) }
            counts.entries
                .sortedByDescending { it.value.second }
                .take(limit)
                .map { (email, value) -> FrequentCorrespondent(email, value.first, value.second) }
        }

    private fun countCorrespondents(
        account: LegacyAccount,
        since: Long,
        counts: MutableMap<String, Pair<String, Int>>,
    ) {
        val ownAddresses = (account.identities.mapNotNull { it.email } + account.email).map { it.lowercase() }.toSet()
        fun add(address: String?, personal: String?) {
            val email = address?.lowercase()?.takeIf { it.isNotBlank() && it !in ownAddresses } ?: return
            if (NoReplyAddress.isNoReply(email)) return
            val current = counts[email]
            counts[email] = (current?.first?.takeIf { it.isNotBlank() } ?: personal.orEmpty()) to
                ((current?.second ?: 0) + 1)
        }

        account.inboxFolderId?.let { folderId ->
            readFolder(account, folderId, since) { message ->
                message.fromAddresses.firstOrNull()?.let { add(it.address, it.personal) }
            }
        }
        account.sentFolderId?.let { folderId ->
            readFolder(account, folderId, since) { message ->
                message.toAddresses.forEach { add(it.address, it.personal) }
            }
        }
    }

    private fun readFolder(
        account: LegacyAccount,
        folderId: Long,
        since: Long,
        block: (MessageDetailsAccessor) -> Unit,
    ) {
        messageListRepository.getMessages(
            accountId = account.id,
            selection = "${MessageColumns.FOLDER_ID} = ? AND ${MessageColumns.DATE} >= ?",
            selectionArgs = arrayOf(folderId.toString(), since.toString()),
            sortOrder = "${MessageColumns.DATE} DESC, ${MessageColumns.ID} DESC LIMIT $MAX_MESSAGES_PER_ACCOUNT",
        ) { message -> block(message) }
    }

    override fun openMessage(context: Context, key: String) {
        val reference = MessageReference.parse(key) ?: return
        context.startActivity(MessageHomeActivity.actionDisplayMessageIntent(context, reference))
    }

    override fun reply(context: Context, key: String) {
        val reference = MessageReference.parse(key) ?: return
        MessageActions.actionReply(context, reference, false, null)
    }

    override fun compose(context: Context, text: String) {
        MessageActions.actionCompose(context = context, initialText = text)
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
                    accountId = account.id.toString(),
                ),
                isRead = message.isRead,
                isStarred = message.isStarred,
                isAnswered = message.isAnswered,
                isAddressedToMe = message.toAddresses.any { it.address.lowercase() in ownAddresses },
                isFromMe = senderEmail != null && senderEmail in ownAddresses,
                isAutomated = NoReplyAddress.isNoReply(senderEmail),
                senderEmail = senderEmail.orEmpty(),
            )
        }
    }

    private companion object {
        const val LOOK_BACK_MILLIS = 30L * 24 * 60 * 60 * 1000
        const val MAX_MESSAGES_PER_ACCOUNT = 300
        const val MIN_NEWSLETTER_MESSAGES = 2
        const val MAX_SENDERS_CHECKED = 40
    }
}
