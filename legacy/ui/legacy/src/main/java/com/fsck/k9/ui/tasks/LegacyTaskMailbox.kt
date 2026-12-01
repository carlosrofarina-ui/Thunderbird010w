package com.fsck.k9.ui.tasks

import app.k9mail.legacy.mailstore.MessageListRepository
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.mail.message.autocalendar.ScannedMessage
import net.thunderbird.feature.mail.message.autocalendar.TaskMailbox
import com.fsck.k9.ui.autocalendar.LegacyAutoCalendarMailbox

/**
 * Reads the Inbox of every account for the task check. Uses its own instance of the mailbox reader, so the cursors of
 * the automatic calendar and of the tasks never share state between runs.
 */
class LegacyTaskMailbox(
    accountManager: LegacyAccountManager,
    messageListRepository: MessageListRepository,
) : TaskMailbox {

    private val reader = LegacyAutoCalendarMailbox(
        accountManager = accountManager,
        messageListRepository = messageListRepository,
    )

    override fun accountUuids(): List<String> = reader.accountUuids()

    override suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<ScannedMessage> =
        reader.findInboxSince(accountUuid, sinceMillis, limit)
}
