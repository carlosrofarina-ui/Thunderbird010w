package com.fsck.k9.ui.rule

import app.k9mail.legacy.mailstore.MessageListRepository
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.mailstore.MessageColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.mail.message.rule.RuleMailbox
import net.thunderbird.feature.mail.message.rule.RuleMessage

/**
 * Reads the Inbox of every account for the automatic rules. Only local data is read.
 */
class LegacyRuleMailbox(
    private val accountManager: LegacyAccountManager,
    private val messageListRepository: MessageListRepository,
) : RuleMailbox {

    // Looked up once per run by accountUuids(), then reused by the queries.
    private var accountsByUuid: Map<String, LegacyAccount> = emptyMap()

    override fun accountUuids(): List<String> {
        accountsByUuid = accountManager.findAll()
            .filter { it.inboxFolderId != null }
            .associateBy { it.id.toString() }
        return accountsByUuid.keys.toList()
    }

    override suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<RuleMessage> =
        withContext(Dispatchers.IO) {
            query(accountUuid = accountUuid, sinceMillis = sinceMillis, limit = limit, ascending = true)
        }

    override suspend fun newestInbox(accountUuid: String, limit: Int): List<RuleMessage> =
        withContext(Dispatchers.IO) {
            query(accountUuid = accountUuid, sinceMillis = null, limit = limit, ascending = false)
        }

    private fun query(
        accountUuid: String,
        sinceMillis: Long?,
        limit: Int,
        ascending: Boolean,
    ): List<RuleMessage> {
        val account = accountsByUuid[accountUuid]
        val inboxFolderId = account?.inboxFolderId
        if (account == null || inboxFolderId == null) return emptyList()
        val selection = if (sinceMillis == null) {
            "${MessageColumns.FOLDER_ID} = ?"
        } else {
            "${MessageColumns.FOLDER_ID} = ? AND ${MessageColumns.INTERNAL_DATE} >= ?"
        }
        val selectionArgs = if (sinceMillis == null) {
            arrayOf(inboxFolderId.toString())
        } else {
            arrayOf(inboxFolderId.toString(), sinceMillis.toString())
        }
        val direction = if (ascending) "ASC" else "DESC"
        val sortOrder = "${MessageColumns.INTERNAL_DATE} $direction, ${MessageColumns.ID} $direction LIMIT $limit"
        return messageListRepository.getMessages(account.id, selection, selectionArgs, sortOrder) { message ->
            val sender = message.fromAddresses.firstOrNull()
            RuleMessage(
                accountUuid = accountUuid,
                messageId = MessageReference(account.id, message.folderId, message.messageServerId).toIdentityString(),
                folderId = message.folderId,
                senderName = sender?.personal.orEmpty(),
                senderEmail = sender?.address.orEmpty(),
                subject = message.subject.orEmpty(),
                snippet = message.preview.takeIf { it.isPreviewTextAvailable }?.previewText.orEmpty(),
                dateMillis = message.internalDate,
                hasAttachments = message.hasAttachments,
            )
        }
    }
}
