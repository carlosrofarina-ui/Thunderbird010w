package com.fsck.k9.ui.autocalendar

import app.k9mail.legacy.mailstore.MessageListRepository
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.mailstore.MessageColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarMailbox
import net.thunderbird.feature.mail.message.autocalendar.ScannedMessage

/**
 * Reads the Inbox of every account for the automatic calendar. Only local data is read.
 */
class LegacyAutoCalendarMailbox(
    private val accountManager: LegacyAccountManager,
    private val messageListRepository: MessageListRepository,
) : AutoCalendarMailbox {

    // Looked up once per run by accountUuids(), then reused by findInboxSince().
    private var accountsByUuid: Map<String, LegacyAccount> = emptyMap()

    override fun accountUuids(): List<String> {
        accountsByUuid = accountManager.findAll()
            .filter { it.inboxFolderId != null }
            .associateBy { it.id.toString() }
        return accountsByUuid.keys.toList()
    }

    override suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<ScannedMessage> =
        withContext(Dispatchers.IO) {
            val account = accountsByUuid[accountUuid]
            val inboxFolderId = account?.inboxFolderId
            if (account == null || inboxFolderId == null) {
                emptyList()
            } else {
                messageListRepository.getMessages(
                    accountId = account.id,
                    selection = "${MessageColumns.FOLDER_ID} = ? AND ${MessageColumns.INTERNAL_DATE} >= ?",
                    selectionArgs = arrayOf(inboxFolderId.toString(), sinceMillis.toString()),
                    sortOrder = "${MessageColumns.INTERNAL_DATE} ASC, ${MessageColumns.ID} ASC LIMIT $limit",
                ) { message ->
                    val sender = message.fromAddresses.firstOrNull()
                    ScannedMessage(
                        accountUuid = accountUuid,
                        messageId = MessageReference(account.id, message.folderId, message.messageServerId)
                            .toIdentityString(),
                        senderName = sender?.personal.orEmpty(),
                        senderEmail = sender?.address.orEmpty(),
                        subject = message.subject.orEmpty(),
                        preview = message.preview.takeIf { it.isPreviewTextAvailable }?.previewText.orEmpty(),
                        dateMillis = message.internalDate,
                        hasAttachments = message.hasAttachments,
                    )
                }
            }
        }
}
