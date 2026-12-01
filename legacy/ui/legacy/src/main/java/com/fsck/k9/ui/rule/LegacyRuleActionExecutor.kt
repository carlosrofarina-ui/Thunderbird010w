package com.fsck.k9.ui.rule

import app.k9mail.legacy.mailstore.MessageListRepository
import app.k9mail.legacy.mailstore.MessageStoreManager
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.mailstore.MessageColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.common.mail.Flag
import net.thunderbird.feature.account.AccountId
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleActionExecutor
import net.thunderbird.feature.mail.message.rule.RuleExecution
import net.thunderbird.feature.mail.message.rule.RuleHistoryEntry
import net.thunderbird.feature.mail.message.rule.RuleMessage
import net.thunderbird.feature.mail.message.rule.RuleUndoResult

/**
 * Applies the rule actions with the same controller the message list uses, so the server is kept in sync. It never
 * deletes or sends a message.
 */
class LegacyRuleActionExecutor(
    private val accountManager: LegacyAccountManager,
    private val messageStoreManager: MessageStoreManager,
    private val messageListRepository: MessageListRepository,
    private val messagingController: MessagingController,
) : RuleActionExecutor {

    override suspend fun execute(message: RuleMessage, action: RuleAction): RuleExecution =
        withContext(Dispatchers.IO) {
            runCatching { executeBlocking(message, action) }.getOrElse { RuleExecution.Failed }
        }

    override suspend fun undo(entry: RuleHistoryEntry): RuleUndoResult =
        withContext(Dispatchers.IO) {
            runCatching { undoBlocking(entry) }.getOrElse { RuleUndoResult.Failed }
        }

    private fun executeBlocking(message: RuleMessage, action: RuleAction): RuleExecution {
        val reference = MessageReference.parse(message.messageId) ?: return RuleExecution.MessageNotFound
        return when (action) {
            is RuleAction.MoveToFolder -> move(reference, action.folder)
            RuleAction.MarkAsRead -> flag(reference, Flag.SEEN, true)
            RuleAction.Star -> flag(reference, Flag.FLAGGED, true)
            RuleAction.Archive -> archive(reference)
        }
    }

    private fun move(reference: MessageReference, folderName: String): RuleExecution {
        val store = messageStoreManager.getMessageStore(reference.accountId)
        val target = store.getFolders(excludeLocalOnly = true) { it }
            .firstOrNull { folder -> folder.matches(folderName) }
            ?: return RuleExecution.FolderNotFound
        val rfcMessageId = rfcMessageId(reference)
        messagingController.moveMessages(reference.accountId, reference.folderId, listOf(reference), target.id)
        return RuleExecution.Applied(targetFolderId = target.id, rfcMessageId = rfcMessageId)
    }

    private fun archive(reference: MessageReference): RuleExecution {
        val archiveFolderId = accountManager.findById(reference.accountId)?.archiveFolderId
        return if (archiveFolderId == null) {
            RuleExecution.FolderNotFound
        } else {
            val rfcMessageId = rfcMessageId(reference)
            messagingController.archiveMessages(listOf(reference))
            RuleExecution.Applied(targetFolderId = archiveFolderId, rfcMessageId = rfcMessageId)
        }
    }

    private fun flag(reference: MessageReference, flag: Flag, value: Boolean): RuleExecution {
        messagingController.setFlag(reference.accountId, reference.folderId, reference.uid, flag, value)
        return RuleExecution.Applied()
    }

    private fun undoBlocking(entry: RuleHistoryEntry): RuleUndoResult = when (entry.action) {
        is RuleAction.MoveToFolder, RuleAction.Archive -> undoMove(entry)
        RuleAction.MarkAsRead -> undoFlag(entry, Flag.SEEN)
        RuleAction.Star -> undoFlag(entry, Flag.FLAGGED)
    }

    private fun undoMove(entry: RuleHistoryEntry): RuleUndoResult {
        val reference = MessageReference.parse(entry.messageId)
        val targetFolderId = entry.targetFolderId
        val rfcMessageId = entry.rfcMessageId
        return if (reference != null && targetFolderId != null && rfcMessageId != null) {
            val moved = findMessage(reference.accountId, targetFolderId, rfcMessageId)
            if (moved != null) {
                messagingController.moveMessages(
                    reference.accountId,
                    targetFolderId,
                    listOf(moved),
                    entry.sourceFolderId,
                )
                RuleUndoResult.Undone
            } else {
                RuleUndoResult.NotFound
            }
        } else {
            RuleUndoResult.NotFound
        }
    }

    private fun undoFlag(entry: RuleHistoryEntry, flag: Flag): RuleUndoResult {
        val reference = MessageReference.parse(entry.messageId) ?: return RuleUndoResult.NotFound
        messagingController.setFlag(reference.accountId, reference.folderId, reference.uid, flag, false)
        return RuleUndoResult.Undone
    }

    private fun findMessage(accountId: AccountId, folderId: Long, rfcMessageId: String): MessageReference? {
        val selection = "${MessageColumns.FOLDER_ID} = ? AND ${MessageColumns.MESSAGE_ID} = ?"
        val args = arrayOf(folderId.toString(), rfcMessageId)
        return messageListRepository.getMessages(accountId, selection, args, "${MessageColumns.INTERNAL_DATE} DESC") {
            MessageReference(accountId, it.folderId, it.messageServerId)
        }.firstOrNull()
    }

    private fun rfcMessageId(reference: MessageReference): String? {
        val store = messageStoreManager.getMessageStore(reference.accountId)
        return store.getHeaders(reference.folderId, reference.uid, setOf(MESSAGE_ID_HEADER))
            .firstOrNull()
            ?.value
    }

    private companion object {
        const val MESSAGE_ID_HEADER = "Message-ID"
    }
}

private fun app.k9mail.legacy.mailstore.FolderDetailsAccessor.matches(folderName: String): Boolean {
    val wanted = folderName.trim()
    if (wanted.isEmpty()) return false
    return name.equals(wanted, ignoreCase = true) ||
        name.substringAfterLast('/').equals(wanted, ignoreCase = true) ||
        name.substringAfterLast('.').equals(wanted, ignoreCase = true)
}
